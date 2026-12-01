package com.mmm.legacy.social.mixin;

import com.mmm.tags.LegacyNameColor;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.platform.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(TextRenderer.class)
public abstract class SocialNameColorMixin {
    @Shadow private float a;

    @Redirect(method = "drawLayer(Ljava/lang/String;Z)V", at = @At(value = "INVOKE",
            target = "Ljava/lang/String;charAt(I)C", ordinal = 0, remap = false))
    private char mmm$sampleGlyph(String line, int index, String text, boolean shadow) {
        char ch = line.charAt(index);
        if (ch != '\u00a7' && index >= 12 && line.charAt(index - 2) == '\u00a7') {
            int rgb = LegacyNameColor.rgb(line, index, System.nanoTime() / 1_000_000L);
            if (rgb >= 0) {
                float divisor = shadow ? 1020f : 255f;
                GlStateManager.color4f((rgb >> 16) / divisor, ((rgb >> 8) & 255) / divisor, (rgb & 255) / divisor, a);
            }
        }
        return ch;
    }
}
