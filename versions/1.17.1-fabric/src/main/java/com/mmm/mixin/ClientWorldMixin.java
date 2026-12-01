package com.mmm.mixin;

import com.mmm.timer.MmmBlockBreakDetector;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket.Action;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 1.17.1 receives the authoritative world state in the interaction manager's action response. */
@Mixin(ClientPlayerInteractionManager.class)
public class ClientWorldMixin
{
    @Inject(method = "processPlayerActionResponse", at = @At("TAIL"))
    private void mmm$confirmBreak(ClientWorld world, BlockPos pos, BlockState state, Action action,
            boolean approved, CallbackInfo ci)
    {
        if (action != Action.START_DESTROY_BLOCK && action != Action.STOP_DESTROY_BLOCK) return;
        // An approved START with the original block still present is normal for a non-instant break.
        if (approved && action == Action.START_DESTROY_BLOCK && !state.isAir()
                && !state.isOf(Blocks.WATER) && !state.isOf(Blocks.LAVA)) return;
        MmmBlockBreakDetector.acknowledged(world, pos, state, approved);
    }
}
