package com.mmm.tracker;

import com.google.gson.JsonObject;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;

/**
 * Weekly Fastest 100K: the fastest 100,000 consecutive blocks inside ONE session, per
 * Monday-Sunday UTC week, sent to the website as {@code mining_records.weekly_fastest_100k}.
 *
 * <ul>
 *   <li>The timer is wall-clock time from the first to the 100,000th block of the window.</li>
 *   <li>Pauses inside the window may total at most {@link #MAX_PAUSE_MS}; longer windows don't count.</li>
 *   <li>Faster than 100,000 blocks at 20 blocks/s (5,000 s) is physically impossible and ignored.</li>
 *   <li>A run belongs to the week it finished in. Last week's best is still sent during the first
 *       24 hours of the new week (the website's grace window) if this week has no run yet.</li>
 * </ul>
 * Not thread-safe: call from the client thread.
 */
public final class WeeklyFastest100kTracker
{
    public static final int TARGET_BLOCKS = 100_000;
    public static final long MAX_PAUSE_MS = 180_000L;
    public static final long MIN_RUN_MS = 5_000_000L;
    static final long GRACE_MS = 86_400_000L;

    /** A recorded run. */
    public static final class Run
    {
        public final String weekKey;
        public final long startedAtMs;
        public final long finishedAtMs;
        public final long pausedMs;
        public final String sessionKey;

        Run(String weekKey, long startedAtMs, long finishedAtMs, long pausedMs, String sessionKey)
        {
            this.weekKey = weekKey;
            this.startedAtMs = startedAtMs;
            this.finishedAtMs = finishedAtMs;
            this.pausedMs = pausedMs;
            this.sessionKey = sessionKey;
        }

        public long durationMs()
        {
            return finishedAtMs - startedAtMs;
        }

        public long seconds()
        {
            return Math.round(durationMs() / 1000.0D);
        }
    }

    private final int target;
    private final long[] blockTimes;
    private final long[] pausedAtBlock;
    private int next;
    private int size;
    private String sessionKey;
    private Run currentWeekBest;
    private Run previousWeekBest;

    public WeeklyFastest100kTracker()
    {
        this(TARGET_BLOCKS);
    }

    /** Smaller targets are for tests only; the website requires 100,000. */
    WeeklyFastest100kTracker(int target)
    {
        if (target <= 0) throw new IllegalArgumentException("target must be positive");
        this.target = target;
        this.blockTimes = new long[target];
        this.pausedAtBlock = new long[target];
    }

    /** Starts a new continuous session: earlier blocks can never join a window across sessions. */
    public void startSession(String newSessionKey)
    {
        sessionKey = newSessionKey;
        next = 0;
        size = 0;
    }

    public void endSession()
    {
        sessionKey = null;
        next = 0;
        size = 0;
    }

    /**
     * Records a block mined during the active (unpaused) session.
     *
     * @param nowMs           wall-clock time of the block
     * @param totalPausedMs   the session's accumulated pause time so far
     */
    public void recordBlock(long nowMs, long totalPausedMs)
    {
        if (sessionKey == null)
        {
            return;
        }
        blockTimes[next] = nowMs;
        pausedAtBlock[next] = totalPausedMs;
        next = (next + 1) % target;
        if (size < target)
        {
            size++;
            if (size < target)
            {
                return;
            }
        }
        // The buffer is full: the oldest entry (at `next`) is the block that started this 100K window.
        int oldest = next % target;
        considerRun(blockTimes[oldest], nowMs, Math.max(0L, totalPausedMs - pausedAtBlock[oldest]));
    }

    private void considerRun(long startedAtMs, long finishedAtMs, long pausedMs)
    {
        long duration = finishedAtMs - startedAtMs;
        if (duration < MIN_RUN_MS || pausedMs > MAX_PAUSE_MS)
        {
            return;
        }
        String week = weekKey(finishedAtMs);
        rollWeek(week);
        if (currentWeekBest == null || duration < currentWeekBest.durationMs())
        {
            currentWeekBest = new Run(week, startedAtMs, finishedAtMs, pausedMs, sessionKey);
        }
    }

    private void rollWeek(String week)
    {
        if (currentWeekBest != null && currentWeekBest.weekKey.equals(week) == false)
        {
            previousWeekBest = currentWeekBest;
            currentWeekBest = null;
        }
    }

    /** The run to send now, or null. */
    public Run runToSync(long nowMs)
    {
        String week = weekKey(nowMs);
        if (currentWeekBest != null && currentWeekBest.weekKey.equals(week))
        {
            return currentWeekBest;
        }
        String lastWeek = previousWeekKey(nowMs);
        Run last = currentWeekBest != null && currentWeekBest.weekKey.equals(lastWeek) ? currentWeekBest
                : previousWeekBest != null && previousWeekBest.weekKey.equals(lastWeek) ? previousWeekBest
                : null;
        return last != null && nowMs < weekStartMs(nowMs) + GRACE_MS ? last : null;
    }

    /** The {@code mining_records.weekly_fastest_100k} object, or null when there is nothing to send. */
    public JsonObject toJson(long nowMs)
    {
        Run run = runToSync(nowMs);
        if (run == null)
        {
            return null;
        }
        JsonObject json = new JsonObject();
        json.addProperty("seconds", run.seconds());
        json.addProperty("started_at", Instant.ofEpochMilli(run.startedAtMs).toString());
        json.addProperty("finished_at", Instant.ofEpochMilli(run.finishedAtMs).toString());
        json.addProperty("session_key", run.sessionKey);
        json.addProperty("paused_seconds", run.pausedMs / 1000L);
        return json;
    }

    static long weekStartMs(long epochMs)
    {
        LocalDate monday = Instant.ofEpochMilli(epochMs).atZone(ZoneOffset.UTC).toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        return monday.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
    }

    /** Week key = the Monday's ISO date, matching the website. */
    public static String weekKey(long epochMs)
    {
        return Instant.ofEpochMilli(weekStartMs(epochMs)).atZone(ZoneOffset.UTC).toLocalDate().toString();
    }

    static String previousWeekKey(long epochMs)
    {
        return weekKey(weekStartMs(epochMs) - 1L);
    }
}
