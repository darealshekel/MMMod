package com.mmm.hud;

import java.util.ArrayList;
import java.util.List;

import com.mmm.config.Configs;
import com.mmm.config.Configs.HudAlignment;
import com.mmm.config.FeatureToggle;
import com.mmm.sync.CloudSyncManager;
import com.mmm.sync.DigsSyncManager;
import com.mmm.timer.MmmTimerState;
import com.mmm.tracker.MiningStats;
import com.mmm.tracker.PinnedCollection;
import com.mmm.legacy.collection.PinnedCollectionHud;
import com.mmm.legacy.LegacyDrawContext;
import com.mmm.util.UiFormat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.gui.screen.game.ChatScreen;
import java.util.Map;

public final class MiningHudRenderer
{
    private static final int SYNC_OK_COLOR = 0xFF55FF55;
    private static final int SYNC_FAIL_COLOR = 0xFFFF5555;
    private static final int HUD_NEUTRAL_BORDER_COLOR = 0x66090909;
    private static final int GOAL_BAR_BG = 0xFF111111;
    private static final int GOAL_BAR_BORDER = HUD_NEUTRAL_BORDER_COLOR;
    private static final int GOAL_BAR_EXTRA_HEIGHT = 24;
    private static final String ZERO_CLOCK = "00:00:00";
    private static final long HUD_MODEL_CACHE_NANOS = 50_000_000L;

    private static Map<HudPart, HudFrame> cachedFrames;
    private static boolean cachedShowTitle;
    private static boolean cachedSessionPaused;
    private static long hudModelCacheExpiresAtNanos;

    private MiningHudRenderer()
    {
    }

    public interface InventoryBounds {
        boolean mmm$clearOfInventory(int left, int right);
    }

    public static void render(LegacyDrawContext context, Minecraft client) {
        if (client.screen instanceof com.mmm.legacy.settings.HudEditorScreen) return;
        drawFrames(context, client, false);
    }

    public static void renderForeground(Minecraft client) {
        drawFrames(new LegacyDrawContext(), client, true);
    }

    private static void drawFrames(LegacyDrawContext context, Minecraft client, boolean foreground) {
        if (client.player == null || client.options.hideGui || !FeatureToggle.MMM_HUD.getBooleanValue()) return;
        for (var entry : frames(client).entrySet()) {
            HudPart part = entry.getKey();
            HudFrame frame = entry.getValue();
            if (frame.height == 8) continue;
            int[] box = bounds(client, part);
            boolean above = client.screen instanceof ChatScreen || client.screen instanceof InventoryBounds inventory
                    && inventory.mmm$clearOfInventory(box[0], box[2]);
            if (above == foreground) drawFrame(context, client, frame, part, box);
        }
    }

    public static void renderPreview(LegacyDrawContext context, Minecraft client, HudPart part) {
        int[] box = bounds(client, part);
        HudFrame frame = frames(client).get(part);
        if (frame == null || frame.height == 8) {
            context.drawText(client.textRenderer, part.label, box[0] + 2, box[1] + 2, 0xFFFFFFFF, true);
        } else {
            drawFrame(context, client, frame, part, box);
        }
    }

    private static void drawFrame(LegacyDrawContext context, Minecraft client, HudFrame frame, HudPart part, int[] box) {
        float scale = part == HudPart.MAIN ? (float)Configs.Generic.HUD_SCALE.getDoubleValue() : part.scale();
        context.push();
        context.translate(box[0], box[1], 0);
        context.scale(scale, scale, 1);
        if (FeatureToggle.MMM_HUD_BOUNDING_BOX.getBooleanValue())
            context.fill(0, 0, frame.width + 8, frame.height, Configs.getHudBackgroundColor());
        int y = drawRows(context, client.textRenderer, frame.lines, 4, 4, frame.width);
        if (frame.goal != null) {
            drawGoalProgress(context, client, 4, y + 2, frame.width, frame.goal);
            y += GOAL_BAR_EXTRA_HEIGHT;
        }
        if (frame.pin != null) PinnedCollectionHud.render(context, client, 4, y + 3, frame.width);
        context.pop();
    }

    private static int drawRows(LegacyDrawContext c, TextRenderer font, List<HudLine> lines, int x, int y, int width) {
        boolean shadow = Configs.useHudTextShadow();
        for (HudLine line : lines) {
            int h = font.fontHeight + 2;
            if (Configs.Generic.HUD_TEXT_BACKGROUND.getBooleanValue())
                c.fill(x - 2, y - 1, x + width + 2, y + h - 1, Configs.getHudBackgroundColor());
            if (line.part == HudPart.HEADER) {
                long now = System.currentTimeMillis();
                boolean healthy = CloudSyncManager.isHudHealthy(now) && DigsSyncManager.isHudHealthy(now);
                drawSyncIndicator(c, x, y, font.fontHeight, healthy ? SYNC_OK_COLOR : SYNC_FAIL_COLOR);
                line.draw(c, font, x + font.fontHeight + 4, y, shadow);
            } else {
                line.draw(c, font, x, y, shadow);
            }
            y += h;
        }
        return y;
    }

    private static List<HudLine> buildHudLines(boolean showTitle, boolean sessionPaused)
    {
        List<HudLine> lines = new ArrayList<>();
        if (showTitle)
        {
            lines.add(HudLine.text("MMM", hudTitleColor()).in(HudPart.HEADER));
        }

        if (Configs.Generic.HUD_RANK_OVERTAKE_VISIBLE.getBooleanValue())
        {
            for (String line : com.mmm.sync.RankOvertakeClient.hudLines())
            {
                lines.add(HudLine.text(line, hudTextColor()).in(HudPart.RANK));
            }
        }
        if (FeatureToggle.MMM_HUD_PROJECT.getBooleanValue())
        {
            MiningStats.ProjectProgress project = MiningStats.getActiveProjectProgress();
            lines.add(HudLine.blocksMined("Project: " + UiFormat.truncate(project.name(), 18) + " | ", project.blocksMined()).in(HudPart.PROJECT));
        }
        if (Configs.Generic.HUD_GLOBAL_TOTAL_VISIBLE.getBooleanValue())
        {
            lines.add(HudLine.blocksMined("Global Total: ", MiningStats.getGlobalTotalMinedForDisplay()).in(HudPart.GLOBAL));
        }
        if (Configs.Generic.HUD_WORLD_TOTAL_VISIBLE.getBooleanValue())
        {
            lines.add(HudLine.blocksMined("World Total: ", MiningStats.getCurrentSourceTotalMined()).in(HudPart.WORLD));
        }
        if (Configs.Generic.HUD_SESSION_TOTAL_VISIBLE.getBooleanValue())
            lines.add(HudLine.blocksMined("Session Total: ", MiningStats.getSessionBlocksMined(),
                    !MiningStats.isSessionActive() || sessionPaused).in(HudPart.TOTAL));
        if (Configs.Generic.HUD_DAILY_WEEK_VISIBLE.getBooleanValue())
        {
            lines.add(HudLine.dualBlocksMined("Today / Week: ", MiningStats.getDailyBlocksMined(), MiningStats.getWeeklyBlocksMined()).in(HudPart.DAILY));
        }
        if (Configs.Generic.HUD_RECORDS_VISIBLE.getBooleanValue())
        {
            lines.add(HudLine.dualBlocksMined("PR Day / Week: ", MiningStats.getPersonalRecordDailyBlocks(), MiningStats.getPersonalRecordWeeklyBlocks()).in(HudPart.RECORDS));
        }
        if (Configs.Generic.HUD_FASTEST_100K_VISIBLE.getBooleanValue())
        {
            String fastest100k = MiningStats.getFastest100kClock();
            lines.add(HudLine.text("Fastest 100k: " + fastest100k, inactiveTextColor(fastest100k, false)).in(HudPart.FASTEST));
        }
        if (FeatureToggle.MMM_HUD_BLOCKS_PER_HOUR.getBooleanValue())
            lines.add(HudLine.speedStats(MiningStats.getDisplayedBlocksPerHour(), MiningStats.getDisplayedBlocksPerSecond(),
                    MmmTimerState.getBlocksPerMinute(), false).in(HudPart.SPEED));
        if (Configs.Generic.HOURLY_STATS_VISIBLE.getBooleanValue())
        {
            lines.add(HudLine.dualBlocksMined(
                    "Hour / Best Hour: ",
                    MmmTimerState.getCurrentHourBlocks(),
                    MmmTimerState.getBestHourBlocks()).in(HudPart.HOUR));
        }
        if (Configs.Generic.HUD_TIMER_STATUS_VISIBLE.getBooleanValue())
        {
            lines.add(HudLine.timerStats(MmmTimerState.getRemainingMs(), MmmTimerState.isRunning()).in(HudPart.TIMER));
        }
        if (Configs.Generic.HUD_SESSION_TIME_VISIBLE.getBooleanValue()) {
            String igt = MiningStats.getSessionDurationClock();
            String elapsed = MiningStats.getSessionWallDurationClock();
            lines.add(HudLine.text("Session IGT: " + igt, inactiveTextColor(igt, sessionPaused)).in(HudPart.IGT));
            lines.add(HudLine.text("Session Time: " + elapsed, inactiveTextColor(elapsed, false)).in(HudPart.TIME));
        }
        if (Configs.Generic.HUD_DAILY_RESET_VISIBLE.getBooleanValue() && Configs.hasDailyGoal())
        {
            lines.add(HudLine.text("Daily Reset In: " + MiningStats.getDailyResetCountdownClock(), hudTextColor()).in(HudPart.RESET));
        }
        if (FeatureToggle.MMM_HUD_ETA.getBooleanValue() && Configs.hasDailyGoal())
        {
            String eta = MiningStats.getEstimatedTimeToDailyGoal();
            lines.add(HudLine.text("ETA To Goal: " + eta, inactiveTextColor(eta, sessionPaused)).in(HudPart.ETA));
        }

        return lines;
    }

    public static int[] getBounds(Minecraft client) { return bounds(client, HudPart.MAIN); }

    static void invalidate() { cachedFrames = null; }

    public static int[] bounds(Minecraft client, HudPart part)
    {
        if (part == HudPart.HOTBAR) return part.bounds(client, client.textRenderer.getWidth(com.mmm.timer.TimerHudRenderer.hotbarLabel(client)), client.textRenderer.fontHeight + 1);
        if (part == HudPart.GRAPH) {
            int[] main = getBounds(client);
            return part.bounds(client, Math.max(100, main[2] - main[0]), 80);
        }
        HudFrame frame = frames(client).get(part);
        if (frame == null || frame.height == 8)
            return part.bounds(client, client.textRenderer.getWidth(part.label) + 12, 18);
        if (part != HudPart.MAIN) return part.bounds(client, frame.width + 8, frame.height);
        double scale = Configs.Generic.HUD_SCALE.getDoubleValue();
        int w = (int)Math.ceil((frame.width + 8) * scale);
        int h = (int)Math.ceil(frame.height * scale);
        int x = resolveHudX(client, w), y = resolveHudY(client, h);
        return new int[]{x, y, x + w, y + h};
    }

    private static Map<HudPart, HudFrame> frames(Minecraft client)
    {
        long now = System.nanoTime();
        boolean showTitle = Configs.Generic.HUD_TITLE_VISIBLE.getBooleanValue();
        boolean paused = MiningStats.isSessionPaused();
        if (cachedFrames != null && cachedShowTitle == showTitle && cachedSessionPaused == paused
                && now < hudModelCacheExpiresAtNanos) return cachedFrames;

        Map<HudPart, List<HudLine>> grouped = new java.util.EnumMap<>(HudPart.class);
        grouped.put(HudPart.MAIN, new ArrayList<>());
        for (var line : buildHudLines(showTitle, paused))
            grouped.computeIfAbsent(line.part.group(), key -> new ArrayList<>()).add(line);
        var daily = MiningStats.getDailyGoalProgress();
        boolean bar = shouldShowDailyGoalBar(daily);
        var pinned = PinnedCollection.view();
        if (bar) grouped.computeIfAbsent(HudPart.GOAL.group(), key -> new ArrayList<>());
        if (pinned != null) grouped.computeIfAbsent(HudPart.PIN.group(), key -> new ArrayList<>());
        cachedFrames = new java.util.EnumMap<>(HudPart.class);
        grouped.forEach((part, lines) -> {
            boolean goal = bar && HudPart.GOAL.group() == part;
            var pin = HudPart.PIN.group() == part ? pinned : null;
            int width = getTextWidth(client, lines);
            if (goal || pin != null)
                width = Math.max(Math.max(width, getGoalHeaderWidth(client, daily, goal)), 190);
            if (pin != null) width = Math.max(width, PinnedCollectionHud.MIN_WIDTH);
            int extra = (goal ? GOAL_BAR_EXTRA_HEIGHT : 0) + (pin == null ? 0 : PinnedCollectionHud.HEIGHT + 3);
            int height = 8 + extra + lines.size() * (client.textRenderer.fontHeight + 2);
            cachedFrames.put(part, new HudFrame(lines, goal ? daily : null, pin, width, height, extra));
        });
        cachedShowTitle = showTitle;
        cachedSessionPaused = paused;
        hudModelCacheExpiresAtNanos = now + HUD_MODEL_CACHE_NANOS;
        return cachedFrames;
    }

    private record HudFrame(List<HudLine> lines, MiningStats.GoalProgress goal, PinnedCollection.View pin,
                            int width, int height, int extraHeight) {}

    private record HudSegment(String text, int color)
    {
    }

    private record HudLine(List<HudSegment> segments, HudPart part)
    {
        HudLine(List<HudSegment> segments) { this(segments, HudPart.MAIN); }
        HudLine in(HudPart group) { return new HudLine(segments, group); }

        static HudLine text(String text, int color)
        {
            return new HudLine(List.of(new HudSegment(text, color)));
        }

        static HudLine blocksMined(String label, long value)
        {
            return blocksMined(label, value, false);
        }

        static HudLine blocksMined(String label, long value, boolean inactive)
        {
            return new HudLine(List.of(
                    new HudSegment(label, inactive ? hudInactiveColor() : hudTextColor()),
                    new HudSegment(UiFormat.formatCompact(value), inactive ? hudInactiveColor() : Configs.getHudNumberColor()),
                    new HudSegment(" Blocks Mined", inactive ? hudInactiveColor() : hudTextColor())));
        }

        static HudLine dualBlocksMined(String label, long left, long right)
        {
            return new HudLine(List.of(
                    new HudSegment(label, hudTextColor()),
                    new HudSegment(UiFormat.formatCompact(left), Configs.getHudNumberColor()),
                    new HudSegment(" / ", hudTextColor()),
                    new HudSegment(UiFormat.formatCompact(right), Configs.getHudNumberColor()),
                    new HudSegment(" Blocks Mined", hudTextColor())));
        }

        static HudLine speedStats(long blocksPerHour, double blocksPerSecond, double blocksPerMinute, boolean inactive)
        {
            int numberColor = inactive ? hudInactiveColor() : Configs.getHudNumberColor();
            int labelColor = inactive ? hudInactiveColor() : hudTextColor();
            List<HudSegment> segments = new ArrayList<>();
            segments.add(new HudSegment("Blocks/hr: ", labelColor));
            segments.add(new HudSegment(UiFormat.formatCompact(Math.max(0L, blocksPerHour)), numberColor));
            segments.add(new HudSegment(" / Blocks/sec: ", labelColor));
            segments.add(new HudSegment(UiFormat.formatBlocksPerSecond(blocksPerSecond), numberColor));
            if (Configs.Generic.BLOCKS_PER_MINUTE_VISIBLE.getBooleanValue())
            {
                segments.add(new HudSegment(" / Blocks/min: ", labelColor));
                segments.add(new HudSegment(UiFormat.formatBlocksPerMinute(blocksPerMinute), numberColor));
            }
            return new HudLine(segments);
        }

        static HudLine timerStats(long remainingMs, boolean running)
        {
            int labelColor = running ? hudTextColor() : hudInactiveColor();
            int numberColor = running ? Configs.getHudNumberColor() : hudInactiveColor();
            return new HudLine(List.of(
                    new HudSegment("Timer: ", labelColor),
                    new HudSegment(MmmTimerState.formatTime(remainingMs), numberColor)));
        }

        int width(TextRenderer renderer)
        {
            int width = 0;
            for (HudSegment segment : this.segments)
            {
                width += renderer.getWidth(segment.text());
            }
            return part == HudPart.HEADER ? width + renderer.fontHeight + 4 : width;
        }

        void draw(LegacyDrawContext context, TextRenderer renderer, int x, int y, boolean shadow)
        {
            int drawX = x;
            for (HudSegment segment : this.segments)
            {
                context.drawText(renderer, segment.text(), drawX, y, segment.color(), shadow);
                drawX += renderer.getWidth(segment.text());
            }
        }
    }

    private static int resolveHudX(Minecraft client, int scaledWidth)
    {
        int maxX = Math.max(0, new net.minecraft.client.render.Window(client).getWidth() - scaledWidth);
        int rawX = Math.max(0, Math.min(Configs.Generic.HUD_X.getIntegerValue(), 820));
        double normalized = rawX / 820.0D;
        HudAlignment alignment = (HudAlignment) Configs.Generic.HUD_ALIGNMENT.getOptionListValue();
        return switch (alignment)
        {
            case TOP_RIGHT, BOTTOM_RIGHT -> Math.max(0, Math.min(maxX, (int) Math.round(maxX * (1.0D - normalized))));
            default -> Math.max(0, Math.min(maxX, (int) Math.round(maxX * normalized)));
        };
    }

    private static int resolveHudY(Minecraft client, int scaledHeight)
    {
        int maxY = Math.max(0, new net.minecraft.client.render.Window(client).getHeight() - scaledHeight);
        int rawY = Math.max(0, Math.min(Configs.Generic.HUD_Y.getIntegerValue(), 460));
        double normalized = rawY / 460.0D;
        HudAlignment alignment = (HudAlignment) Configs.Generic.HUD_ALIGNMENT.getOptionListValue();
        return switch (alignment)
        {
            case BOTTOM_LEFT, BOTTOM_RIGHT -> Math.max(0, Math.min(maxY, (int) Math.round(maxY * (1.0D - normalized))));
            default -> Math.max(0, Math.min(maxY, (int) Math.round(maxY * normalized)));
        };
    }

    private static void drawSyncIndicator(LegacyDrawContext context, int x, int y, int size, int color)
    {
        context.fill(x, y, x + size, y + size, color);
        context.drawBorder(x, y, size, size, 0xAA000000);
    }

    private static boolean shouldShowDailyGoalBar(MiningStats.GoalProgress progress)
    {
        return Configs.Generic.HUD_DAILY_GOAL_BAR_VISIBLE.getBooleanValue()
                && Configs.hasDailyGoal()
                && progress != null
                && progress.enabled();
    }

    private static int getGoalHeaderWidth(Minecraft client, MiningStats.GoalProgress progress, boolean visible)
    {
        if (!visible || progress == null)
        {
            return 0;
        }

        return client.textRenderer.getWidth("Daily Goal")
                + client.textRenderer.getWidth(UiFormat.formatProgress(progress.current(), progress.target()))
                + client.textRenderer.getWidth(UiFormat.formatGoalPercent(progress))
                + 16;
    }

    private static void drawGoalProgress(LegacyDrawContext context, Minecraft client, int x, int y, int width, MiningStats.GoalProgress progress)
    {
        int fillColor = UiFormat.getGoalProgressColor(progress);
        int fillWidth = progress.target() <= 0L
                ? 0
                : (int) Math.min(width, width * Math.max(0.0D, progress.current() / (double) progress.target()));
        String percentText = UiFormat.formatGoalPercent(progress);
        String progressText = UiFormat.formatProgress(progress.current(), progress.target());

        context.drawText(client.textRenderer, "Daily Goal", x, y, hudTitleColor(), Configs.useHudTextShadow());
        int progressX = x + Math.max(0, (width - client.textRenderer.getWidth(progressText)) / 2);
        context.drawText(client.textRenderer, progressText, progressX, y, hudTextColor(), Configs.useHudTextShadow());
        int percentX = x + width - client.textRenderer.getWidth(percentText);
        context.drawText(client.textRenderer, percentText, percentX, y, fillColor, Configs.useHudTextShadow());

        int barY = y + 11;
        context.fill(x, barY, x + width, barY + 6, GOAL_BAR_BG);
        if (fillWidth > 0)
        {
            context.fill(x, barY, x + fillWidth, barY + 6, fillColor);
        }
        context.drawBorder(x, barY, width, 6, GOAL_BAR_BORDER);
    }

    private static int getTextWidth(Minecraft client, Iterable<HudLine> lines)
    {
        int width = 0;
        for (HudLine line : lines)
        {
            width = Math.max(width, line.width(client.textRenderer));
        }
        return width;
    }

    private static int inactiveTextColor(String value, boolean sessionPaused)
    {
        String text = value == null ? "" : value.trim();
        return sessionPaused || "--".equals(text) || "Paused".equals(text) || ZERO_CLOCK.equals(text) ? hudInactiveColor() : hudTextColor();
    }

    private static int hudTitleColor()
    {
        return Configs.getHudTitleColor();
    }

    private static int hudTextColor()
    {
        return Configs.getHudTextColor();
    }

    private static int hudInactiveColor()
    {
        return Configs.getHudInactiveColor();
    }
}
