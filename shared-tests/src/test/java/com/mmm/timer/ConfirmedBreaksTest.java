package com.mmm.timer;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ConfirmedBreaksTest {
    @Test void checkingForExclusionsDoesNotRescanOrdinaryBreaks() {
        int[] checks = {0};
        var breaks = new ConfirmedBreaks<Integer, Boolean>(v -> { checks[0]++; return v; });
        Object world = new Object();
        for (int i = 0; i < 2048; i++) breaks.completed(world, i, i == 0, i);
        for (int i = 0; i < 1000; i++) {
            breaks.expire(world, 3000);
            assertTrue(breaks.hasTracked());
        }
        assertEquals(2048, checks[0]);
        breaks.completed(world, 2048, false, 3001);
        assertFalse(breaks.hasTracked()); // capacity eviction
        breaks.completed(world, 10, true, 3002);
        breaks.completed(world, 10, false, 3003);
        assertFalse(breaks.hasTracked()); // replacement
        breaks.completed(world, 11, true, 3004);
        breaks.confirm(world, 11, false, 3005);
        assertFalse(breaks.hasTracked()); // rejection
        breaks.completed(world, 12, true, 3006);
        breaks.expire(world, 33007);
        assertFalse(breaks.hasTracked());
        breaks.completed(world, 13, true, 34000);
        breaks.expire(new Object(), 34001);
        assertFalse(breaks.hasTracked());
    }

    @Test void onlyCompletedLocalBreaksCanBeConfirmedAndOnlyOnce() {
        var breaks = new ConfirmedBreaks<Integer, String>();
        Object world = new Object();
        assertNull(breaks.confirm(world, 1, true, 100));
        breaks.completed(world, 1, "stone", 20000);
        assertEquals("stone", breaks.confirm(world, 1, true, 20050));
        assertNull(breaks.confirm(world, 1, true, 20100));
    }

    @Test void rejectionAndDimensionChangesCannotCreditBlocks() {
        var breaks = new ConfirmedBreaks<Integer, String>();
        Object world = new Object();
        breaks.completed(world, 1, "stone", 100);
        assertNull(breaks.confirm(world, 1, false, 101));
        assertNull(breaks.confirm(world, 1, true, 102));
        breaks.completed(world, 1, "stone", 200);
        assertNull(breaks.confirm(new Object(), 1, true, 201));
        assertNull(breaks.confirm(world, 1, true, 202));
    }

    @Test void pendingBreaksAreBoundedAndExpired() {
        var breaks = new ConfirmedBreaks<Integer, String>();
        Object world = new Object();
        for (int i = 0; i < 10000; i++) breaks.completed(world, i, "stone", i);
        assertTrue(breaks.size() <= 2048);
        breaks.expire(world, 100000);
        assertEquals(0, breaks.size());
    }
}
