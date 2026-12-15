package com.mmm.mixin;

import com.mmm.config.Configs;
import com.mmm.feature.MiningSwing;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftClient.class)
public abstract class MiningSwingInputMixin {
    // Observe the same hand argument across both void and boolean versions of doAttack.
    @ModifyArg(method = {"doAttack", "handleBlockBreaking"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/network/ClientPlayerEntity;swingHand(Lnet/minecraft/util/Hand;)V"))
    private Hand mmm$onSwing(Hand hand) {
        var client = (MinecraftClient) (Object) this;
        var player = client.player;
        int speed = Configs.Generic.MINING_SWING_SPEED.getIntegerValue();
        if (hand != Hand.MAIN_HAND || player == null || speed == 0 || Configs.Generic.NO_SWINGING_ANIMATION.getBooleanValue()
                || client.crosshairTarget == null || client.crosshairTarget.getType() != HitResult.Type.BLOCK) {
            MiningSwing.LOCAL.stop();
            return hand;
        }
        MiningSwing.LOCAL.mine(player.getId(), player.getMainHandStack().getItem(), player.age,
                ((SwingDurationAccessor) player).mmm$swingDuration(), speed);
        return hand;
    }

    @Inject(method = "doItemUse", at = @At("HEAD"))
    private void mmm$stopMiningSwing(CallbackInfo ci) {
        MiningSwing.LOCAL.stop();
    }
}
