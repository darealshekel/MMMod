package com.mmm.timer;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import com.mmm.config.FeatureToggle;
import com.mmm.tracker.FastLeftClickHeldItem;
import com.mmm.tracker.MiningStats;
import com.mmm.util.BlockBreakdownCatalog;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;

public final class MmmBlockBreakDetector
{
    private static final long TRACKED_BLOCK_TTL_MS = 10_000L;
    private static final Map<BlockPos, TrackedBlock> trackedBlocks = new LinkedHashMap<>();
    private static final ConfirmedBreaks<BlockPos, TrackedBlock> pendingExclusions = new ConfirmedBreaks<>();

    private MmmBlockBreakDetector()
    {
    }

    public static void trackAttack(BlockPos pos)
    {
        if (pos == null)
        {
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (isSurvivalMiningMode(client) == false || client.world == null)
        {
            return;
        }

        BlockState state = client.world.getBlockState(pos);
        if (state == null || state.isAir())
        {
            return;
        }

        boolean blockedAtHit = FastLeftClickHeldItem.blocksMining();
        if (!blockedAtHit && !FeatureToggle.MMM_MINING_TRACKER.getBooleanValue())
        {
            // Do not let an earlier, abandoned FLC attempt claim this ordinary break.
            trackedBlocks.remove(pos);
            return;
        }

        Block block = state.getBlock();
        if (BlockBreakdownCatalog.isValid(block) == false)
        {
            return;
        }

        float breakingDelta = state.calcBlockBreakingDelta(client.player, client.world, pos);
        boolean nonInstant = block == net.minecraft.block.Blocks.DEEPSLATE && breakingDelta > 0 && breakingDelta < 1;
        // Capture the input at the hit: the break is only confirmed a tick or more later, when the key may be released.
        trackedBlocks.put(pos.toImmutable(), new TrackedBlock(block, state, System.currentTimeMillis(), nonInstant,
                MiningStats.isAttackKeyHeld(), blockedAtHit));
    }

    /** Local success is only a prediction. Never charge an offset until vanilla reconciles it. */
    public static void localBreakCompleted(BlockPos pos, boolean success)
    {
        TrackedBlock tracked = trackedBlocks.get(pos);
        if (tracked != null && tracked.blockedAtHit())
        {
            trackedBlocks.remove(pos);
            MinecraftClient client = MinecraftClient.getInstance();
            if (success && client != null && client.world != null)
                pendingExclusions.completed(client.world, pos.toImmutable(), tracked, System.currentTimeMillis());
        }
    }

    public static void acknowledged(ClientWorld world, BlockPos pos, BlockState serverState)
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world != world) return;
        boolean removed = serverState.isAir() || serverState.isOf(net.minecraft.block.Blocks.WATER)
                || serverState.isOf(net.minecraft.block.Blocks.LAVA);
        TrackedBlock tracked = pendingExclusions.confirm(world, pos, removed, System.currentTimeMillis());
        if (tracked != null)
            MiningStats.recordBlockMined(tracked.block(), pos, tracked.state(), tracked.nonInstant(),
                    tracked.attackKeyHeld(), tracked.blockedAtHit());
    }

    public static boolean hasPendingExcludedBreak()
    {
        long now = System.currentTimeMillis();
        MinecraftClient client = MinecraftClient.getInstance();
        pendingExclusions.expire(client == null ? null : client.world, now);
        if (pendingExclusions.size() != 0) return true;
        for (TrackedBlock tracked : trackedBlocks.values())
            if (tracked.blockedAtHit() && now - tracked.createdAtMs() <= TRACKED_BLOCK_TTL_MS) return true;
        return false;
    }

    public static void onClientTick(MinecraftClient client)
    {
        pendingExclusions.expire(client == null ? null : client.world, System.currentTimeMillis());
        if (client == null || client.world == null || client.player == null || trackedBlocks.isEmpty())
        {
            return;
        }

        long now = System.currentTimeMillis();
        Iterator<Map.Entry<BlockPos, TrackedBlock>> iterator = trackedBlocks.entrySet().iterator();
        while (iterator.hasNext())
        {
            Map.Entry<BlockPos, TrackedBlock> entry = iterator.next();
            BlockPos pos = entry.getKey();
            TrackedBlock tracked = entry.getValue();
            if (now - tracked.createdAtMs() > TRACKED_BLOCK_TTL_MS)
            {
                iterator.remove();
                continue;
            }

            if (client.world.getBlockState(pos).isAir())
            {
                if (tracked.blockedAtHit())
                {
                    iterator.remove();
                    continue;
                }
                MiningStats.recordBlockMined(tracked.block(), pos, tracked.state(), tracked.nonInstant(),
                        tracked.attackKeyHeld(), tracked.blockedAtHit());
                iterator.remove();
            }
        }
    }

    public static void clear()
    {
        trackedBlocks.clear();
        pendingExclusions.clear();
    }

    public static boolean isSurvivalMiningMode(MinecraftClient client)
    {
        if (client == null || client.player == null || client.interactionManager == null)
        {
            return false;
        }

        GameMode gameMode = client.interactionManager.getCurrentGameMode();
        return gameMode == GameMode.SURVIVAL && client.player.isCreative() == false && client.player.isSpectator() == false;
    }

    private record TrackedBlock(Block block, BlockState state, long createdAtMs, boolean nonInstant,
            boolean attackKeyHeld, boolean blockedAtHit) {}
}
