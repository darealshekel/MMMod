package com.mmm.event;

import com.mmm.hud.MiningHudRenderer;
import com.mmm.timer.TimerHudRenderer;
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
        if (client.currentScreen instanceof com.mmm.hud.HudMoveScreen) return;
        com.mmm.leaderboard.LeaderboardSidebar.render(drawContext, client);
        com.mmm.hud.MinedBlockOverlayRenderer.render(drawContext, client);
        com.mmm.hud.ActiveDiggersHudRenderer.render(drawContext, client);
        MiningHudRenderer.render(drawContext, client);
        TimerHudRenderer.render(drawContext, client);
        com.mmm.advancement.AchievementCardRenderer.render(drawContext, client);
    }
}
