package com.mmm.hud;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureProvider2d;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.ARGB;

public final class GoalProgressTexture extends TextureProvider2d
{
    private static final Identifier VANILLA_TEXTURE = Identifier.withDefaultNamespace("textures/gui/sprites/hud/experience_bar_progress.png");
    private static final Identifier MASK = Identifier.fromNamespaceAndPath("mmm", "dynamic/goal_progress");
    private static final GoalProgressTexture PROVIDER = new GoalProgressTexture();
    private static TextureManager registeredManager;
    private volatile boolean available;

    private GoalProgressTexture()
    {
    }

    public static Identifier getMask()
    {
        Minecraft client = Minecraft.getInstance();
        if (client == null)
        {
            return null;
        }

        TextureManager manager = client.getTextureManager();
        if (manager != registeredManager)
        {
            registeredManager = manager;
            try
            {
                manager.registerProvider(MASK, PROVIDER);
                // Registration is lazy. Resolve now so a failed load uses the solid bar.
                manager.getTexture(MASK);
            }
            catch (RuntimeException exception)
            {
                PROVIDER.available = false;
            }
        }
        return PROVIDER.available ? MASK : null;
    }

    @Override
    public TextureContents prepareState(ResourceManager resources, Identifier id) throws IOException
    {
        try (InputStream stream = resources.open(VANILLA_TEXTURE);
             NativeImage source = NativeImage.read(stream))
        {
            // Preserve the original shading and alpha; the GUI applies the goal color at draw time.
            NativeImage mask = source.mappedCopy(pixel -> {
                int shade = Math.max(ARGB.red(pixel), Math.max(ARGB.green(pixel), ARGB.blue(pixel)));
                return ARGB.color(ARGB.alpha(pixel), shade, shade, shade);
            });
            available = true;
            return new TextureContents(mask, null);
        }
    }

    @Override
    public TextureContents missingState()
    {
        available = false;
        return super.missingState();
    }
}
