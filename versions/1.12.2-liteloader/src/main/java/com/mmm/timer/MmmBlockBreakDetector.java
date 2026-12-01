package com.mmm.timer;

import com.mmm.config.FeatureToggle;
import com.mmm.tracker.MiningStats;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.GameMode;

public final class MmmBlockBreakDetector {
    private static final ConfirmedBreaks<BlockPos, BreakAttempt> PENDING = new ConfirmedBreaks<>();
    private static boolean awaitingExcludedBreak;

    private MmmBlockBreakDetector() {}

    public record BreakAttempt(ClientWorld world, BlockPos position, BlockState state, boolean excluded) {}

    public static BreakAttempt beginBreak(BlockPos pos) {
        Minecraft client = Minecraft.getInstance();
        return beginBreak(client, pos, MiningStats.attackHeld(client));
    }

    static BreakAttempt beginBreak(Minecraft client, BlockPos pos, boolean attackHeld) {
        if (pos == null || !survival(client) || client.world == null) return null;
        boolean excluded = MiningStats.blocksCurrentBreak(client, attackHeld);
        // Absolute server stats can still be imported when the local tracker is off.
        if (!excluded && !FeatureToggle.MMM_MINING_TRACKER.getBooleanValue()) return null;
        BlockState state = client.world.getBlockState(pos);
        if (state.getMaterial() == Material.AIR) return null;
        return new BreakAttempt(client.world, pos.immutable(), state, excluded);
    }

    public static void completeBreak(BreakAttempt attempt, boolean success) {
        if (success && attempt != null && Minecraft.getInstance().world == attempt.world()) {
            PENDING.completed(attempt.world(), attempt.position(), attempt, System.currentTimeMillis());
            awaitingExcludedBreak |= attempt.excluded();
        }
    }

    public static void acknowledged(BlockPos pos, BlockState state) {
        Minecraft client = Minecraft.getInstance();
        Material material = state.getMaterial();
        boolean removed = material == Material.AIR || material == Material.WATER || material == Material.LAVA;
        BreakAttempt attempt = PENDING.confirm(client.world, pos, removed, System.currentTimeMillis());
        if (PENDING.size() == 0) awaitingExcludedBreak = false;
        if (attempt != null && survival(client) && (attempt.excluded() || FeatureToggle.MMM_MINING_TRACKER.getBooleanValue()))
            MiningStats.recordBlockMined(attempt.state().getBlock(), pos, attempt.state(), attempt.excluded());
    }

    public static void onClientTick(Minecraft client) {
        PENDING.expire(client.world, System.currentTimeMillis());
        if (PENDING.size() == 0) awaitingExcludedBreak = false;
    }

    // The server can send absolute scores/stats before its removal acknowledgment.
    // Conservatively wait for this batch of predictions to settle before importing them.
    public static boolean awaitingExcludedBreak() { return awaitingExcludedBreak; }

    public static void clear() { PENDING.clear(); awaitingExcludedBreak = false; }

    private static boolean survival(Minecraft client) {
        return client != null && client.player != null && client.interactionManager != null
                && client.interactionManager.getGameMode() == GameMode.SURVIVAL;
    }
}
