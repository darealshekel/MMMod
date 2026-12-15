package com.mmm.event;

import com.mmm.hud.MiningHudRenderer;
import com.mmm.timer.TimerHudRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class RenderHandler
{
    private RenderHandler()
    {
    }

    public static void renderHud(GuiGraphicsExtractor drawContext)
    {
        Minecraft client = Minecraft.getInstance();
        if (client.screen instanceof com.mmm.hud.HudMoveScreen) return;
        TimerHudRenderer.renderActiveDiggers(drawContext, client);
        TimerHudRenderer.renderCollectionOverlay(drawContext, client, false);

        MiningHudRenderer.render(drawContext, client);
        TimerHudRenderer.render(drawContext, client);
    }
}
