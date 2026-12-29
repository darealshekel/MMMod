package com.mmm.hud;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.texture.DynamicTexture;

final class FlightPlatform implements AutoCloseable {
    private final DynamicTexture texture;

    FlightPlatform(int width, int height) {
        texture = new DynamicTexture("MMM session replay", width, height, false);
    }

    NativeImage pixels() { return texture.getPixels(); }
    void upload() { texture.upload(); }

    void blit(GuiGraphicsExtractor c, int x, int y, int width, int height) {
        c.blit(texture.getTextureView(), texture.getSampler(), x, y, x + width, y + height, 0, 1, 0, 1);
    }

    static SimpleSoundInstance sound(SoundEvent event, float pitch, float volume) {
        return SimpleSoundInstance.forUI(event, pitch, volume);
    }

    static SoundEvent impact(BlockState state) {
        return state.getSoundType().getBreakSound();
    }

    @Override public void close() { texture.close(); }
}
