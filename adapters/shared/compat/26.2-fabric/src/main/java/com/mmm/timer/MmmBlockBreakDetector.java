package com.mmm.timer;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import com.mmm.config.FeatureToggle;
import com.mmm.tracker.FastLeftClickHeldItem;
import com.mmm.tracker.MiningStats;
import com.mmm.util.BlockBreakdownCatalog;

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

        Minecraft client = Minecraft.getInstance();
        if (isSurvivalMiningMode(client) == false || client.level == null)
        {
            return;
        }

        BlockState state = client.level.getBlockState(pos);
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

        float breakingDelta = state.getDestroyProgress(client.player, client.level, pos);
        boolean nonInstant = block == net.minecraft.world.level.block.Blocks.DEEPSLATE && breakingDelta > 0 && breakingDelta < 1;
        trackedBlocks.put(pos.immutable(), new TrackedBlock(block, state, System.currentTimeMillis(), nonInstant,
                blockedAtHit));
    }

    /** Local success is only a prediction. Never charge an offset until vanilla reconciles it. */
    public static void localBreakCompleted(BlockPos pos, boolean success)
    {
        TrackedBlock tracked = trackedBlocks.get(pos);
        if (tracked != null && tracked.blockedAtHit())
        {
            trackedBlocks.remove(pos);
            Minecraft client = Minecraft.getInstance();
            if (success && client != null && client.level != null)
                pendingExclusions.completed(client.level, pos.immutable(), tracked, System.currentTimeMillis());
        }
    }

    public static void acknowledged(ClientLevel world, BlockPos pos, BlockState serverState)
    {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.level != world) return;
        boolean removed = serverState.isAir() || serverState.is(net.minecraft.world.level.block.Blocks.WATER)
                || serverState.is(net.minecraft.world.level.block.Blocks.LAVA);
        TrackedBlock tracked = pendingExclusions.confirm(world, pos, removed, System.currentTimeMillis());
        if (tracked != null)
            MiningStats.recordBlockMined(tracked.block(), pos, tracked.state(), tracked.nonInstant(), tracked.blockedAtHit());
    }

    public static boolean hasPendingExcludedBreak()
    {
        long now = System.currentTimeMillis();
        Minecraft client = Minecraft.getInstance();
        pendingExclusions.expire(client == null ? null : client.level, now);
        if (pendingExclusions.size() != 0) return true;
        for (TrackedBlock tracked : trackedBlocks.values())
            if (tracked.blockedAtHit() && now - tracked.createdAtMs() <= TRACKED_BLOCK_TTL_MS) return true;
        return false;
    }

    public static void onClientTick(Minecraft client)
    {
        pendingExclusions.expire(client == null ? null : client.level, System.currentTimeMillis());
        if (client == null || client.level == null || client.player == null || trackedBlocks.isEmpty())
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

            if (client.level.getBlockState(pos).isAir())
            {
                if (tracked.blockedAtHit())
                {
                    iterator.remove();
                    continue;
                }
                MiningStats.recordBlockMined(tracked.block(), pos, tracked.state(), tracked.nonInstant(), tracked.blockedAtHit());
                iterator.remove();
            }
        }
    }

    public static void clear()
    {
        trackedBlocks.clear();
        pendingExclusions.clear();
    }

    private static boolean isSurvivalMiningMode(Minecraft client)
    {
        if (client == null || client.player == null || client.gameMode == null)
        {
            return false;
        }

        GameType gameMode = client.gameMode.getPlayerMode();
        return gameMode == GameType.SURVIVAL && client.player.isCreative() == false && client.player.isSpectator() == false;
    }

    private record TrackedBlock(Block block, BlockState state, long createdAtMs, boolean nonInstant, boolean blockedAtHit) {}
}
