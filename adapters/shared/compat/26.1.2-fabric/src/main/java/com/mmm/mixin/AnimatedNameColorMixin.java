package com.mmm.mixin;

import com.mmm.tags.AnimatedNameColor;
import net.minecraft.network.chat.TextColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(targets = "net.minecraft.client.gui.Font$PreparedTextBuilder")
abstract class AnimatedNameColorMixin {
    @Redirect(method = "getTextColor", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/chat/TextColor;getValue()I"))
    private int mmm$animateSupporterLetter(TextColor color) {
        return AnimatedNameColor.drawRgb(color, color.getValue());
    }
}
