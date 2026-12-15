package com.mmm.event;

import com.mmm.hud.MiningHudRenderer;
import com.mmm.timer.TimerHudRenderer;
import net.minecraft.client.MinecraftClient;
import com.mmm.compat.DrawContext;

public final class RenderHandler
{
    private RenderHandler()
    {
    }

    public static void renderHud(DrawContext drawContext)
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.currentScreen instanceof com.mmm.hud.HudMoveScreen) return;
        TimerHudRenderer.renderActiveDiggers(drawContext, client);
        TimerHudRenderer.renderCollectionOverlay(drawContext, client, false);

        MiningHudRenderer.render(drawContext, client);
        TimerHudRenderer.render(drawContext, client);
    }
}
