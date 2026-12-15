package com.mmm.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;

public final class MiningHudRenderer {
    private MiningHudRenderer() {}

    static Screen screen(Minecraft client) { return client.gui.screen(); }
    static boolean hidden(Minecraft client) { return client.gui.hud.isHidden(); }

    public static void registerHud() { HudLayout.registerHud(); }
    public static int[] getBounds(Minecraft client) { return HudLayout.getBounds(client); }
    public static void render(GuiGraphicsExtractor context, Minecraft client) {
        HudLayout.render(context, client);
    }
}
