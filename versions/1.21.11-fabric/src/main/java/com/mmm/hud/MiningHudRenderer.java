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
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import java.util.Map;

public final class MiningHudRenderer
{
    private static final int SYNC_OK_COLOR = MmmUi.SUCCESS;
    private static final int SYNC_FAIL_COLOR = MmmUi.ERROR;
    private static final int HUD_NEUTRAL_BORDER_COLOR = 0x66090909;
    private static final int GOAL_BAR_BG = MmmUi.INSET;
    private static final int GOAL_BAR_BORDER = HUD_NEUTRAL_BORDER_COLOR;
    private static final int GOAL_BAR_EXTRA_HEIGHT = 24;
    private static final String ZERO_CLOCK = "00:00:00";
    private static final long HUD_MODEL_CACHE_NANOS = 50_000_000L;

    private static Map<HudPart, HudFrame> cachedFrames;
    private static boolean cachedShowTitle;
    private static boolean cachedSessionPaused;
    private static long hudModelCacheExpiresAtNanos;
    private static String pinnedIconId = "";
    private static ItemStack pinnedIcon = ItemStack.EMPTY;
    private static final int PINNED_HEIGHT = 58;
    private static final java.text.NumberFormat PINNED_NUMBERS = java.text.NumberFormat.getIntegerInstance(java.util.Locale.US);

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
            if (frame.lines.isEmpty() && frame.extraHeight == 0) continue;
            int[] bounds = bounds(client, part);
            // Keep HUD coordinates unchanged. Only draw over the GUI when clear of inventory slots.
            if (foreground != aboveScreen(client.currentScreen, bounds)) continue;
            float scale = part == HudPart.MAIN ? (float)Configs.Generic.HUD_SCALE.getDoubleValue() : part.scale();
            context.getMatrices().pushMatrix();
            context.getMatrices().translate(bounds[0], bounds[1]);
            context.getMatrices().scale(scale, scale);
            drawFrame(context, client, frame, part);
            context.getMatrices().popMatrix();
        }
    }

    private static boolean aboveScreen(Screen screen, int[] bounds) {
        if (!interactive(screen)) return false;
        if (!(screen instanceof InventoryScreen inventory)) return true;
        var access = (com.mmm.mixin.HandledScreenAccessor) inventory;
        int x = access.mmm$getInventoryX(), end = x + access.mmm$getInventoryWidth();
        return bounds[0] >= end || bounds[2] <= x && x <= screen.width - end + 2;
    }

    private static void drawExternal(DrawContext context, MinecraftClient client, HudPart part)
    {
        context.getMatrices().pushMatrix();
        if (part.free()) {
            int[] target = bounds(client, part);
            int[] main = getBounds(client);
            int x = part == HudPart.GRAPH ? main[0] : (context.getScaledWindowWidth() - hotbarWidth(client)) / 2;
            int y = part == HudPart.HOTBAR ? MinedBlockOverlayRenderer.playtimeY(context, client)
                    : main[3] + 82 <= context.getScaledWindowHeight() ? main[3] + 2 : main[1] - 82;
            context.getMatrices().translate(target[0], target[1]);
            context.getMatrices().scale(part.scale(), part.scale());
            context.getMatrices().translate(-x, -y);
        }
        if (part == HudPart.HOTBAR) PlaytimeHudRenderer.render(context, client);
        else SpeedGraphRenderer.render(context, client);
        context.getMatrices().popMatrix();
    }

    private static int hotbarWidth(MinecraftClient client) {
        return Math.min(client.getWindow().getScaledWidth() - 8,
                client.textRenderer.getWidth("World Playtime: " + com.mmm.tracker.PlaytimeTracker.worldClock()));
    }

    private static int drawRows(DrawContext c, TextRenderer font, List<HudLine> lines, int x, int y, int width) {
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

    private static void drawFrame(DrawContext context, MinecraftClient client, HudFrame frame, HudPart part)
    {
        if (FeatureToggle.MMM_HUD_BOUNDING_BOX.getBooleanValue())
            context.fill(0, 0, frame.width + 8, frame.height, Configs.getHudBackgroundColor());
        int y = drawRows(context, client.textRenderer, frame.lines, 4, 4, frame.width);
        if (frame.goal != null) drawGoalProgress(context, client, 4, y + 2, frame.width, frame.goal);
        if (frame.pin != null) {
            context.getMatrices().pushMatrix();
            context.getMatrices().translate(4, 0);
            drawPinnedCollection(context, client, y + (frame.goal == null ? 0 : GOAL_BAR_EXTRA_HEIGHT) + 3, frame.width, frame.pin);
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

    private static boolean interactive(Screen screen) {
        return screen instanceof ChatScreen || screen instanceof InventoryScreen;
    }

    public static void registerHud() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> HudPart.load(client));
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (interactive(screen))
                ScreenEvents.afterRender(screen).register((current, context, mx, my, delta) ->
                        drawFrames(context, client, true));
        });
    }

    public static int[] getBounds(MinecraftClient client) { return bounds(client, HudPart.MAIN); }

    static void invalidate() { cachedFrames = null; }

    static int[] bounds(MinecraftClient client, HudPart part)
    {
        if (part == HudPart.HOTBAR) return part.bounds(client, hotbarWidth(client), client.textRenderer.fontHeight + 1);
        if (part == HudPart.GRAPH) {
            int[] main = getBounds(client);
            return part.bounds(client, main[2] - main[0], 80);
        }
        HudFrame frame = frames(client).get(part);
        if (frame == null || frame.height == 8 && part != HudPart.MAIN)
            return part.bounds(client, client.textRenderer.getWidth(part.label) + 12, 18);
        if (part != HudPart.MAIN) return part.bounds(client, frame.width + 8, frame.height);
        double scale = Configs.Generic.HUD_SCALE.getDoubleValue();
        int w = (int)Math.ceil((frame.width + 8) * scale);
        int h = (int)Math.ceil(frame.height * scale);
        int x = resolveHudX(client, w), y = resolveHudY(client, h);
        return new int[]{x, y, x + w, y + h};
    }

    static boolean populated(HudPart part, MinecraftClient client) {
        if (part == HudPart.GRAPH) return FeatureToggle.MMM_HUD_SPEED_GRAPH.getBooleanValue()
                && com.mmm.tracker.MiningSpeedTracker.hasSessionData();
        if (part == HudPart.HOTBAR) return Configs.Generic.WORLD_PLAYTIME_ABOVE_HOTBAR.getBooleanValue();
        HudFrame frame = frames(client).get(part);
        return frame != null && frame.height > 8 && FeatureToggle.MMM_HUD.getBooleanValue();
    }

    private static Map<HudPart, HudFrame> frames(MinecraftClient client)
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
            int extra = (goal ? GOAL_BAR_EXTRA_HEIGHT : 0) + (pin == null ? 0 : PINNED_HEIGHT);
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

        void draw(DrawContext context, TextRenderer renderer, int x, int y, boolean shadow)
        {
            int drawX = x;
            for (HudSegment segment : this.segments)
            {
                context.drawText(renderer, Text.literal(segment.text()), drawX, y, segment.color(), shadow);
                drawX += renderer.getWidth(segment.text());
            }
        }
    }

    private static int resolveHudX(MinecraftClient client, int scaledWidth)
    {
        int maxX = Math.max(0, client.getWindow().getScaledWidth() - scaledWidth);
        int rawX = Math.max(0, Math.min(Configs.Generic.HUD_X.getIntegerValue(), 820));
        double normalized = rawX / 820.0D;
        HudAlignment alignment = (HudAlignment) Configs.Generic.HUD_ALIGNMENT.getOptionListValue();
        return switch (alignment)
        {
            case TOP_RIGHT, BOTTOM_RIGHT -> Math.max(0, Math.min(maxX, (int) Math.round(maxX * (1.0D - normalized))));
            default -> Math.max(0, Math.min(maxX, (int) Math.round(maxX * normalized)));
        };
    }

    private static int resolveHudY(MinecraftClient client, int scaledHeight)
    {
        int maxY = Math.max(0, client.getWindow().getScaledHeight() - scaledHeight);
        int rawY = Math.max(0, Math.min(Configs.Generic.HUD_Y.getIntegerValue(), 460));
        double normalized = rawY / 460.0D;
        HudAlignment alignment = (HudAlignment) Configs.Generic.HUD_ALIGNMENT.getOptionListValue();
        return switch (alignment)
        {
            case BOTTOM_LEFT, BOTTOM_RIGHT -> Math.max(0, Math.min(maxY, (int) Math.round(maxY * (1.0D - normalized))));
            default -> Math.max(0, Math.min(maxY, (int) Math.round(maxY * normalized)));
        };
    }

    private static void drawSyncIndicator(DrawContext context, int x, int y, int size, int color)
    {
        context.fill(x, y, x + size, y + size, color);
        com.mmm.ui.MmmUi.drawBorder(context, x, y, size, size, 0xAA000000);
    }

    private static boolean shouldShowDailyGoalBar(MiningStats.GoalProgress progress)
    {
        return Configs.Generic.HUD_DAILY_GOAL_BAR_VISIBLE.getBooleanValue()
                && Configs.hasDailyGoal()
                && progress != null
                && progress.enabled();
    }

    private static int getGoalHeaderWidth(MinecraftClient client, MiningStats.GoalProgress progress, boolean visible)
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

    private static int getTextWidth(MinecraftClient client, List<String> lines)
    {
        int width = 0;
        for (String line : lines)
        {
            width = Math.max(width, client.textRenderer.getWidth(Text.literal(line)));
        }
        return width;
    }

    private static int getTextWidth(MinecraftClient client, Iterable<HudLine> lines)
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
