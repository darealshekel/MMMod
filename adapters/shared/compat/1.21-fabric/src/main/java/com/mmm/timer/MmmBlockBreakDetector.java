package com.mmm.timer;

import com.mmm.config.FeatureToggle;
import com.mmm.tracker.FastLeftClickHeldItem;
import com.mmm.tracker.MiningStats;
import com.mmm.util.BlockBreakdownCatalog;

import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;

public final class MmmBlockBreakDetector
{
    private static final ConfirmedBreaks<BlockPos, BreakAttempt> PENDING = new ConfirmedBreaks<>(BreakAttempt::blockedAtHit);
    private static BreakAttempt inProgress;
    private static long inProgressAtMs;

    private MmmBlockBreakDetector()
    {
    }

    /** Both input flags are captured when the break starts, not when the server confirms it. */
    public record BreakAttempt(ClientWorld world, BlockPos position, BlockState state, boolean nonInstant,
            boolean attackKeyHeld, boolean blockedAtHit) {}

    public static BreakAttempt beginBreak(BlockPos pos)
    {
        inProgress = null;
        if (pos == null)
        {
            return null;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (isSurvivalMiningMode(client) == false || client.world == null)
        {
            return null;
        }

        boolean blockedAtHit = FastLeftClickHeldItem.blocksMining();
        if (!blockedAtHit && !FeatureToggle.MMM_MINING_TRACKER.getBooleanValue())
        {
            return null;
        }

        BlockState state = client.world.getBlockState(pos);
        if (state == null || state.isAir())
        {
            return null;
        }

        Block block = state.getBlock();
        if (BlockBreakdownCatalog.isValid(block) == false)
        {
            return null;
        }

        float breakingDelta = block == Blocks.DEEPSLATE ? state.calcBlockBreakingDelta(client.player, client.world, pos) : 0;
        boolean nonInstant = block == net.minecraft.block.Blocks.DEEPSLATE && breakingDelta > 0 && breakingDelta < 1;
        BreakAttempt attempt = new BreakAttempt(client.world, pos.toImmutable(), state, nonInstant,
                MiningStats.isAttackKeyHeld(), blockedAtHit);
        if (blockedAtHit)
        {
            inProgress = attempt;
            inProgressAtMs = System.currentTimeMillis();
        }
        return attempt;
    }

    public static void completeBreak(BreakAttempt attempt, boolean success)
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (inProgress == attempt) inProgress = null;
        if (success && attempt != null && client.world == attempt.world())
            PENDING.completed(attempt.world(), attempt.position(), attempt, System.currentTimeMillis());
    }

    public static boolean hasPendingExcludedBreak()
    {
        MinecraftClient client = MinecraftClient.getInstance();
        ClientWorld world = client == null ? null : client.world;
        long now = System.currentTimeMillis();
        if (inProgress != null && (inProgress.world() != world || now - inProgressAtMs > 30_000L))
            inProgress = null;
        PENDING.expire(world, now);
        return inProgress != null || PENDING.hasTracked();
    }

    public static void acknowledged(ClientWorld world, BlockPos pos, BlockState serverState)
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.world != world) return;
        boolean removed = serverState.isAir() || serverState.isOf(Blocks.WATER) || serverState.isOf(Blocks.LAVA);
        BreakAttempt attempt = PENDING.confirm(world, pos, removed, System.currentTimeMillis());
        if (attempt != null && isSurvivalMiningMode(client))
            MiningStats.recordBlockMined(attempt.state().getBlock(), pos, attempt.state(), attempt.nonInstant(),
                    attempt.attackKeyHeld(), attempt.blockedAtHit());
    }

    public static void onClientTick(MinecraftClient client)
    {
        PENDING.expire(client == null ? null : client.world, System.currentTimeMillis());
    }

    public static void clear()
    {
        PENDING.clear();
        inProgress = null;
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

}
