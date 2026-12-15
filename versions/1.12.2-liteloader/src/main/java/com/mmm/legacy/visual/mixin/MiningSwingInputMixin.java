package com.mmm.legacy.visual.mixin;

import com.mmm.config.Configs;
import com.mmm.feature.MiningSwing;
import net.minecraft.client.Minecraft;
import net.minecraft.world.HitResult;
import net.minecraft.world.InteractionHand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MiningSwingInputMixin {
    @Inject(method = {"doAttack", "handleMouseDown"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/entity/living/player/LocalClientPlayerEntity;swingArm(Lnet/minecraft/world/InteractionHand;)V"), require = 2)
    private void mmm$miningSwing(CallbackInfo ci) {
        Minecraft client = (Minecraft)(Object)this;
        var player = client.player;
        int speed = Configs.Generic.MINING_SWING_SPEED.getIntegerValue();
        if (player == null || speed == 0 || Configs.Generic.NO_SWINGING_ANIMATION.getBooleanValue()
                || client.crosshairTarget == null || client.crosshairTarget.type != HitResult.Type.BLOCK) {
            MiningSwing.LOCAL.stop();
            return;
        }
        MiningSwing.LOCAL.mine(player.getNetworkId(), player.getItemInHand(InteractionHand.MAIN_HAND).getItem(),
                player.ticks, ((SwingDurationAccessor)player).mmm$swingDuration(), speed);
    }

    @Inject(method = "doUse", at = @At("HEAD"))
    private void mmm$stopMiningSwing(CallbackInfo ci) {
        MiningSwing.LOCAL.stop();
    }
}
