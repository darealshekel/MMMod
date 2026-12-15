package com.mmm.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mmm.config.Configs;
import com.mmm.feature.MiningSwing;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(HeldItemRenderer.class)
public abstract class MiningSwingRenderMixin {
    @ModifyExpressionValue(method = "renderItem(FLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/network/ClientPlayerEntity;I)V",
            at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;getHandSwingProgress(F)F"))
    private float mmm$miningSwing(float vanilla, float tickDelta) {
        var player = MinecraftClient.getInstance().player;
        if (player == null || player.preferredHand == Hand.OFF_HAND || Configs.Generic.NO_SWINGING_ANIMATION.getBooleanValue()) {
            MiningSwing.LOCAL.stop();
            return vanilla;
        }
        return MiningSwing.LOCAL.progress(player.getId(), player.getMainHandStack().getItem(), player.age,
                tickDelta, vanilla, Configs.Generic.MINING_SWING_SPEED.getIntegerValue());
    }
}
