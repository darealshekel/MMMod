package com.mmm.tracker;

import com.google.gson.JsonObject;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WeeklyFastest100kTrackerTest
{
    // Tuesday 2026-11-24 10:00 UTC
    private static final long TUESDAY = Instant.parse("2026-11-24T10:00:00Z").toEpochMilli();

    /** A tiny 4-block target with the real 5,000 s floor scaled down via block spacing. */
    private static void mine(WeeklyFastest100kTracker tracker, long start, long spacingMs, int blocks, long pausedMs)
    {
        for (int i = 0; i < blocks; i++)
        {
            tracker.recordBlock(start + i * spacingMs, pausedMs);
        }
    }

    @Test void recordsTheFastestWindowInsideOneSession()
    {
        var tracker = new WeeklyFastest100kTracker(4);
        tracker.startSession("sess_1");
        // 4 blocks spread over 6,000 s, then 4 more over 5,400 s.
        mine(tracker, TUESDAY, 2_000_000L, 4, 0L);
        mine(tracker, TUESDAY + 20_000_000L, 1_800_000L, 4, 0L);
        var run = tracker.runToSync(TUESDAY + 40_000_000L);
        assertNotNull(run);
        assertEquals(5_400L, run.seconds());
        assertEquals("sess_1", run.sessionKey);
        assertEquals("2026-11-23", run.weekKey);
    }

    @Test void ignoresRunsBelowThePhysicalFloor()
    {
        var tracker = new WeeklyFastest100kTracker(4);
        tracker.startSession("sess_1");
        mine(tracker, TUESDAY, 1_000_000L, 4, 0L); // 3 gaps = 3,000 s < 5,000 s floor
        assertNull(tracker.runToSync(TUESDAY + 10_000_000L));
    }

    @Test void rejectsWindowsWithTooMuchPause()
    {
        var tracker = new WeeklyFastest100kTracker(4);
        tracker.startSession("sess_1");
        tracker.recordBlock(TUESDAY, 0L);
        tracker.recordBlock(TUESDAY + 2_000_000L, 0L);
        tracker.recordBlock(TUESDAY + 4_000_000L, 100_000L);
        tracker.recordBlock(TUESDAY + 6_000_000L, 200_000L); // 200 s paused inside the window
        assertNull(tracker.runToSync(TUESDAY + 7_000_000L));
    }

    @Test void neverJoinsBlocksAcrossSessions()
    {
        var tracker = new WeeklyFastest100kTracker(4);
        tracker.startSession("sess_1");
        mine(tracker, TUESDAY, 2_000_000L, 3, 0L);
        tracker.startSession("sess_2");
        tracker.recordBlock(TUESDAY + 6_000_000L, 0L);
        assertNull(tracker.runToSync(TUESDAY + 7_000_000L));
    }

    @Test void sendsLastWeeksRunOnlyDuringTheGraceWindow()
    {
        var tracker = new WeeklyFastest100kTracker(4);
        tracker.startSession("sess_1");
        long sunday = Instant.parse("2026-11-22T18:00:00Z").toEpochMilli();
        mine(tracker, sunday, 2_000_000L, 4, 0L); // finishes Sunday 2026-11-22 ~19:40 UTC
        long mondayMorning = Instant.parse("2026-11-23T08:00:00Z").toEpochMilli();
        long tuesdayMorning = Instant.parse("2026-11-24T08:00:00Z").toEpochMilli();
        assertEquals("2026-11-16", tracker.runToSync(mondayMorning).weekKey);
        assertNull(tracker.runToSync(tuesdayMorning));
    }

    @Test void serializesForTheWebsite()
    {
        var tracker = new WeeklyFastest100kTracker(4);
        tracker.startSession("sess_9");
        mine(tracker, TUESDAY, 2_000_000L, 4, 30_000L);
        JsonObject json = tracker.toJson(TUESDAY + 7_000_000L);
        assertNotNull(json);
        assertEquals(6_000L, json.get("seconds").getAsLong());
        assertEquals("2026-11-24T10:00:00Z", json.get("started_at").getAsString());
        assertEquals("sess_9", json.get("session_key").getAsString());
        assertEquals(0L, json.get("paused_seconds").getAsLong());
        assertEquals("2026-11-23", WeeklyFastest100kTracker.weekKey(TUESDAY));
    }
}
