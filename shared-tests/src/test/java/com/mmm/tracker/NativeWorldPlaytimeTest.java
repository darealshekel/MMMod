package com.mmm.tracker;

import com.mmm.config.PlaytimeFormat;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NativeWorldPlaytimeTest {
    @Test void waitsForANativeBaselineAndNeverInheritsAnotherConnection() {
        NativeWorldPlaytime clock = new NativeWorldPlaytime();
        NativeWorldPlaytime.Source first = () -> clock;
        var format = PlaytimeFormat.HOURS_MINUTES_SECONDS;
        clock.observe(null, 0);
        assertEquals("World Playtime: Unavailable", NativeWorldPlaytime.label(first, format));
        clock.observe(72_000, 0);
        NativeWorldPlaytime.tick(first, true, 1);
        NativeWorldPlaytime.tick(first, true, 1_000_000_001L);
        clock.observe(72_000, 1_100_000_000L);
        assertEquals("World Playtime: 1h 00m 01s", NativeWorldPlaytime.label(first, format));
        NativeWorldPlaytime.Source next = NativeWorldPlaytime::new;
        assertEquals("World Playtime: Unavailable", NativeWorldPlaytime.label(next, format));
    }
}
