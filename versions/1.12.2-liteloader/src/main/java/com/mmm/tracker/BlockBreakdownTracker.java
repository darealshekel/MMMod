package com.mmm.tracker;

import com.mmm.legacy.LegacyBlockIds;
import com.mmm.storage.WorldSessionContext;
import com.mmm.timer.MmmBlockBreakDetector;
import com.mmm.util.BlockBreakdownCatalog;
import com.mmm.util.MmmDebugLogger;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.network.packet.c2s.play.ClientStatusC2SPacket;
import net.minecraft.stat.PlayerStats;
import net.minecraft.stat.Stat;
import net.minecraft.stat.Stats;

public final class BlockBreakdownTracker
{
    private static final long REQUEST_DELAY_MS = 1_000L;
    private static final long STATS_DEBUG_LOG_INTERVAL_MS = 30_000L;
    private static final long REFRESH_MS = 60_000L;
    private static PlayerStats requestedStats;
    private static boolean captured;
    private static long nextStatsRequestAtMs;
    private static String pendingWorldId = "";
    private static net.minecraft.client.world.ClientWorld deferredStatsWorld;

    private BlockBreakdownTracker()
    {
    }

    public static void requestStatsOnWorldJoin()
    {
        reset();
        nextStatsRequestAtMs = System.currentTimeMillis() + REQUEST_DELAY_MS;
        pendingWorldId = WorldSessionContext.getCurrentWorldId();
    }

    public static void reset()
    {
        requestedStats = null;
        pendingWorldId = "";
        captured = false;
        deferredStatsWorld = null;
    }

    private static boolean currentRequest(Minecraft client)
    {
        return requestedStats != null && client != null && client.world != null && client.player != null
                && client.player.getStats() == requestedStats
                && pendingWorldId.equals(WorldSessionContext.getCurrentWorldId());
    }

    public static boolean hasCurrentCapture(Minecraft client)
    {
        return captured && currentRequest(client);
    }

    public static void onClientTick(Minecraft client, long now)
    {
        if (deferredStatsWorld != null)
        {
            if (!currentRequest(client) || client.world != deferredStatsWorld) deferredStatsWorld = null;
            else if (!MmmBlockBreakDetector.awaitingExcludedBreak())
            {
                deferredStatsWorld = null;
                captureVanillaStats(client, now);
            }
        }
        if (pendingWorldId.isEmpty() || now < nextStatsRequestAtMs)
        {
            return;
        }

        if (client == null || client.world == null || client.player == null || client.getNetworkHandler() == null)
        {
            nextStatsRequestAtMs = now + 500L;
            return;
        }

        if (!pendingWorldId.equals(WorldSessionContext.getCurrentWorldId()))
        {
            reset();
            return;
        }

        if (requestedStats != client.player.getStats())
        {
            requestedStats = client.player.getStats();
            captured = false;
        }
        // Vanilla throttles dirty-stat replies for 300 ticks. Refresh slowly;
        // local block events must never increment the last absolute snapshot.
        nextStatsRequestAtMs = now + REFRESH_MS;
        client.getNetworkHandler().sendPacket(new ClientStatusC2SPacket(ClientStatusC2SPacket.Status.REQUEST_STATS));

        MmmDebugLogger.info(
                "requested-vanilla-mined-stats",
                STATS_DEBUG_LOG_INTERVAL_MS,
                "[MMM_DEBUG] requested-vanilla-mined-stats sourceName={}",
                WorldSessionContext.getCurrentWorldName());
    }

    public static void onStatsReceived(Minecraft client, Map<Stat, Integer> packet, long now)
    {
        if (!currentRequest(client) || packet.isEmpty()) return;
        // PlayerManager marks all counters dirty on login. A playtime-only
        // or mining-only packet cannot establish the initial baseline.
        if (!captured)
        {
            Integer ticks = packet.get(Stats.MINUTES_PLAYED);
            if (ticks == null || ticks <= 0 || requestedStats.get(Stats.MINUTES_PLAYED) != ticks) return;
            if (Stats.MINED.stream().noneMatch(stat -> packet.getOrDefault(stat, 0) > 0)) return;
        }
        captureVanillaStats(client, now);
    }

    private static void captureVanillaStats(Minecraft client, long now)
    {
        if (client.player.isCreative() || client.player.isSpectator()) return;
        if (MmmBlockBreakDetector.awaitingExcludedBreak())
        {
            deferredStatsWorld = client.world;
            return;
        }
        deferredStatsWorld = null;
        Map<String, Long> minedBlocks = readMinedBlocks(requestedStats);
        if (minedBlocks == null) return;
        captured = true;
        MiningStats.applyMinecraftStatsBlockBreakdown(minedBlocks, now);

        long total = minedBlocks.values().stream().mapToLong(Long::longValue).sum();
        MmmDebugLogger.info(
                "captured-vanilla-mined-stats",
                STATS_DEBUG_LOG_INTERVAL_MS,
                "[MMM_DEBUG] captured-vanilla-mined-stats sourceName={} blockTypes={} total={}",
                WorldSessionContext.getCurrentWorldName(),
                minedBlocks.size(),
                total);
    }

    // handleStats has already applied the packet to PlayerStats. Never build
    // a replacement from just the changed entries in the packet.
    static Map<String, Long> readMinedBlocks(PlayerStats stats)
    {
        Map<String, Long> counts = new LinkedHashMap<>();
        Map<Stat, String> counterIds = new HashMap<>();
        Map<String, Set<String>> variants = new LinkedHashMap<>();
        for (Block block : Block.REGISTRY)
        {
            String name = Block.REGISTRY.getKey(block).toString();
            String id = LegacyBlockIds.minedStatId(name);
            if (!BlockBreakdownCatalog.isValid(id)) continue;
            Stat stat = Stats.blockMined(block);
            if (stat == null)
            {
                // Match Stats.initBlocksMinedStats: an expected but missing
                // counter means the registry is not ready for a full scan.
                if (block.hasStats() && Item.byBlock(block) != Items.AIR) return null;
                continue;
            }
            int raw = stats.get(stat);
            if (raw < 0) return null;
            if (raw == 0) continue;
            // Even an unexpected alias with a different catalog ID belongs
            // to the first counter, including its state-specific exclusions.
            String owner = counterIds.putIfAbsent(stat, id);
            if (owner == null) counts.merge(id, (long) raw, Long::sum);
            Set<String> keys = variants.computeIfAbsent(owner == null ? id : owner, ignored -> new HashSet<>());
            for (var state : block.stateDefinition().all()) keys.add(LegacyBlockIds.canonicalId(state));
        }
        if (counts.isEmpty()) return null;

        // Offsets are stored by observed state. Apply each once to its parent
        // counter, even when many metadata values describe the same variant.
        variants.forEach((id, keys) -> {
            long count = counts.get(id);
            for (String key : keys)
                if (!key.equals("minecraft:mushroom_stem")) count = MiningStats.adjustRawBlock("vanilla", key, count);
            counts.put(id, count);
        });
        // Old stem offsets do not identify which cap color owned the stem.
        String brown = "minecraft:brown_mushroom_block", red = "minecraft:red_mushroom_block";
        long both = counts.getOrDefault(brown, 0L) + counts.getOrDefault(red, 0L);
        if (both > 0)
        {
            long retained = MiningStats.adjustRawBlock("vanilla", "minecraft:mushroom_stem", both);
            long redCount = Math.min(retained, counts.getOrDefault(red, 0L));
            counts.put(red, redCount);
            counts.put(brown, retained - redCount);
        }
        counts.values().removeIf(value -> value == 0);
        return counts;
    }
}
