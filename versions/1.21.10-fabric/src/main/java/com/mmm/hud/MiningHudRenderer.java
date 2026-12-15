package com.mmm.hud;

import static com.mmm.hud.HudLayout.*;
import java.util.List;

import com.mmm.config.Configs;
import com.mmm.config.FeatureToggle;
import com.mmm.sync.CloudSyncManager;
import com.mmm.sync.DigsSyncManager;
import com.mmm.timer.MmmTimerState;
import com.mmm.tracker.MiningStats;
import com.mmm.tracker.PinnedCollection;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import com.mmm.ui.MmmUi;
import com.mmm.util.UiFormat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;

public final class MiningHudRenderer
{
    private static final int SYNC_OK_COLOR = MmmUi.SUCCESS;
    private static final int SYNC_FAIL_COLOR = MmmUi.ERROR;
    private static final int HUD_NEUTRAL_BORDER_COLOR = 0x66090909;
    private static final int GOAL_BAR_BG = MmmUi.INSET;
    private static final int GOAL_BAR_BORDER = HUD_NEUTRAL_BORDER_COLOR;
    private static String pinnedIconId = "";
    private static ItemStack pinnedIcon = ItemStack.EMPTY;
    private static final java.text.NumberFormat PINNED_NUMBERS = java.text.NumberFormat.getIntegerInstance(java.util.Locale.US);

    static final boolean HAS_PLAYTIME_ROWS = true;
    static final boolean HAS_PIN_ICON = true;

    public static int[] getBounds(MinecraftClient client) { return HudLayout.getBounds(client); }

    static HudLine hourLine() {
        return HudLine.dualBlocksMined("Hour / Best Hour: ",
                MmmTimerState.getCurrentHourBlocks(), MmmTimerState.getBestHourBlocks());
    }

    static void addPlaytimeRows(List<HudLine> lines) {
        if (Configs.Generic.HUD_WORLD_PLAYTIME_VISIBLE.getBooleanValue())
        {
            lines.add(HudLine.text("World Playtime: " + com.mmm.tracker.PlaytimeTracker.worldClock(), hudTextColor()).in(HudPart.WORLD_TIME));
        }
        if (Configs.Generic.HUD_MOD_PLAYTIME_VISIBLE.getBooleanValue())
        {
            lines.add(HudLine.text("MMMod Playtime: " + com.mmm.tracker.PlaytimeTracker.modClock(), hudTextColor()).in(HudPart.MOD_TIME));
        }
        if (Configs.Generic.HUD_ALL_WORLDS_PLAYTIME_VISIBLE.getBooleanValue())
        {
            lines.add(HudLine.text("All Worlds Playtime: " + com.mmm.tracker.PlaytimeTracker.allWorldsClock(), hudTextColor()).in(HudPart.ALL_TIME));
        }
    }

    private static List<HudLine> buildHudLines(boolean title, boolean paused) {
        return HudLayout.buildHudLines(title, paused);
    }

    public static void registerHud() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> HudPart.load(client));
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (interactive(screen))
                ScreenEvents.afterRender(screen).register((current, context, mx, my, delta) ->
                        drawFrames(context, client, true));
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
            context.getMatrices().pushMatrix();
            context.getMatrices().translate(bounds[0], bounds[1]);
            context.getMatrices().scale(scale, scale);
            drawFrame(context, client, frame);
            context.getMatrices().popMatrix();
        }
    }

    private static void drawExternal(DrawContext context, MinecraftClient client, HudPart part)
    {
        context.getMatrices().pushMatrix();
        if (part.free()) {
            int[] target = bounds(client, part);
            int[] main = getBounds(client);
            int x = part == HudPart.GRAPH ? main[0] : (client.getWindow().getScaledWidth() - hotbarWidth(client)) / 2;
            int y = part == HudPart.HOTBAR ? MinedBlockOverlayRenderer.playtimeY(context, client)
                    : main[3] + 82 <= client.getWindow().getScaledHeight() ? main[3] + 2 : main[1] - 82;
            context.getMatrices().translate(target[0], target[1]);
            context.getMatrices().scale(part.scale(), part.scale());
            context.getMatrices().translate(-x, -y);
        }
        if (part == HudPart.HOTBAR) PlaytimeHudRenderer.render(context, client);
        else SpeedGraphRenderer.render(context, client);
        context.getMatrices().popMatrix();
    }

    static int hotbarWidth(MinecraftClient client) {
        return Math.min(client.getWindow().getScaledWidth() - 8,
                client.textRenderer.getWidth("World Playtime: " + com.mmm.tracker.PlaytimeTracker.worldClock()));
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
        if (frame.pin() != null) {
            context.getMatrices().pushMatrix();
            context.getMatrices().translate(4, 0);
            drawPinnedCollection(context, client, y + (frame.goal() == null ? 0 : GOAL_BAR_EXTRA_HEIGHT) + 3, frame.width(), frame.pin());
            context.getMatrices().popMatrix();
        }
    }

    private static void drawPinnedCollection(DrawContext context, MinecraftClient client, int y, int width, PinnedCollection.View pin)
    {
        if (!pinnedIconId.equals(pin.blockId())) {
            pinnedIconId = pin.blockId();
            pinnedIcon = new ItemStack(Registries.BLOCK.get(Identifier.of(com.mmm.tracker.CollectionProgress.iconId(pin.blockId()))).asItem());
        }
        if (Configs.Generic.HUD_TEXT_BACKGROUND.getBooleanValue())
            context.fill(-2, y - 2, width + 2, y + PINNED_HEIGHT - 3, Configs.getHudBackgroundColor());
        context.drawItem(pinnedIcon, 0, y + 2);
        boolean shadow = Configs.useHudTextShadow();
        MmmUi.drawTextWithin(context, client.textRenderer, pin.name(), 22, y, width - 22, hudTextColor(), shadow);
        MmmUi.drawTextWithin(context, client.textRenderer, pin.scope(), 22, y + 11, width - 22, MmmUi.LABEL, shadow);
        String progress = PINNED_NUMBERS.format(pin.count()) + " / " + PINNED_NUMBERS.format(pin.target())
                + (pin.completed() ? " | Complete" : String.format(java.util.Locale.ROOT, " | %.1f%%", pin.fraction() * 100));
        MmmUi.drawTextWithin(context, client.textRenderer, progress, 0, y + 24, width, hudTextColor(), shadow);
        var ranking = com.mmm.ui.CollectionRankText.format(pin.rank());
        context.drawText(client.textRenderer, net.minecraft.util.Language.getInstance().reorder(
                client.textRenderer.trimToWidth(ranking, width)), 0, y + 36, hudTextColor(), shadow);
        context.fill(0, y + 49, width, y + 53, GOAL_BAR_BG);
        context.fill(0, y + 49, (int)(width * pin.fraction()), y + 53, pin.completed() ? MmmUi.SUCCESS : MmmUi.accent());
    }

    private static void drawSyncIndicator(DrawContext context, int x, int y, int size, int color)
    {
        context.fill(x, y, x + size, y + size, color);
        com.mmm.ui.MmmUi.drawBorder(context, x, y, size, size, 0xAA000000);
    }

    private static void drawGoalProgress(DrawContext context, MinecraftClient client, int x, int y, int width, MiningStats.GoalProgress progress)
    {
        int fillColor = UiFormat.getGoalProgressColor(progress);
        int fillWidth = progress.target() <= 0L
                ? 0
                : (int) Math.min(width, width * Math.max(0.0D, progress.current() / (double) progress.target()));
        String percentText = UiFormat.formatGoalPercent(progress);
        String progressText = UiFormat.formatProgress(progress.current(), progress.target());

        context.drawText(client.textRenderer, Text.literal("Daily Goal"), x, y, hudTitleColor(), Configs.useHudTextShadow());
        int progressX = x + Math.max(0, (width - client.textRenderer.getWidth(progressText)) / 2);
        context.drawText(client.textRenderer, Text.literal(progressText), progressX, y, hudTextColor(), Configs.useHudTextShadow());
        int percentX = x + width - client.textRenderer.getWidth(percentText);
        context.drawText(client.textRenderer, Text.literal(percentText), percentX, y, fillColor, Configs.useHudTextShadow());

        int barY = y + 11;
        context.fill(x, barY, x + width, barY + 6, GOAL_BAR_BG);
        if (fillWidth > 0)
        {
            context.fill(x, barY, x + fillWidth, barY + 6, fillColor);
        }
        com.mmm.ui.MmmUi.drawBorder(context, x, barY, width, 6, GOAL_BAR_BORDER);
    }
}
