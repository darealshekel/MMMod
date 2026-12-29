package com.mmm.hud;

import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

/** Native pixel format, resource lookup and GUI transforms for this Yarn renderer. */
final class FlightTexture {
    static InputStream open(Identifier id) throws IOException {
        return MinecraftClient.getInstance().getResourceManager().open(id);
    }

    static NativeImageBackedTexture create(int width, int height) {
        return new NativeImageBackedTexture("MMM session flight", width, height, false);
    }

    static int read(NativeImage image, int x, int y) {
        return image.getColorArgb(x, y);
    }

    static void write(NativeImage image, int x, int y, int argb) {
        image.setColorArgb(x, y, argb);
    }

    static void release(Identifier id, NativeImageBackedTexture texture) {
        MinecraftClient.getInstance().getTextureManager().destroyTexture(id);
    }

    static void draw(DrawContext c, Identifier id, int x, int y, int w, int h) {
        c.drawTexture(net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, w, h, w, h);
    }

    static void scaled(DrawContext c, String text, int x, int y, float size, int color) {
        var matrices = c.getMatrices();
        matrices.pushMatrix();
        try {
            matrices.translate(x, y);
            matrices.scale(size, size);
            c.drawText(MinecraftClient.getInstance().textRenderer, text, 0, 0, color, false);
        } finally {
            matrices.popMatrix();
        }
    }
}
