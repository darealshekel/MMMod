package com.mmm.mixin;

import com.mmm.feature.FlatDigger;
import com.mmm.feature.PerimeterWallDigHelper;
import com.mmm.inventory.AutoFillItems;
import com.mmm.inventory.AutoFillScreenAccess;
import com.mmm.inventory.ShulkerOpenIntent;
import com.mmm.timer.MmmBlockBreakDetector;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MultiPlayerGameMode.class)
public class ClientPlayerInteractionManagerMixin
{
    @Inject(method = "useItemOn", at = @At("HEAD"))
    private void mmm$newBlockUse(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
                                 CallbackInfoReturnable<InteractionResult> cir) {
        ((ShulkerOpenIntent.Owner) player.connection).mmm$shulkerIntent().clear();
    }

    @Inject(method = "performUseItemOn", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;useWithoutItem(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/player/Player;Lnet/minecraft/world/phys/BlockHitResult;)Lnet/minecraft/world/InteractionResult;"))
    private void mmm$useShulker(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
                                CallbackInfoReturnable<InteractionResult> cir) {
        if (AutoFillItems.enabled() && AutoFillItems.hasItems() && !player.isSpectator()
                && AutoFillScreenAccess.current() == null && player.containerMenu == player.inventoryMenu
                && player.level().getBlockState(hit.getBlockPos()).getBlock() instanceof ShulkerBoxBlock box)
            ((ShulkerOpenIntent.Owner) player.connection).mmm$shulkerIntent().click(player, player.level(),
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(box).toString());
    }

    @Inject(method = "destroyBlock(Lnet/minecraft/core/BlockPos;)Z", at = @At("RETURN"))
    private void mmm$confirmLocalExclusion(BlockPos pos, CallbackInfoReturnable<Boolean> cir)
    {
        MmmBlockBreakDetector.localBreakCompleted(pos, cir.getReturnValueZ());
    }

    @Inject(method = "startDestroyBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z", at = @At("HEAD"), cancellable = true)
    private void mmm$blockAttackBelowFeet(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir)
    {
        if (FlatDigger.shouldBlock(pos) || PerimeterWallDigHelper.isPositionDisallowed(pos))
        {
            cir.setReturnValue(false);
            cir.cancel();
            return;
        }

        MmmBlockBreakDetector.trackAttack(pos);
    }

    @Inject(method = "continueDestroyBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z", at = @At("HEAD"), cancellable = true)
    private void mmm$blockProgressBelowFeet(BlockPos pos, Direction direction, CallbackInfoReturnable<Boolean> cir)
    {
        if (FlatDigger.shouldBlock(pos) || PerimeterWallDigHelper.isPositionDisallowed(pos))
        {
            cir.setReturnValue(true);
            cir.cancel();
        }
    }
}
