package com.mmm.event;

import com.mmm.config.FeatureToggle;
import com.mmm.hud.MiningHudRenderer;
import com.mmm.hud.SpeedGraphRenderer;
import com.mmm.timer.TimerHudRenderer;
import com.mmm.tracker.MiningSpeedTracker;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

public final class RenderHandler
{
    private RenderHandler()
    {
    }

    public static void renderHud(DrawContext drawContext)
    {
        MinecraftClient client = MinecraftClient.getInstance();
        TimerHudRenderer.renderCollectionOverlay(drawContext, client, false);
        TimerHudRenderer.renderActiveDiggers(drawContext, client);

        MiningHudRenderer.render(drawContext, client);
        TimerHudRenderer.render(drawContext, client);
        if (FeatureToggle.MMM_HUD_SPEED_GRAPH.getBooleanValue() && MiningSpeedTracker.hasSessionData()
                && client.player != null && !client.options.hudHidden)
        {
            SpeedGraphRenderer.render(drawContext, client);
        }
    }
}
