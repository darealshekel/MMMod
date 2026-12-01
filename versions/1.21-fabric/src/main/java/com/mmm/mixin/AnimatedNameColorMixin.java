package com.mmm.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mmm.tags.AnimatedNameColor;
import net.minecraft.text.TextColor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(targets = "net.minecraft.client.font.TextRenderer$Drawer")
abstract class AnimatedNameColorMixin {
    @ModifyExpressionValue(method = "accept", at = @At(value = "INVOKE", target = "Lnet/minecraft/text/TextColor;getRgb()I"))
    private int mmm$animateSupporterLetter(int rgb, @Local TextColor color) {
        return AnimatedNameColor.drawRgb(color, rgb);
    }
}
