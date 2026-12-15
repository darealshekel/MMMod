package com.mmm.feature;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class MiningSwingTest {
    @Test void shortBreakGapsDoNotRestartAnUnfinishedStroke() {
        Object item = new Object();
        for (int speed = -10; speed >= -19; speed--) {
            MiningSwing clock = new MiningSwing();
            for (int tick = 0; tick < 12; tick++) {
                if (tick % 3 != 1) clock.mine(1, item, tick, 6, speed);
                double expected = (tick + 0.5) * (20 + speed) / 120;
                assertEquals(expected, clock.progress(1, item, tick, 0.5f, 0, speed), 0.00001,
                        "offset " + speed + " tick " + tick);
            }
        }
    }

    @Test void repeatedBurstsFinishCyclesAndRestartAfterRealIdle() {
        MiningSwing clock = new MiningSwing();
        Object item = new Object();
        for (int tick = 0; tick < 240; tick++) {
            if (tick % 2 == 0) clock.mine(1, item, tick, 4, -15);
            assertEquals((tick % 16) / 16f, clock.progress(1, item, tick, 0, 0, -15));
        }
        clock.mine(1, item, 245, 4, -15);
        assertEquals(0f, clock.progress(1, item, 245, 0, 0.5f, -15));
        clock.mine(1, item, 247, 4, -20);
        assertEquals(0f, clock.progress(1, item, 249, 0, 0.5f, -20));
    }

    @Test void continuousMiningUsesSignedSpeedAndVanillaAtZero() {
        MiningSwing clock = new MiningSwing();
        Object item = new Object();
        for (int speed = -20; speed <= 20; speed++) {
            for (int age = 0; age < 40; age++) {
                clock.mine(1, item, age, 6, speed);
                double expected = speed == 0 ? 0.25 : ((age + 0.5) * (20 + speed) / 120) % 1;
                assertEquals(expected, clock.progress(1, item, age, 0.5f, 0.25f, speed), 0.00001);
            }
        }
    }

    @Test void slowStrokeFinishesAndToolOrPlayerChangesRestoreVanilla() {
        MiningSwing clock = new MiningSwing();
        Object item = new Object();
        clock.mine(1, item, 100, 6, -10);
        assertEquals(0.75f, clock.progress(1, item, 109, 0, 0, -10));
        assertEquals(0f, clock.progress(1, item, 112, 0, 0, -10));
        clock.mine(1, item, 120, 6, 20);
        assertEquals(0f, clock.progress(1, item, 123, 0, 0.5f, 20));
        assertEquals(0.5f, clock.progress(1, new Object(), 124, 0, 0.5f, 20));
        clock.mine(1, item, 125, 6, 20);
        assertEquals(0.5f, clock.progress(2, item, 126, 0, 0.5f, 20));
    }
}
