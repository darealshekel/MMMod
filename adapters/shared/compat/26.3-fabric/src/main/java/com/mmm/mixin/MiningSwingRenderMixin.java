package com.mmm.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mmm.config.Configs;
import com.mmm.feature.MiningSwing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class MiningSwingRenderMixin {
    @ModifyExpressionValue(method = "submitHandsWithItems",
            at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;swingAnimation:F"))
    private float mmm$miningSwing(float vanilla, float tickDelta,
            com.mojang.blaze3d.vertex.PoseStack poses, net.minecraft.client.renderer.SubmitNodeCollector collector,
            net.minecraft.client.renderer.state.level.PlayerRenderState playerState,
            net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState hands) {
        var player = Minecraft.getInstance().player;
        if (player == null || hands.attackHand == InteractionHand.OFF_HAND || Configs.Generic.NO_SWINGING_ANIMATION.getBooleanValue()) {
            MiningSwing.LOCAL.stop();
            return vanilla;
        }
        return MiningSwing.LOCAL.progress(player.getId(), player.getMainHandItem().getItem(), player.tickCount,
                tickDelta, vanilla, Configs.Generic.MINING_SWING_SPEED.getIntegerValue());
    }
}
