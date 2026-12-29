package com.mmm.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mmm.config.Configs.Generic;
import com.mmm.feature.HandView;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(HeldItemRenderer.class)
public abstract class HandViewMixin {
    @Shadow private ItemStack offHand;

    @Unique
    private static float mmm$size(Hand hand) {
        double size = (hand == Hand.MAIN_HAND ? Generic.MAIN_HAND_SIZE : Generic.OFF_HAND_SIZE).getDoubleValue();
        return HandView.scale(size);
    }

    @WrapWithCondition(method = "renderItem(FLnet/minecraft/client/util/math/MatrixStack;"
            + "Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;"
            + "Lnet/minecraft/client/network/ClientPlayerEntity;I)V", require = 2,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/item/HeldItemRenderer;"
            + "renderFirstPersonItem(Lnet/minecraft/client/network/AbstractClientPlayerEntity;"
            + "FFLnet/minecraft/util/Hand;FLnet/minecraft/item/ItemStack;"
            + "FLnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;I)V"))
    private boolean mmm$showHand(HeldItemRenderer renderer, AbstractClientPlayerEntity player,
                                 float delta, float pitch, Hand hand, float swing, ItemStack stack,
                                 float equip, MatrixStack matrices, OrderedRenderCommandQueue queue, int light) {
        return Generic.HAND_VIEW.getBooleanValue() && mmm$size(hand) != 0.0F;
    }

    // Change only the pushed frame. Vanilla pops it before the other hand or later renders.
    @ModifyVariable(method = "renderFirstPersonItem", argsOnly = true, ordinal = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/util/math/MatrixStack;push()V",
                    shift = At.Shift.AFTER))
    private MatrixStack mmm$scaleHand(MatrixStack matrices, AbstractClientPlayerEntity player,
                                      float delta, float pitch, Hand hand, float swing, ItemStack stack) {
        float size = mmm$size(hand);
        if (size == 1.0F) return matrices;
        boolean main = hand == Hand.MAIN_HAND;
        boolean right = main == (player.getMainArm() == Arm.RIGHT);
        boolean centered = main && stack.contains(DataComponentTypes.MAP_ID) && offHand.isEmpty();
        matrices.translate(HandView.offsetX(size, right, centered), HandView.offsetY(size), HandView.offsetZ(size));
        matrices.scale(size, size, size);
        return matrices;
    }

    @WrapWithCondition(method = {"renderFirstPersonItem", "renderMapInOneHand"}, require = 2,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/item/HeldItemRenderer;"
            + "renderArmHoldingItem(Lnet/minecraft/client/util/math/MatrixStack;"
            + "Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;"
            + "IFFLnet/minecraft/util/Arm;)V"))
    private boolean mmm$showBareArm(HeldItemRenderer renderer, MatrixStack matrices,
                                    OrderedRenderCommandQueue queue, int light, float equip, float swing,
                                    Arm arm) {
        return Generic.SHOW_ARMS.getBooleanValue();
    }

    // A two-handed map draws both arms from a single main-hand pass.
    @WrapWithCondition(method = "renderMapInBothHands", require = 2,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/item/HeldItemRenderer;"
            + "renderArm(Lnet/minecraft/client/util/math/MatrixStack;"
            + "Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;"
            + "ILnet/minecraft/util/Arm;)V"))
    private boolean mmm$showMapArm(HeldItemRenderer renderer, MatrixStack matrices,
                                   OrderedRenderCommandQueue queue, int light, Arm arm) {
        if (!Generic.SHOW_ARMS.getBooleanValue()) return false;
        var player = MinecraftClient.getInstance().player;
        return player == null || arm == player.getMainArm() || mmm$size(Hand.OFF_HAND) != 0.0F;
    }
}
