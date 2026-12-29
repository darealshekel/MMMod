package com.mmm.legacy.visual.mixin;

import com.mmm.config.Configs.Generic;
import com.mmm.feature.HandView;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.ClientPlayerEntity;
import net.minecraft.client.render.ItemInHandRenderer;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.entity.living.Arm;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
public abstract class HandViewMixin {
    @Shadow private ItemStack itemInOffHand;

    @Unique
    private static float mmm$size(InteractionHand hand) {
        return HandView.scale((hand == InteractionHand.MAIN_HAND
                ? Generic.MAIN_HAND_SIZE : Generic.OFF_HAND_SIZE).getDoubleValue());
    }

    @Inject(method = "renderHandInFirstPerson", at = @At("HEAD"), cancellable = true)
    private void mmm$hideHand(ClientPlayerEntity player, float delta, float pitch, InteractionHand hand,
                              float swing, ItemStack stack, float equip, CallbackInfo ci) {
        if (!Generic.HAND_VIEW.getBooleanValue() || mmm$size(hand) == 0) ci.cancel();
    }

    @Inject(method = "renderHandInFirstPerson", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/render/platform/GlStateManager;pushMatrix()V", shift = At.Shift.AFTER))
    private void mmm$scaleHand(ClientPlayerEntity player, float delta, float pitch, InteractionHand hand,
                               float swing, ItemStack stack, float equip, CallbackInfo ci) {
        float size = mmm$size(hand);
        if (size == 1) return;
        boolean main = hand == InteractionHand.MAIN_HAND;
        boolean right = main == (player.getMainArm() == Arm.RIGHT);
        boolean centered = main && stack.getItem() == Items.FILLED_MAP && itemInOffHand.isEmpty();
        GlStateManager.translatef(HandView.offsetX(size, right, centered), HandView.offsetY(size), HandView.offsetZ(size));
        GlStateManager.scalef(size, size, size);
    }

    @Inject(method = "renderHand", at = @At("HEAD"), cancellable = true)
    private void mmm$hideBareArm(CallbackInfo ci) {
        if (!Generic.SHOW_ARMS.getBooleanValue()) ci.cancel();
    }

    // Both arms for a centered map render in the main-hand pass.
    @Inject(method = "renderArm", at = @At("HEAD"), cancellable = true)
    private void mmm$hideMapArm(Arm arm, CallbackInfo ci) {
        ClientPlayerEntity player = Minecraft.getInstance().player;
        if (!Generic.SHOW_ARMS.getBooleanValue() || (player != null && arm != player.getMainArm()
                && mmm$size(InteractionHand.OFF_HAND) == 0)) ci.cancel();
    }
}
