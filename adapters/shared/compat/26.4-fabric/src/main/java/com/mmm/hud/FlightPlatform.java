package com.mmm.hud;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.level.block.state.BlockState;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;

final class FlightPlatform implements AutoCloseable {
    private final NativeImage image;
    private TextureResources texture;

    FlightPlatform(int width, int height) {
        image = new NativeImage(width, height, false);
    }

    NativeImage pixels() { return image; }

    void upload() {
        if (texture == null) texture = TextureResources.from2dImage(() -> "MMM session replay", image);
        else image.writeToGpuTexture(RenderSystem.getDevice().createCommandEncoder(), texture.texture());
    }

    void blit(GuiGraphicsExtractor c, int x, int y, int width, int height) {
        c.blit(texture.textureView(), texture.sampler(), x, y, x + width, y + height, 0, 1, 0, 1);
    }

    static SimpleSoundInstance sound(SoundEvent event, float pitch, float volume) {
        return SimpleSoundInstance.forUI(Holder.direct(event), pitch, volume);
    }

    static SoundEvent impact(BlockState state) {
        Minecraft client = Minecraft.getInstance();
        if (client.level != null) return state.getSounds(client.level).breakSound().map(Holder::value).orElse(null);
        // The level's sound-set registry is gone when the report follows a disconnect.
        var key = state.getSounds().map(k -> k.identifier()).orElse(Identifier.withDefaultNamespace("stone"));
        var id = Identifier.fromNamespaceAndPath(key.getNamespace(), "block." + key.getPath() + ".break");
        if (client.getSoundManager().getSoundEvent(id) == null) id = Identifier.withDefaultNamespace("block.stone.break");
        return SoundEvent.createVariableRangeEvent(id);
    }

    @Override public void close() {
        if (texture != null) texture.close();
        image.close();
    }
}
