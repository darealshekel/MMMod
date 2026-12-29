package com.mmm.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mmm.config.Configs.Generic;
import com.mmm.feature.HandView;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class HandViewMixin {
    @Unique
    private static float mmm$size(InteractionHand hand) {
        double size = (hand == InteractionHand.MAIN_HAND ? Generic.MAIN_HAND_SIZE : Generic.OFF_HAND_SIZE).getDoubleValue();
        return HandView.scale(size);
    }

    @WrapWithCondition(method = "submitHandsWithItems", require = 2,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;"
            + "submitArmWithItem(Lnet/minecraft/client/renderer/state/level/PlayerRenderState;"
            + "Lnet/minecraft/client/renderer/state/level/FirstPersonHandsAndItemsRenderState;"
            + "FFLnet/minecraft/world/InteractionHand;FLnet/minecraft/world/item/ItemStack;"
            + "FLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;I)V"))
    private boolean mmm$showHand(FirstPersonHandsAndItemsRenderer renderer,
                                 PlayerRenderState player, FirstPersonHandsAndItemsRenderState hands,
                                 float delta, float pitch, InteractionHand hand, float swing, ItemStack stack,
                                 float equip, PoseStack matrices, SubmitNodeCollector queue, int light) {
        return Generic.HAND_VIEW.getBooleanValue() && mmm$size(hand) != 0.0F;
    }

    // Change only the pushed frame. Vanilla pops it before the other hand or later renders.
    @ModifyVariable(method = "submitArmWithItem", argsOnly = true, ordinal = 0,
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V",
                    shift = At.Shift.AFTER))
    private PoseStack mmm$scaleHand(PoseStack matrices,
                                    PlayerRenderState player, FirstPersonHandsAndItemsRenderState hands,
                                    float delta, float pitch, InteractionHand hand, float swing, ItemStack stack) {
        float size = mmm$size(hand);
        if (size == 1.0F) return matrices;
        boolean main = hand == InteractionHand.MAIN_HAND;
        boolean right = main == (player.avatarRenderState.mainArm == HumanoidArm.RIGHT);
        boolean centered = main && stack.has(DataComponents.MAP_ID) && hands.offHandItem.isEmpty();
        matrices.translate(HandView.offsetX(size, right, centered), HandView.offsetY(size), HandView.offsetZ(size));
        matrices.scale(size, size, size);
        return matrices;
    }

    @WrapWithCondition(method = {"submitArmWithItem", "submitOneHandedMap"}, require = 2,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;"
            + "submitPlayerArm(Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;IFF"
            + "Lnet/minecraft/world/InteractionHand;Lnet/minecraft/world/entity/HumanoidArm;"
            + "Lnet/minecraft/client/renderer/state/level/PlayerRenderState;)V"))
    private boolean mmm$showBareArm(FirstPersonHandsAndItemsRenderer renderer, PoseStack matrices,
                                    SubmitNodeCollector queue, int light, float equip, float swing,
                                    InteractionHand hand, HumanoidArm arm, PlayerRenderState player) {
        return Generic.SHOW_ARMS.getBooleanValue();
    }

    // A two-handed map draws both arms from a single main-hand pass.
    @WrapWithCondition(method = "submitTwoHandedMap", require = 2,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/FirstPersonHandsAndItemsRenderer;"
            + "submitMapHand(Lcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/SubmitNodeCollector;ILnet/minecraft/world/entity/HumanoidArm;"
            + "Lnet/minecraft/client/renderer/state/level/PlayerRenderState;)V"))
    private boolean mmm$showMapArm(FirstPersonHandsAndItemsRenderer renderer, PoseStack matrices,
                                   SubmitNodeCollector queue, int light, HumanoidArm arm, PlayerRenderState player) {
        if (!Generic.SHOW_ARMS.getBooleanValue()) return false;
        return arm == player.avatarRenderState.mainArm || mmm$size(InteractionHand.OFF_HAND) != 0.0F;
    }
}
