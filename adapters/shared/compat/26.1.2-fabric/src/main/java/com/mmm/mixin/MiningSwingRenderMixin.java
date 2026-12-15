package com.mmm.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mmm.config.Configs;
import com.mmm.feature.MiningSwing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ItemInHandRenderer.class)
public abstract class MiningSwingRenderMixin {
    @ModifyExpressionValue(method = {"renderHandsWithItems", "submitHandsWithItems"},
            at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;getAttackAnim(F)F"))
    private float mmm$miningSwing(float vanilla, float tickDelta) {
        var player = Minecraft.getInstance().player;
        if (player == null || player.swingingArm == InteractionHand.OFF_HAND || Configs.Generic.NO_SWINGING_ANIMATION.getBooleanValue()) {
            MiningSwing.LOCAL.stop();
            return vanilla;
        }
        return MiningSwing.LOCAL.progress(player.getId(), player.getMainHandItem().getItem(), player.tickCount,
                tickDelta, vanilla, Configs.Generic.MINING_SWING_SPEED.getIntegerValue());
    }
}
