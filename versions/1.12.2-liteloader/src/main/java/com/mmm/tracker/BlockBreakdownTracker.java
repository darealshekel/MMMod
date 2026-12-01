package com.mmm.tracker;

import com.mmm.storage.WorldSessionContext;
import com.mmm.timer.MmmBlockBreakDetector;
import com.mmm.util.BlockBreakdownCatalog;
import com.mmm.util.MmmDebugLogger;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.network.packet.c2s.play.ClientStatusC2SPacket;
import net.minecraft.stat.Stats;

public final class BlockBreakdownTracker
{
    private static final long REQUEST_DELAY_MS = 1_000L;
    private static final long STATS_DEBUG_LOG_INTERVAL_MS = 30_000L;
    private static boolean statsRequestPending;
    private static long nextStatsRequestAtMs;
    private static String pendingWorldId = "";
    private static net.minecraft.client.world.ClientWorld deferredStatsWorld;

    private BlockBreakdownTracker()
    {
    }

    public static void requestStatsOnWorldJoin()
    {
        statsRequestPending = true;
        nextStatsRequestAtMs = System.currentTimeMillis() + REQUEST_DELAY_MS;
        pendingWorldId = WorldSessionContext.getCurrentWorldId();
    }

    public static void onClientTick(Minecraft client, long now)
    {
        if (deferredStatsWorld != null)
        {
            if (client == null || client.world != deferredStatsWorld) deferredStatsWorld = null;
            else if (!MmmBlockBreakDetector.awaitingExcludedBreak())
            {
                deferredStatsWorld = null;
                captureVanillaStats(client, now);
            }
        }
        if (statsRequestPending == false || now < nextStatsRequestAtMs)
        {
            return;
        }

        if (client == null || client.world == null || client.player == null || client.getNetworkHandler() == null)
        {
            nextStatsRequestAtMs = now + 500L;
            return;
        }

        if (pendingWorldId.isBlank() == false && pendingWorldId.equals(WorldSessionContext.getCurrentWorldId()) == false)
        {
            statsRequestPending = false;
            return;
        }

        client.getNetworkHandler().sendPacket(new ClientStatusC2SPacket(ClientStatusC2SPacket.Status.REQUEST_STATS));
        statsRequestPending = false;

        MmmDebugLogger.info(
                "requested-vanilla-mined-stats",
                STATS_DEBUG_LOG_INTERVAL_MS,
                "[MMM_DEBUG] requested-vanilla-mined-stats sourceName={}",
                WorldSessionContext.getCurrentWorldName());
    }

    public static void captureVanillaStats(Minecraft client, long now)
    {
        if (client == null || client.player == null || client.player.isCreative() || client.player.isSpectator())
        {
            return;
        }

        if (MmmBlockBreakDetector.awaitingExcludedBreak())
        {
            deferredStatsWorld = client.world;
            return;
        }
        Map<String, Long> minedBlocks = new LinkedHashMap<>();
        for (Block block : Block.REGISTRY)
        {
            // Pre-flattening stats cannot distinguish variants; retain observed states instead.
            if (com.mmm.legacy.LegacyBlockIds.hasAmbiguousMinedStat(Block.REGISTRY.getKey(block).toString())) continue;
            net.minecraft.stat.Stat stat = Stats.blockMined(block);
            if (stat == null) continue;
            int count = client.player.getStats().get(stat);
            if (count <= 0)
            {
                continue;
            }

            String blockId = com.mmm.legacy.LegacyBlockIds.canonicalId(block.defaultState());
            if (BlockBreakdownCatalog.isValid(blockId))
            {
                minedBlocks.merge(blockId, (long) count, Math::max);
            }
        }

        if (minedBlocks.isEmpty())
        {
            return;
        }

        MiningStats.mergeLegacyStatsBlockBreakdown(minedBlocks, now);

        long total = minedBlocks.values().stream().mapToLong(Long::longValue).sum();
        MmmDebugLogger.info(
                "captured-vanilla-mined-stats",
                STATS_DEBUG_LOG_INTERVAL_MS,
                "[MMM_DEBUG] captured-vanilla-mined-stats sourceName={} blockTypes={} total={}",
                WorldSessionContext.getCurrentWorldName(),
                minedBlocks.size(),
                total);
    }
}
