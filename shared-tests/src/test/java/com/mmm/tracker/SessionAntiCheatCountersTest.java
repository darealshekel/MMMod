package com.mmm.tracker;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SessionAntiCheatCountersTest
{
    @Test void countsFastLeftClickAndNoClickBreaksSeparately()
    {
        var counters = new SessionAntiCheatCounters();
        counters.recordBreak(true, false);   // normal manual break
        counters.recordBreak(true, true);    // FLC on: counted as FLC
        counters.recordBreak(false, true);   // FLC on without the key: still FLC, not no-click
        counters.recordBreak(false, false);  // no key, no tweak: no-click
        assertEquals(2, counters.fastLeftClickBlocks());
        assertEquals(1, counters.noClickBlocks());
    }

    @Test void measuresFastLeftClickTimeAndIgnoresLongGaps()
    {
        var counters = new SessionAntiCheatCounters();
        counters.sampleFastLeftClick(true, 0L);
        counters.sampleFastLeftClick(true, 1_000L);
        counters.sampleFastLeftClick(true, 2_000L);
        counters.sampleFastLeftClick(false, 3_000L);   // FLC was on for 0..3 s
        counters.sampleFastLeftClick(true, 60_000L);   // off period does not count
        counters.sampleFastLeftClick(true, 120_000L);  // 60 s gap (game paused) does not count
        assertEquals(3L, counters.fastLeftClickActiveSeconds());
    }

    @Test void serializesAndResets()
    {
        var counters = new SessionAntiCheatCounters();
        counters.recordBreak(false, false);
        var json = counters.toJson();
        assertEquals(1L, json.get("no_click_blocks").getAsLong());
        assertEquals(0L, json.get("fast_left_click_blocks").getAsLong());
        counters.reset();
        assertEquals(0L, counters.noClickBlocks());
    }
}
