package com.mmm.mixin;

import com.mmm.inventory.YarnShulkerAutoFill;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientPlayerInteractionManager.class)
abstract class AutoFillInteractionMixin {
    @Inject(method = "interactBlock", at = @At("HEAD"))
    private void mmm$newBlockUse(CallbackInfoReturnable<ActionResult> cir) {
        YarnShulkerAutoFill.clear();
    }

    @Inject(method = "interactBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/block/BlockState;onUse(Lnet/minecraft/world/World;Lnet/minecraft/entity/player/PlayerEntity;Lnet/minecraft/util/Hand;Lnet/minecraft/util/hit/BlockHitResult;)Lnet/minecraft/util/ActionResult;"))
    private void mmm$useShulker(ClientPlayerEntity player, ClientWorld world, Hand hand, BlockHitResult hit,
                                CallbackInfoReturnable<ActionResult> cir) {
        YarnShulkerAutoFill.clicked(player, hit);
    }
}
