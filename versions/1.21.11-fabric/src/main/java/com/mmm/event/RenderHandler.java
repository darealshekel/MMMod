package com.mmm.event;

import com.mmm.hud.ActiveDiggersHudRenderer;
import com.mmm.hud.HudMoveScreen;
import com.mmm.hud.MinedBlockOverlayRenderer;
import com.mmm.hud.MiningHudRenderer;
import com.mmm.timer.TimerHudRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;

public final class RenderHandler {
    private RenderHandler() {}

    public static void renderHud(DrawContext context) {
        MinecraftClient client = MinecraftClient.getInstance();
        // The editor draws one interactive preview instead of drawing over the live HUD.
        if (client.currentScreen instanceof HudMoveScreen) return;
        com.mmm.leaderboard.LeaderboardSidebar.render(context, client);
        MinedBlockOverlayRenderer.render(context, client);
        ActiveDiggersHudRenderer.render(context, client);
        MiningHudRenderer.render(context, client);
        TimerHudRenderer.render(context, client);
        com.mmm.advancement.AchievementCardRenderer.render(context, client);
    }
}
