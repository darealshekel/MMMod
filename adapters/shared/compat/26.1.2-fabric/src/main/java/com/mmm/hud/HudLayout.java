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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import com.mmm.timer.TimerHudRenderer;
import net.minecraft.client.gui.components.Button;
import com.mmm.ui.MmmUi;
import com.mmm.util.UiFormat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import java.util.Map;

final class HudLayout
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

    private HudLayout()
    {
    }

    public static void render(GuiGraphicsExtractor context, Minecraft client)
    {
        if (client.player == null || MiningHudRenderer.hidden(client)) return;
        if (Configs.Generic.WORLD_PLAYTIME_ABOVE_HOTBAR.getBooleanValue())
            drawHotbar(context, client);
        if (FeatureToggle.MMM_HUD_SPEED_GRAPH.getBooleanValue() && com.mmm.tracker.MiningSpeedTracker.hasSessionData())
            SpeedGraphRenderer.render(context, client);
        drawFrames(context, client, false);
    }

    private static void drawFrames(GuiGraphicsExtractor context, Minecraft client, boolean foreground)
    {
        if (client.player == null || MiningHudRenderer.hidden(client) || !FeatureToggle.MMM_HUD.getBooleanValue()) return;
        for (var entry : frames(client).entrySet()) {
            HudPart part = entry.getKey();
            HudFrame frame = entry.getValue();
            if (frame.lines.isEmpty() && frame.extraHeight == 0) continue;
            int[] bounds = bounds(client, part);
            // Keep HUD coordinates unchanged. Only draw over the GUI when clear of inventory slots.
            if (foreground != aboveScreen(MiningHudRenderer.screen(client), bounds)) continue;
            float scale = part == HudPart.MAIN ? (float)Configs.Generic.HUD_SCALE.getDoubleValue() : part.scale();
            context.pose().pushMatrix();
            context.pose().translate(bounds[0], bounds[1]);
            context.pose().scale(scale, scale);
            drawFrame(context, client, frame);
            context.pose().popMatrix();
        }
    }

    private static boolean aboveScreen(Screen screen, int[] bounds) {
        if (!interactive(screen)) return false;
        if (screen instanceof ChatScreen) return true;
        var access = (com.mmm.mixin.HandledScreenAccessor) screen;
        int x = access.mmm$getInventoryX(), end = x + access.mmm$getInventoryWidth();
        return bounds[0] >= end || bounds[2] <= x && x <= screen.width - end + 2;
    }

    private static void drawHotbar(GuiGraphicsExtractor context, Minecraft client)
    {
        HudPart part = HudPart.HOTBAR;
        String clock = hotbarClock(client);
        int[] target = part.free() ? part.bounds(client, client.font.width(clock), client.font.lineHeight + 1)
                : new int[]{(client.getWindow().getGuiScaledWidth() - client.font.width(clock)) / 2,
                        TimerHudRenderer.playtimeY(client)};
        context.pose().pushMatrix();
        context.pose().translate(target[0], target[1]);
        context.pose().scale(part.scale(), part.scale());
        context.text(client.font, clock, 0, 0, 0xFFFFFFFF, Configs.useHudTextShadow());
        context.pose().popMatrix();
    }

    private static String hotbarClock(Minecraft client) {
        var format = (com.mmm.config.PlaytimeFormat) Configs.Generic.PLAYTIME_FORMAT.getOptionListValue();
        return com.mmm.tracker.NativeWorldPlaytime.label(client.getConnection(), format);
    }

    private static int drawRows(GuiGraphicsExtractor c, Font font, List<HudLine> lines, int x, int y, int width) {
        boolean shadow = Configs.useHudTextShadow();
        for (HudLine line : lines) {
            int h = font.lineHeight + 2;
            if (Configs.Generic.HUD_TEXT_BACKGROUND.getBooleanValue())
                c.fill(x - 2, y - 1, x + width + 2, y + h - 1, Configs.getHudBackgroundColor());
            if (line.part == HudPart.HEADER) {
                long now = System.currentTimeMillis();
                boolean healthy = CloudSyncManager.isHudHealthy(now) && DigsSyncManager.isHudHealthy(now);
                drawSyncIndicator(c, x, y, font.lineHeight, healthy ? SYNC_OK_COLOR : SYNC_FAIL_COLOR);
                line.draw(c, font, x + font.lineHeight + 4, y, shadow);
            } else {
                line.draw(c, font, x, y, shadow);
            }
            y += h;
        }
        return y;
    }

    private static void drawFrame(GuiGraphicsExtractor context, Minecraft client, HudFrame frame)
    {
        if (FeatureToggle.MMM_HUD_BOUNDING_BOX.getBooleanValue())
            context.fill(0, 0, frame.width + 8, frame.height, Configs.getHudBackgroundColor());
        int y = drawRows(context, client.font, frame.lines, 4, 4, frame.width);
        if (frame.goal != null) drawGoalProgress(context, client, 4, y + 2, frame.width, frame.goal);
        if (frame.pin != null) {
            context.pose().pushMatrix();
            context.pose().translate(4, 0);
            drawPinnedCollection(context, client, y + (frame.goal == null ? 0 : GOAL_BAR_EXTRA_HEIGHT) + 3, frame.width, frame.pin);
            context.pose().popMatrix();
        }
    }

    private static void drawPinnedCollection(GuiGraphicsExtractor context, Minecraft client, int y, int width, PinnedCollection.View pin)
    {
        if (!pinnedIconId.equals(pin.blockId())) {
            pinnedIconId = pin.blockId();
            pinnedIcon = new ItemStack(BuiltInRegistries.BLOCK.getValue(Identifier.parse(com.mmm.tracker.CollectionProgress.iconId(pin.blockId()))).asItem());
        }
        if (Configs.Generic.HUD_TEXT_BACKGROUND.getBooleanValue())
            context.fill(-2, y - 2, width + 2, y + PINNED_HEIGHT - 3, Configs.getHudBackgroundColor());
        context.item(pinnedIcon, 0, y + 2);
        boolean shadow = Configs.useHudTextShadow();
        MmmUi.drawTextWithin(context, client.font, pin.name(), 22, y, width - 22, hudTextColor(), shadow);
        MmmUi.drawTextWithin(context, client.font, pin.scope(), 22, y + 11, width - 22, MmmUi.LABEL, shadow);
        String progress = PINNED_NUMBERS.format(pin.count()) + " / " + PINNED_NUMBERS.format(pin.target())
                + (pin.completed() ? " | Complete" : String.format(java.util.Locale.ROOT, " | %.1f%%", pin.fraction() * 100));
        MmmUi.drawTextWithin(context, client.font, progress, 0, y + 24, width, hudTextColor(), shadow);
        context.text(client.font, net.minecraft.locale.Language.getInstance().getVisualOrder(
                client.font.substrByWidth(com.mmm.ui.CollectionRankText.format(pin.rank()), width)),
                0, y + 36, hudTextColor(), shadow);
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
        return screen instanceof ChatScreen || screen instanceof InventoryScreen
                || screen instanceof CreativeModeInventoryScreen;
    }

    public static void registerHud() {
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> HudPart.load(client));
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (interactive(screen))
                com.mmm.ui.GameUi.after(screen, context ->
                        drawFrames(context, client, true));
        });
    }

    public static int[] getBounds(Minecraft client) { return bounds(client, HudPart.MAIN); }

    static void invalidate() { cachedFrames = null; }

    static int[] bounds(Minecraft client, HudPart part)
    {
        if (part == HudPart.HOTBAR) return part.bounds(client, client.font.width(hotbarClock(client)), client.font.lineHeight + 1);
        if (part == HudPart.GRAPH) {
            int[] main = getBounds(client);
            return part.bounds(client, SpeedGraphRenderer.width(main), 80);
        }
        HudFrame frame = frames(client).get(part);
        if (frame == null || frame.height == 8 && part != HudPart.MAIN)
            return part.bounds(client, client.font.width(part.label) + 12, 18);
        if (part != HudPart.MAIN) return part.bounds(client, frame.width + 8, frame.height);
        double scale = Configs.Generic.HUD_SCALE.getDoubleValue();
        int w = (int)Math.ceil((frame.width + 8) * scale);
        int h = (int)Math.ceil(frame.height * scale);
        int x = resolveHudX(client, w), y = resolveHudY(client, h);
        return new int[]{x, y, x + w, y + h};
    }

    static boolean populated(HudPart part, Minecraft client) {
        if (part == HudPart.GRAPH) return FeatureToggle.MMM_HUD_SPEED_GRAPH.getBooleanValue()
                && com.mmm.tracker.MiningSpeedTracker.hasSessionData();
        if (part == HudPart.HOTBAR) return Configs.Generic.WORLD_PLAYTIME_ABOVE_HOTBAR.getBooleanValue();
        HudFrame frame = frames(client).get(part);
        return frame != null && frame.height > 8 && FeatureToggle.MMM_HUD.getBooleanValue();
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
            int extra = (goal ? GOAL_BAR_EXTRA_HEIGHT : 0) + (pin == null ? 0 : PINNED_HEIGHT);
            int height = 8 + extra + lines.size() * (client.font.lineHeight + 2);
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

        int width(Font renderer)
        {
            int width = 0;
            for (HudSegment segment : this.segments)
            {
                width += renderer.width(segment.text());
            }
            return part == HudPart.HEADER ? width + renderer.lineHeight + 4 : width;
        }

        void draw(GuiGraphicsExtractor context, Font renderer, int x, int y, boolean shadow)
        {
            int drawX = x;
            for (HudSegment segment : this.segments)
            {
                context.text(renderer, Component.literal(segment.text()), drawX, y, segment.color(), shadow);
                drawX += renderer.width(segment.text());
            }
        }
    }

    private static int resolveHudX(Minecraft client, int scaledWidth)
    {
        int maxX = Math.max(0, client.getWindow().getGuiScaledWidth() - scaledWidth);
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
        int maxY = Math.max(0, client.getWindow().getGuiScaledHeight() - scaledHeight);
        int rawY = Math.max(0, Math.min(Configs.Generic.HUD_Y.getIntegerValue(), 460));
        double normalized = rawY / 460.0D;
        HudAlignment alignment = (HudAlignment) Configs.Generic.HUD_ALIGNMENT.getOptionListValue();
        return switch (alignment)
        {
            case BOTTOM_LEFT, BOTTOM_RIGHT -> Math.max(0, Math.min(maxY, (int) Math.round(maxY * (1.0D - normalized))));
            default -> Math.max(0, Math.min(maxY, (int) Math.round(maxY * normalized)));
        };
    }

    private static void drawSyncIndicator(GuiGraphicsExtractor context, int x, int y, int size, int color)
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

    private static int getGoalHeaderWidth(Minecraft client, MiningStats.GoalProgress progress, boolean visible)
    {
        if (!visible || progress == null)
        {
            return 0;
        }

        return client.font.width("Daily Goal")
                + client.font.width(UiFormat.formatProgress(progress.current(), progress.target()))
                + client.font.width(UiFormat.formatGoalPercent(progress))
                + 16;
    }

    private static void drawGoalProgress(GuiGraphicsExtractor context, Minecraft client, int x, int y, int width, MiningStats.GoalProgress progress)
    {
        int fillColor = UiFormat.getGoalProgressColor(progress);
        int fillWidth = progress.target() <= 0L
                ? 0
                : (int) Math.min(width, width * Math.max(0.0D, progress.current() / (double) progress.target()));
        String percentText = UiFormat.formatGoalPercent(progress);
        String progressText = UiFormat.formatProgress(progress.current(), progress.target());

        context.text(client.font, Component.literal("Daily Goal"), x, y, hudTitleColor(), Configs.useHudTextShadow());
        int progressX = x + Math.max(0, (width - client.font.width(progressText)) / 2);
        context.text(client.font, Component.literal(progressText), progressX, y, hudTextColor(), Configs.useHudTextShadow());
        int percentX = x + width - client.font.width(percentText);
        context.text(client.font, Component.literal(percentText), percentX, y, fillColor, Configs.useHudTextShadow());

        int barY = y + 11;
        context.fill(x, barY, x + width, barY + 6, GOAL_BAR_BG);
        if (fillWidth > 0)
        {
            context.fill(x, barY, x + fillWidth, barY + 6, fillColor);
        }
        com.mmm.ui.MmmUi.drawBorder(context, x, barY, width, 6, GOAL_BAR_BORDER);
    }

    private static int getTextWidth(Minecraft client, Iterable<HudLine> lines)
    {
        int width = 0;
        for (HudLine line : lines)
        {
            width = Math.max(width, line.width(client.font));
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
    abstract static class Editor extends com.mmm.ui.CompatScreen
    {
        private static final HudModuleId[] MODULES = {HudModuleId.TIMER, HudModuleId.BLOCK_STATS, HudModuleId.ACTIVE_DIGGERS, HudModuleId.MINED_BLOCKS};
        // These versions expose native hotbar playtime, not the three account history rows.
        private static final HudPart[] PARTS = java.util.Arrays.stream(HudPart.values())
                .filter(p -> p != HudPart.WORLD_TIME && p != HudPart.MOD_TIME && p != HudPart.ALL_TIME)
                .toArray(HudPart[]::new);
        private static final int STEP = 19;
        protected final Screen parent;
        private final Minecraft client = Minecraft.getInstance();
        private HudPart selected = HudPart.MAIN;
        private HudModuleId module;
        private int scroll, dx, dy;
        private boolean dragging, left, collapsed;

        Editor(Screen parent) {
            super(Component.literal("Move HUD"));
            this.parent = parent;
        }

        private int panelWidth() { return Math.min(230, width - 12); }
        private int x() { return left ? 6 : width - panelWidth() - 6; }
        private int capacity() { return Math.max(1, Math.min(12, (height - 100) / STEP)); }
        private int footer() { return 37 + capacity() * STEP; }
        private int count() { return PARTS.length + MODULES.length; }

        private void button(String text, int x, int y, int w, Runnable action) {
            addRenderableWidget(Button.builder(Component.literal(text), b -> action.run()).bounds(x, y, w, 18).build());
        }

        @Override
        protected void init() {
            MmmUi.ensureCursorVisible();
            scroll = Math.min(scroll, count() - capacity());
            int x = x(), w = panelWidth(), y = footer();
            button(collapsed ? "+" : "_", x + w - 25, 10, 19, () -> { collapsed = !collapsed; rebuildWidgets(); });
            if (collapsed) return;
            button(left ? ">" : "<", x + w - 48, 10, 19, () -> { left = !left; rebuildWidgets(); });
            addRenderableWidget(UnearthedToggle.button(x + 6, y, w - 12));
            button("-", x + 6, y + 23, 19, () -> adjustScale(-0.05));
            button("+", x + 28, y + 23, 19, () -> adjustScale(0.05));
            button("Reset", x + w - 112, y + 23, 51, () -> {
                TimerHudRenderer.resetLayout();
                Configs.Generic.HUD_X.resetToDefault();
                Configs.Generic.HUD_Y.resetToDefault();
                Configs.Generic.HUD_SCALE.resetToDefault();
                HudPart.reset();
                selected = HudPart.MAIN;
                module = null;
                HudLayout.invalidate();
                HudPart.save();
            });
            button("Done", x + w - 57, y + 23, 51, this::onClose);
        }

        private boolean panel(double mx, double my) {
            return !collapsed && mx >= x() && mx < x() + panelWidth() && my >= 6 && my < footer() + 46;
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {
            MmmUi.ensureCursorVisible();
            context.fill(0, 0, width, height, 0x33050505);
            HudLayout.render(context, client);
            for (var m : MODULES) {
                if (TimerHudRenderer.isVisible(m) || module == m) {
                    TimerHudRenderer.drawModule(context, client, m, true);
                    border(context, TimerHudRenderer.getBounds(client, m), module == m);
                }
            }
            for (var part : PARTS) {
                if (part != HudPart.MAIN && !part.free()) continue;
                int[] b = HudLayout.bounds(client, part);
                if (!HudLayout.populated(part, client)) {
                    context.fill(b[0], b[1], b[2], b[3], MmmUi.INSET);
                    MmmUi.drawTextWithin(context, font, part.label, b[0] + 2, b[1] + 2,
                            Math.max(0, b[2] - b[0] - 4), MmmUi.MUTED, false);
                }
                border(context, b, module == null && selected == part);
            }
            if (!collapsed && !dragging) drawPanel(context, mouseX, mouseY);
            if (!dragging) super.extractRenderState(context, mouseX, mouseY, delta);
        }

        private void border(GuiGraphicsExtractor context, int[] b, boolean active) {
            MmmUi.drawBorder(context, b[0] - 1, b[1] - 1, b[2] - b[0] + 2, b[3] - b[1] + 2,
                    active ? MmmUi.accent() : MmmUi.accentSoft());
        }

        private void drawPanel(GuiGraphicsExtractor context, int mx, int my) {
            int x = x(), w = panelWidth();
            MmmUi.card(context, x, 6, w, footer() + 40, MmmUi.PANEL, MmmUi.BORDER);
            MmmUi.drawSectionHeading(context, font, "MOVE HUD", x + 8, 15, w - 60);
            for (int r = 0; r < capacity(); r++) {
                int i = scroll + r, y = 33 + r * STEP;
                HudPart p = partAt(i);
                HudModuleId m = moduleAt(i);
                boolean active = m == module && (m != null || p == selected);
                boolean hover = mx >= x && mx < x + w && my >= y && my < y + STEP;
                context.fill(x + 5, y, x + w - 8, y + STEP - 1, active || hover ? MmmUi.accentSoft() : MmmUi.INSET);
                String label = m != null ? m.label() : p.label;
                MmmUi.drawTextWithin(context, font, label, x + 10, y + 5, w - 71, active || hover ? MmmUi.TEXT : MmmUi.MUTED, false);
                String action = m != null ? (TimerHudRenderer.isVisible(m) ? "On" : "Off")
                        : p == HudPart.MAIN ? "" : p.free() ? "Join" : "Split";
                MmmUi.drawTextWithin(context, font, action, x + w - 50, y + 5, 40,
                        hover && mx >= x + w - 56 ? MmmUi.accent() : MmmUi.TEXT, false);
            }
            int top = 33 + scroll * capacity() * STEP / count();
            context.fill(x + w - 5, top, x + w - 3, top + capacity() * capacity() * STEP / count(), MmmUi.accent());
            MmmUi.drawTextWithin(context, font, Math.round(scale() * 100) + "%", x + 55, footer() + 28, 53, MmmUi.TEXT, false);
        }

        private HudPart partAt(int i) { return i < 2 ? PARTS[i] : i < 2 + MODULES.length ? null : PARTS[i - MODULES.length]; }
        private HudModuleId moduleAt(int i) { return i >= 2 && i < 2 + MODULES.length ? MODULES[i - 2] : null; }

        private void split(HudPart p) {
            p.toggle();
            int[] b = HudLayout.bounds(client, p);
            int px = left ? x() + panelWidth() + 10 : Math.max(2, x() - 12 - (b[2] - b[0]));
            int w = b[2] - b[0], h = b[3] - b[1];
            int py = Math.max(5, (height - h) / 2);
            for (int i = 0; i < height; i += 10) {
                int candidate = (py + i) % height;
                if (candidate + h > height) continue;
                boolean clear = true;
                for (HudPart other : PARTS) {
                    if (other == p || other != HudPart.MAIN && !other.free()) continue;
                    int[] box = HudLayout.bounds(client, other);
                    if (px < box[2] + 4 && px + w + 4 > box[0] && candidate < box[3] + 4 && candidate + h + 4 > box[1]) {
                        clear = false;
                        break;
                    }
                }
                if (clear) { py = candidate; break; }
            }
            p.move(client, px, py, b);
        }

        @Override
        public boolean mouseClicked(double mx, double my, int button) {
            if (button != 0) return false;
            for (var child : children()) {
                if (child instanceof Button widget && com.mmm.ui.GameUi.visible(widget) && widget.isMouseOver(mx, my)) return false;
            }
            if (panel(mx, my)) {
                if (my < 33 || my >= 33 + STEP * capacity()) return true;
                int i = scroll + (int)(my - 33) / STEP;
                HudPart p = partAt(i);
                module = moduleAt(i);
                if (module != null) {
                    if (mx >= x() + panelWidth() - 56) TimerHudRenderer.toggleVisible(module);
                } else {
                    if (p != HudPart.MAIN && !p.free()) split(p);
                    else if (p.free() && mx >= x() + panelWidth() - 56) p.toggle();
                    selected = p.group();
                }
                return true;
            }
            if (begin(mx, my, selected, module)) return true;
            for (var m : MODULES)
                if (TimerHudRenderer.isVisible(m) && begin(mx, my, null, m)) return true;
            for (var p : PARTS)
                if (p.free() && begin(mx, my, p, null)) return true;
            return begin(mx, my, HudPart.MAIN, null);
        }

        private boolean begin(double mx, double my, HudPart part, HudModuleId m) {
            int[] b = m == null ? HudLayout.bounds(client, part) : TimerHudRenderer.getBounds(client, m);
            if (mx < b[0] || mx >= b[2] || my < b[1] || my >= b[3]) return false;
            dragging = true;
            selected = part;
            module = m;
            dx = (int)mx - b[0];
            dy = (int)my - b[1];
            return true;
        }

        @Override
        public boolean mouseDragged(double mx, double my, int button, double deltaX, double deltaY) {
            if (!dragging || button != 0) return false;
            int x = (int)mx - dx, y = (int)my - dy;
            if (module != null) TimerHudRenderer.setModulePosition(client, module, x, y);
            else if (selected == HudPart.MAIN) setMainHudPosition(client, x, y);
            else selected.move(client, x, y, HudLayout.bounds(client, selected));
            return true;
        }

        @Override
        public boolean mouseReleased(double mx, double my, int button) {
            if (button == 0) {
                dragging = false;
                save();
            }
            return super.mouseReleased(mx, my, button);
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
            if (panel(mx, my)) scroll = Math.clamp(scroll - (int)Math.signum(vertical), 0, count() - capacity());
            else adjustScale(Math.signum(vertical) * 0.05);
            return true;
        }

        private void adjustScale(double delta) {
            if (module != null) TimerHudRenderer.adjustScale(module, delta);
            else if (selected == HudPart.MAIN) Configs.Generic.HUD_SCALE.setDoubleValue(Math.clamp(scale() + delta, 0.25, 1.75));
            else selected.resize(delta);
        }

        private double scale() {
            if (module == null) return selected == HudPart.MAIN ? Configs.Generic.HUD_SCALE.getDoubleValue() : selected.scale();
            return switch (module) {
                case BLOCK_STATS -> Configs.Generic.BLOCK_STATS_SCALE.getDoubleValue();
                case TIMER -> Configs.Generic.TIMER_HUD_SCALE.getDoubleValue();
                case ACTIVE_DIGGERS -> Configs.Generic.ACTIVE_DIGGERS_SCALE.getDoubleValue();
                case MINED_BLOCKS -> Configs.Generic.MINED_BLOCK_OVERLAY_SCALE.getDoubleValue();
                default -> 1;
            };
        }

        private void save() {
            Configs.saveToFile();
            MmmTimerState.save();
            HudPart.save();
        }

        @Override public void onClose() { save(); returnToParent(); }
        abstract void returnToParent();
        @Override public boolean isPauseScreen() { return MmmUi.shouldPauseGame(); }
        @Override public void extractBackground(GuiGraphicsExtractor context, int mouseX, int mouseY, float delta) {}

        private void setMainHudPosition(Minecraft client, int actualX, int actualY)
        {
            int[] bounds = HudLayout.getBounds(client);
            int width = bounds[2] - bounds[0];
            int height = bounds[3] - bounds[1];
            int maxX = Math.max(1, client.getWindow().getGuiScaledWidth() - width);
            int maxY = Math.max(1, client.getWindow().getGuiScaledHeight() - height);
            int clampedX = Math.max(0, Math.min(maxX, actualX));
            int clampedY = Math.max(0, Math.min(maxY, actualY));
            HudAlignment alignment = (HudAlignment) Configs.Generic.HUD_ALIGNMENT.getOptionListValue();

            int storedX = switch (alignment)
            {
                case TOP_RIGHT, BOTTOM_RIGHT -> (int) Math.round((1.0D - (clampedX / (double) maxX)) * 820.0D);
                default -> (int) Math.round((clampedX / (double) maxX) * 820.0D);
            };
            int storedY = switch (alignment)
            {
                case BOTTOM_LEFT, BOTTOM_RIGHT -> (int) Math.round((1.0D - (clampedY / (double) maxY)) * 460.0D);
                default -> (int) Math.round((clampedY / (double) maxY) * 460.0D);
            };
            Configs.Generic.HUD_X.setIntegerValue(Math.max(0, Math.min(820, storedX)));
            Configs.Generic.HUD_Y.setIntegerValue(Math.max(0, Math.min(460, storedY)));
        }
    }
}
