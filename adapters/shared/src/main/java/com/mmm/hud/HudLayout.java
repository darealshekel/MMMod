package com.mmm.hud;

import java.util.ArrayList;
import java.util.List;

import com.mmm.config.Configs;
import com.mmm.config.Configs.HudAlignment;
import com.mmm.config.FeatureToggle;
import com.mmm.timer.MmmTimerState;
import com.mmm.tracker.MiningStats;
import com.mmm.tracker.PinnedCollection;
import com.mmm.timer.TimerHudRenderer;
import com.mmm.util.UiFormat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import java.util.Map;

/** Shared row model, inventory-safe placement and editor interaction for Yarn clients. */
final class HudLayout {
    private HudLayout() {}

    static final int GOAL_BAR_EXTRA_HEIGHT = 24;
    private static final String ZERO_CLOCK = "00:00:00";
    private static final long HUD_MODEL_CACHE_NANOS = 50_000_000L;

    private static Map<HudPart, HudFrame> cachedFrames;
    private static boolean cachedShowTitle;
    private static boolean cachedSessionPaused;
    private static long hudModelCacheExpiresAtNanos;
    static final int PINNED_HEIGHT = 58;

    static boolean aboveScreen(Screen screen, int[] bounds) {
        if (!interactive(screen)) return false;
        if (screen instanceof ChatScreen) return true;
        var access = (com.mmm.mixin.HandledScreenAccessor) screen;
        int x = access.mmm$getInventoryX(), end = x + access.mmm$getInventoryWidth();
        return bounds[0] >= end || bounds[2] <= x && x <= screen.width - end + 2;
    }

    static boolean interactive(Screen screen) {
        return screen instanceof ChatScreen || screen instanceof InventoryScreen
                || screen instanceof net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen;
    }

    static List<HudLine> buildHudLines(boolean showTitle, boolean sessionPaused)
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
            lines.add(MiningHudRenderer.hourLine().in(HudPart.HOUR));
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
        MiningHudRenderer.addPlaytimeRows(lines);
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

    public static int[] getBounds(MinecraftClient client) { return bounds(client, HudPart.MAIN); }

    static void invalidate() { cachedFrames = null; }

    static int[] bounds(MinecraftClient client, HudPart part)
    {
        if (part == HudPart.HOTBAR) return part.bounds(client, MiningHudRenderer.hotbarWidth(client), client.textRenderer.fontHeight + 1);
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

    static Map<HudPart, HudFrame> frames(MinecraftClient client)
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
        if (pinned != null && !MiningHudRenderer.HAS_PIN_ICON) {
            var rows = grouped.computeIfAbsent(HudPart.PIN.group(), key -> new ArrayList<>());
            rows.add(HudLine.text(pinned.name() + " / " + pinned.scope(), hudTextColor()).in(HudPart.PIN));
            rows.add(HudLine.text(UiFormat.formatCompact(pinned.count()) + " / "
                    + UiFormat.formatCompact(pinned.target()), Configs.getHudNumberColor()).in(HudPart.PIN));
        }
        if (bar) grouped.computeIfAbsent(HudPart.GOAL.group(), key -> new ArrayList<>());
        if (pinned != null) grouped.computeIfAbsent(HudPart.PIN.group(), key -> new ArrayList<>());
        cachedFrames = new java.util.EnumMap<>(HudPart.class);
        grouped.forEach((part, lines) -> {
            boolean goal = bar && HudPart.GOAL.group() == part;
            var pin = MiningHudRenderer.HAS_PIN_ICON && HudPart.PIN.group() == part ? pinned : null;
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

    record HudFrame(List<HudLine> lines, MiningStats.GoalProgress goal, PinnedCollection.View pin,
                            int width, int height, int extraHeight) {}

    record HudSegment(String text, int color)
    {
    }

    record HudLine(List<HudSegment> segments, HudPart part)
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

    static int hudTitleColor()
    {
        return Configs.getHudTitleColor();
    }

    static int hudTextColor()
    {
        return Configs.getHudTextColor();
    }

    private static int hudInactiveColor()
    {
        return Configs.getHudInactiveColor();
    }

    static final class Editor {
        static final HudModuleId[] MODULES = {HudModuleId.TIMER, HudModuleId.BLOCK_STATS, HudModuleId.ACTIVE_DIGGERS, HudModuleId.MINED_BLOCKS};
        static final HudPart[] PARTS = java.util.Arrays.stream(HudPart.values())
                .filter(p -> MiningHudRenderer.HAS_PLAYTIME_ROWS
                        || p != HudPart.WORLD_TIME && p != HudPart.MOD_TIME && p != HudPart.ALL_TIME)
                .toArray(HudPart[]::new);
        static final int STEP = 19;
        HudPart selected = HudPart.MAIN;
        HudModuleId module;
        int scroll, dx, dy;
        boolean dragging, left, collapsed;
        MinecraftClient client;
        int width, height;

        void init(MinecraftClient client, int width, int height) {
            this.client = client;
            this.width = width;
            this.height = height;
            dragging = false;
            scroll = Math.min(scroll, count() - capacity());
        }

        void reset() {
            TimerHudRenderer.resetLayout();
            Configs.Generic.HUD_X.resetToDefault();
            Configs.Generic.HUD_Y.resetToDefault();
            Configs.Generic.HUD_SCALE.resetToDefault();
            HudPart.reset();
            selected = HudPart.MAIN;
            module = null;
            invalidate();
            save();
        }

        int panelWidth() { return Math.min(230, width - 12); }
        int x() { return left ? 6 : width - panelWidth() - 6; }
        int capacity() { return Math.max(1, Math.min(12, (height - 100) / STEP)); }
        int footer() { return 37 + capacity() * STEP; }
        int count() { return PARTS.length + MODULES.length; }

        boolean panel(double mx, double my) {
            return !collapsed && mx >= x() && mx < x() + panelWidth() && my >= 6 && my < footer() + 46;
        }

        HudPart partAt(int i) { return i < 2 ? PARTS[i] : i < 2 + MODULES.length ? null : PARTS[i - MODULES.length]; }
        HudModuleId moduleAt(int i) { return i >= 2 && i < 2 + MODULES.length ? MODULES[i - 2] : null; }

        void split(HudPart p) {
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

        public boolean mouseClicked(double mx, double my, int button) {
            if (button != 0) return false;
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

        boolean begin(double mx, double my, HudPart part, HudModuleId m) {
            int[] b = m == null ? HudLayout.bounds(client, part) : TimerHudRenderer.getBounds(client, m);
            if (mx < b[0] || mx >= b[2] || my < b[1] || my >= b[3]) return false;
            dragging = true;
            selected = part;
            module = m;
            dx = (int)mx - b[0];
            dy = (int)my - b[1];
            return true;
        }

        public boolean mouseDragged(double mx, double my, int button, double deltaX, double deltaY) {
            if (!dragging || button != 0) return false;
            int x = (int)mx - dx, y = (int)my - dy;
            if (module != null) TimerHudRenderer.setModulePosition(client, module, x, y);
            else if (selected == HudPart.MAIN) setMainHudPosition(client, x, y);
            else selected.move(client, x, y, HudLayout.bounds(client, selected));
            return true;
        }

        public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
            if (panel(mx, my)) scroll = Math.max(0, Math.min(scroll - (int)Math.signum(vertical), count() - capacity()));
            else adjustScale(Math.signum(vertical) * 0.05);
            return true;
        }

        void adjustScale(double delta) {
            if (module != null) TimerHudRenderer.adjustScale(module, delta);
            else if (selected == HudPart.MAIN) Configs.Generic.HUD_SCALE.setDoubleValue(Math.max(0.25, Math.min(scale() + delta, 1.75)));
            else selected.resize(delta);
        }

        double scale() {
            if (module == null) return selected == HudPart.MAIN ? Configs.Generic.HUD_SCALE.getDoubleValue() : selected.scale();
            return switch (module) {
                case BLOCK_STATS -> Configs.Generic.BLOCK_STATS_SCALE.getDoubleValue();
                case TIMER -> Configs.Generic.TIMER_HUD_SCALE.getDoubleValue();
                case ACTIVE_DIGGERS -> Configs.Generic.ACTIVE_DIGGERS_SCALE.getDoubleValue();
                case MINED_BLOCKS -> Configs.Generic.MINED_BLOCK_OVERLAY_SCALE.getDoubleValue();
                default -> 1;
            };
        }

        void save() {
            Configs.saveToFile();
            MmmTimerState.save();
            HudPart.save();
        }

        void setMainHudPosition(MinecraftClient client, int actualX, int actualY)
        {
            int[] bounds = MiningHudRenderer.getBounds(client);
            int width = bounds[2] - bounds[0];
            int height = bounds[3] - bounds[1];
            int maxX = Math.max(1, client.getWindow().getScaledWidth() - width);
            int maxY = Math.max(1, client.getWindow().getScaledHeight() - height);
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
