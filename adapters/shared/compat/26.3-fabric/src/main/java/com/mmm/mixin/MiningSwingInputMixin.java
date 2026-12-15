package com.mmm.mixin;

import com.mmm.config.Configs;
import com.mmm.feature.MiningSwing;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
public abstract class MiningSwingInputMixin {
    @ModifyArg(method = {"startAttack", "continueAttack"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;swing(Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/item/component/SwingAnimation;Z)Z"))
    private InteractionHand mmm$onSwing(InteractionHand hand) {
        var client = (Minecraft) (Object) this;
        var player = client.player;
        int speed = Configs.Generic.MINING_SWING_SPEED.getIntegerValue();
        if (hand != InteractionHand.MAIN_HAND || player == null || speed == 0 || Configs.Generic.NO_SWINGING_ANIMATION.getBooleanValue()
                || client.hitResult == null || client.hitResult.getType() != HitResult.Type.BLOCK) {
            MiningSwing.LOCAL.stop();
            return hand;
        }
        MiningSwing.LOCAL.mine(player.getId(), player.getMainHandItem().getItem(), player.tickCount,
                ((SwingDurationAccessor) player).mmm$swingDuration(player.getMainHandItem().getAttackAnimation()), speed);
        return hand;
    }

    @Inject(method = "startUseItem", at = @At("HEAD"))
    private void mmm$stopMiningSwing(CallbackInfo ci) {
        MiningSwing.LOCAL.stop();
    }
}
