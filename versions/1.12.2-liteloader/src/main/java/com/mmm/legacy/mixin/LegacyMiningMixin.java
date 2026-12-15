package com.mmm.legacy.mixin;

import com.mmm.inventory.AutoFillItems;
import com.mmm.inventory.ShulkerOpenIntent;
import com.mmm.timer.MmmBlockBreakDetector;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.ClientPlayerInteractionManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientPlayerInteractionManager.class)
public abstract class LegacyMiningMixin {
    @Inject(method = "useBlock", at = @At("HEAD"))
    private void mmm$newBlockUse(LocalClientPlayerEntity player, ClientWorld world, BlockPos pos, Direction face,
                                 Vec3d hit, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        ((ShulkerOpenIntent.Owner) player.networkHandler).mmm$shulkerIntent().clear();
    }

    @Inject(method = "useBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/Block;use(Lnet/minecraft/world/World;Lnet/minecraft/util/math/BlockPos;Lnet/minecraft/block/state/BlockState;Lnet/minecraft/entity/living/player/PlayerEntity;Lnet/minecraft/world/InteractionHand;Lnet/minecraft/util/math/Direction;FFF)Z"))
    private void mmm$useShulker(LocalClientPlayerEntity player, ClientWorld world, BlockPos pos, Direction face,
                                Vec3d hit, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (AutoFillItems.enabled() && AutoFillItems.hasItems() && !player.isSpectator()
                && Minecraft.getInstance().screen == null && player.menu == player.playerMenu
                && world.getBlockState(pos).getBlock() instanceof ShulkerBoxBlock)
            ((ShulkerOpenIntent.Owner) player.networkHandler).mmm$shulkerIntent().click(player, world,
                    net.minecraft.block.Block.REGISTRY.getKey(world.getBlockState(pos).getBlock()).toString());
    }

    @Unique private MmmBlockBreakDetector.BreakAttempt mmm$attempt;

    @Inject(method = "finishMiningBlock", at = @At("HEAD"))
    private void mmm$capture(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        mmm$attempt = MmmBlockBreakDetector.beginBreak(pos);
    }

    @Inject(method = "finishMiningBlock", at = @At("RETURN"))
    private void mmm$completed(BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        MmmBlockBreakDetector.completeBreak(mmm$attempt, cir.getReturnValueZ());
        mmm$attempt = null;
    }
}
