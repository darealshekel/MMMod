package com.mmm.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;

import org.junit.jupiter.api.Test;

class DailyProgressPolicyTest
{
    private static final long NOW = Instant.parse("2026-07-23T12:00:00Z").toEpochMilli();

    @Test void noGoalIsAValidTargetAndDoesNotDiscardTodaysBlocks()
    {
        assertEquals(0, DailyProgressPolicy.clampTarget(0, 35_000));
        assertEquals(35_000, DailyProgressPolicy.clampTarget(1, 35_000));
        assertEquals(100_000, DailyProgressPolicy.clampTarget(100_000, 35_000));
        assertEquals(1_000_000, DailyProgressPolicy.clampTarget(Long.MAX_VALUE, 35_000));
        var previous = DailyProgressPolicy.evaluate(80_000, 80_000, "23-07-2026", NOW, NOW);
        var sameDay = DailyProgressPolicy.evaluate(previous.blocks() + 20_000, previous.progress() + 20_000,
                previous.periodKey(), previous.lastResetAtMs(), NOW + 3_600_000);
        assertEquals(100_000, sameDay.blocks());
        assertEquals(100_000, sameDay.progress());
        assertFalse(sameDay.reset());
    }

    @Test
    void currentPeriodPreservesProgress()
    {
        DailyProgressPolicy.Result result = DailyProgressPolicy.evaluate(12_000L, 12_000L, "23-07-2026", NOW, NOW);

        assertEquals(12_000L, result.blocks());
        assertEquals(12_000L, result.progress());
        assertFalse(result.reset());
    }

    @Test
    void futureResetTimestampIsRepairedWithoutResettingProgress()
    {
        DailyProgressPolicy.Result result = DailyProgressPolicy.evaluate(
                12_000L,
                12_000L,
                "23-07-2026",
                NOW + 60_000L,
                NOW);

        assertEquals(12_000L, result.blocks());
        assertEquals(12_000L, result.progress());
        assertEquals(PeriodKeys.currentDailyStartMs(NOW), result.lastResetAtMs());
        assertFalse(result.reset());
        assertTrue(result.changed());
    }

    @Test
    void olderPeriodResetsExactlyOnce()
    {
        DailyProgressPolicy.Result first = DailyProgressPolicy.evaluate(12_000L, 12_000L, "22-07-2026", NOW - 1L, NOW);
        DailyProgressPolicy.Result second = DailyProgressPolicy.evaluate(
                first.blocks(),
                first.progress(),
                first.periodKey(),
                first.lastResetAtMs(),
                NOW);

        assertTrue(first.reset());
        assertEquals(0L, first.blocks());
        assertEquals(0L, first.progress());
        assertFalse(second.reset());
    }

    @Test
    void malformedAndFutureKeysRepairWithoutDataLoss()
    {
        DailyProgressPolicy.Result malformed = DailyProgressPolicy.evaluate(8_000L, 7_500L, "broken", 0L, NOW);
        DailyProgressPolicy.Result future = DailyProgressPolicy.evaluate(8_000L, 7_500L, "24-07-2026", NOW + 5_000L, NOW);

        assertEquals(8_000L, malformed.blocks());
        assertEquals(7_500L, malformed.progress());
        assertFalse(malformed.reset());
        assertEquals(8_000L, future.blocks());
        assertEquals(7_500L, future.progress());
        assertFalse(future.reset());
        assertEquals("23-07-2026", future.periodKey());
    }
}
