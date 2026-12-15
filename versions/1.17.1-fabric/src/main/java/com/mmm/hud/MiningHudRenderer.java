package com.mmm.hud;

import static com.mmm.hud.HudLayout.*;
import java.util.List;

import com.mmm.config.Configs;
import com.mmm.config.FeatureToggle;
import com.mmm.sync.CloudSyncManager;
import com.mmm.sync.DigsSyncManager;
import com.mmm.timer.MmmTimerState;
import com.mmm.tracker.MiningStats;

import com.mmm.ui.MmmUi;
import com.mmm.util.UiFormat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import com.mmm.compat.DrawContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;

public final class MiningHudRenderer
{
    private static final int SYNC_OK_COLOR = MmmUi.SUCCESS;
    private static final int SYNC_FAIL_COLOR = MmmUi.ERROR;
    private static final int HUD_NEUTRAL_BORDER_COLOR = 0x66090909;
    private static final int GOAL_BAR_BG = MmmUi.INSET;
    private static final int GOAL_BAR_BORDER = HUD_NEUTRAL_BORDER_COLOR;

    static final boolean HAS_PLAYTIME_ROWS = false;
    static final boolean HAS_PIN_ICON = false;

    public static int[] getBounds(MinecraftClient client) { return HudLayout.getBounds(client); }

    static HudLine hourLine() {
        return HudLine.dualBlocksMined("Hour / Best Hour: ",
                MiningStats.getCurrentSession().getCurrentHourBlocks(), MiningStats.getCurrentSession().getBestHourBlocks());
    }

    static void addPlaytimeRows(List<HudLine> lines) {
        // This target only exposes native playtime above the hotbar.
    }

    public static void registerHud() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> HudPart.load(client));
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (interactive(screen))
                ScreenEvents.afterRender(screen).register((current, context, mx, my, delta) ->
                        drawFrames(new DrawContext(client, context), client, true));
        });
    }

    private MiningHudRenderer()
    {
    }

    public static void render(DrawContext context, MinecraftClient client)
    {
        if (client.player == null || client.options.hudHidden) return;
        if (Configs.Generic.WORLD_PLAYTIME_ABOVE_HOTBAR.getBooleanValue())
            drawExternal(context, client, HudPart.HOTBAR);
        if (FeatureToggle.MMM_HUD_SPEED_GRAPH.getBooleanValue() && com.mmm.tracker.MiningSpeedTracker.hasSessionData())
            drawExternal(context, client, HudPart.GRAPH);
        drawFrames(context, client, false);
    }

    private static void drawFrames(DrawContext context, MinecraftClient client, boolean foreground)
    {
        if (client.player == null || client.options.hudHidden || !FeatureToggle.MMM_HUD.getBooleanValue()) return;
        for (var entry : frames(client).entrySet()) {
            HudPart part = entry.getKey();
            HudFrame frame = entry.getValue();
            if (frame.lines().isEmpty() && frame.extraHeight() == 0) continue;
            int[] bounds = bounds(client, part);
            // Keep HUD coordinates unchanged. Only draw over the GUI when clear of inventory slots.
            if (foreground != aboveScreen(client.currentScreen, bounds)) continue;
            float scale = part == HudPart.MAIN ? (float)Configs.Generic.HUD_SCALE.getDoubleValue() : part.scale();
            context.getMatrices().push();
            context.getMatrices().translate(bounds[0], bounds[1], 0.0F);
            context.getMatrices().scale(scale, scale, 1.0F);
            drawFrame(context, client, frame);
            context.getMatrices().pop();
        }
    }

    private static void drawExternal(DrawContext context, MinecraftClient client, HudPart part)
    {
        context.getMatrices().push();
        if (part.free()) {
            int[] target = bounds(client, part);
            int[] main = getBounds(client);
            int x = part == HudPart.GRAPH ? main[0] : (client.getWindow().getScaledWidth() - hotbarWidth(client)) / 2;
            int y = part == HudPart.HOTBAR ? com.mmm.timer.TimerHudRenderer.playtimeY(client)
                    : main[3] + 82 <= client.getWindow().getScaledHeight() ? main[3] + 2 : main[1] - 82;
            context.getMatrices().translate(target[0], target[1], 0.0F);
            context.getMatrices().scale(part.scale(), part.scale(), 1.0F);
            context.getMatrices().translate(-x, -y, 0.0F);
        }
        if (part == HudPart.HOTBAR) drawClock(context, client);
        else SpeedGraphRenderer.render(context, client);
        context.getMatrices().pop();
    }

    private static String clock(MinecraftClient client) {
        var format = (com.mmm.config.PlaytimeFormat) Configs.Generic.PLAYTIME_FORMAT.getOptionListValue();
        return com.mmm.tracker.NativeWorldPlaytime.label(client.getNetworkHandler(), format);
    }

    static int hotbarWidth(MinecraftClient client) {
        return client.textRenderer.getWidth(clock(client));
    }

    private static void drawClock(DrawContext context, MinecraftClient client) {
        String label = clock(client);
        int x = (client.getWindow().getScaledWidth() - client.textRenderer.getWidth(label)) / 2;
        context.drawText(client.textRenderer, label, x, com.mmm.timer.TimerHudRenderer.playtimeY(client),
                0xFFFFFFFF, Configs.useHudTextShadow());
    }

    private static int drawRows(DrawContext c, TextRenderer font, List<HudLine> lines, int x, int y, int width) {
        boolean shadow = Configs.useHudTextShadow();
        for (HudLine line : lines) {
            int h = font.fontHeight + 2;
            if (Configs.Generic.HUD_TEXT_BACKGROUND.getBooleanValue())
                c.fill(x - 2, y - 1, x + width + 2, y + h - 1, Configs.getHudBackgroundColor());
            if (line.part() == HudPart.HEADER) {
                long now = System.currentTimeMillis();
                boolean healthy = CloudSyncManager.isHudHealthy(now) && DigsSyncManager.isHudHealthy(now);
                drawSyncIndicator(c, x, y, font.fontHeight, healthy ? SYNC_OK_COLOR : SYNC_FAIL_COLOR);
            }
            int drawX = line.part() == HudPart.HEADER ? x + font.fontHeight + 4 : x;
            for (var segment : line.segments()) {
                c.drawText(font, segment.text(), drawX, y, segment.color(), shadow);
                drawX += font.getWidth(segment.text());
            }
            y += h;
        }
        return y;
    }

    private static void drawFrame(DrawContext context, MinecraftClient client, HudFrame frame)
    {
        if (FeatureToggle.MMM_HUD_BOUNDING_BOX.getBooleanValue())
            context.fill(0, 0, frame.width() + 8, frame.height(), Configs.getHudBackgroundColor());
        int y = drawRows(context, client.textRenderer, frame.lines(), 4, 4, frame.width());
        if (frame.goal() != null) drawGoalProgress(context, client, 4, y + 2, frame.width(), frame.goal());
    }

    private static void drawSyncIndicator(DrawContext context, int x, int y, int size, int color)
    {
        context.fill(x, y, x + size, y + size, color);
        context.drawBorder(x, y, size, size, 0xAA000000);
    }

    private static void drawGoalProgress(DrawContext context, MinecraftClient client, int x, int y, int width, MiningStats.GoalProgress progress)
    {
        int fillColor = UiFormat.getGoalProgressColor(progress);
        int fillWidth = progress.target() <= 0L
                ? 0
                : (int) Math.min(width, width * Math.max(0.0D, progress.current() / (double) progress.target()));
        String percentText = UiFormat.formatGoalPercent(progress);
        String progressText = UiFormat.formatProgress(progress.current(), progress.target());

        context.drawText(client.textRenderer, new net.minecraft.text.LiteralText("Daily Goal"), x, y, hudTitleColor(), Configs.useHudTextShadow());
        int progressX = x + Math.max(0, (width - client.textRenderer.getWidth(progressText)) / 2);
        context.drawText(client.textRenderer, new net.minecraft.text.LiteralText(progressText), progressX, y, hudTextColor(), Configs.useHudTextShadow());
        int percentX = x + width - client.textRenderer.getWidth(percentText);
        context.drawText(client.textRenderer, new net.minecraft.text.LiteralText(percentText), percentX, y, fillColor, Configs.useHudTextShadow());

        int barY = y + 11;
        context.fill(x, barY, x + width, barY + 6, GOAL_BAR_BG);
        if (fillWidth > 0)
        {
            context.fill(x, barY, x + fillWidth, barY + 6, fillColor);
        }
        context.drawBorder(x, barY, width, 6, GOAL_BAR_BORDER);
    }
}
