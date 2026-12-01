package com.mmm.tracker;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FastLeftClickPolicyTest {
    @Test void matchesTheHeldItemGate() {
        assertFalse(FastLeftClickPolicy.skipsBreak(false, true, true, true, true));
        assertFalse(FastLeftClickPolicy.skipsBreak(true, false, true, true, false));
        assertTrue(FastLeftClickPolicy.skipsBreak(true, false, true, true, true));
        assertTrue(FastLeftClickPolicy.skipsBreak(true, false, true, false, false));
        assertTrue(FastLeftClickPolicy.skipsBreak(true, false, false, false, false));
        assertTrue(FastLeftClickPolicy.skipsBreak(true, true, true, true, false));
    }
}
