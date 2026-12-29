package com.mmm.hud;

import java.io.IOException;
import java.io.InputStream;
import com.mmm.compat.DrawContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

/** Native pixel format, resource lookup and GUI transforms for this Yarn renderer. */
final class FlightTexture {
    static InputStream open(Identifier id) throws IOException {
        return MinecraftClient.getInstance().getResourceManager().getResource(id).getInputStream();
    }

    static NativeImageBackedTexture create(int width, int height) {
        return new NativeImageBackedTexture(width, height, false);
    }

    // Earlier NativeImage versions store ABGR.
    private static int swap(int color) {
        return (color & 0xff00ff00) | ((color & 255) << 16) | ((color >>> 16) & 255);
    }

    static int read(NativeImage image, int x, int y) {
        return swap(image.getColor(x, y));
    }

    static void write(NativeImage image, int x, int y, int argb) {
        image.setColor(x, y, swap(argb));
    }

    static void release(Identifier id, NativeImageBackedTexture texture) {
        // destroyTexture only deletes the GL name on this client.
        texture.close();
    }

    static void draw(DrawContext c, Identifier id, int x, int y, int w, int h) {
        c.drawTexture(id, x, y, 0f, 0f, w, h, w, h);
    }

    static void scaled(DrawContext c, String text, int x, int y, float size, int color) {
        var matrices = c.getMatrices();
        matrices.push();
        try {
            matrices.translate(x, y, 0);
            matrices.scale(size, size, 1);
            c.drawText(MinecraftClient.getInstance().textRenderer, text, 0, 0, color, false);
        } finally {
            matrices.pop();
        }
    }
}
