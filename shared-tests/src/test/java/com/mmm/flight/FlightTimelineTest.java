package com.mmm.flight;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FlightTimelineTest {
    @Test void breakOrderNeverReversesAndOnlyTheFinalShotIsWide() {
        for (int steps : new int[]{2, 83, 1355, 200_000}) {
            var timeline = new FlightTimeline(steps);
            float previous = 0;
            for (int i=0; i<=1000; i++) {
                var frame = timeline.frame(FlightTimeline.REVEAL+timeline.duration*i/1000f,false);
                assertFalse(frame.wide());
                assertEquals(0f,frame.pull());
                assertTrue(frame.progress() >= previous);
                previous = frame.progress();
            }
            assertEquals(1f,previous,.00001f);
            assertEquals(1f,timeline.frame(timeline.wideStart,false).pull());
        }
    }

    @Test void theDiveSlowsDownAtTheHalfwayPoint() {
        var timeline = new FlightTimeline(1355);
        float middle = FlightTimeline.REVEAL+timeline.duration/2;
        var highlight = timeline.frame(middle,false);
        assertEquals(.5f,highlight.progress(),.0001f);
        assertEquals(1f,highlight.dive());
        assertTrue(timeline.frame(middle+.1f,false).elapsed()-highlight.elapsed()<.06f);
    }

    @Test void automaticTimelapseRestoresThenExcavatesWithTheCameraLocked() {
        var timeline = new FlightTimeline(200_000);
        assertEquals(14f,timeline.duration,.01f);
        assertEquals(5f,timeline.wideDuration,.01f);
        assertEquals(22.55f,timeline.end,.01f);
        var wipe = timeline.frame(timeline.wideStart+.3f,false);
        assertTrue(wipe.wipe()>0 && wipe.wipe()<1);
        assertTrue(wipe.elapsed()<0);
        float previous = 0;
        for (float time=timeline.wideStart;time<timeline.end;time+=1f/60) {
            var frame = timeline.frame(time,false);
            assertTrue(frame.wide());
            assertEquals(1f,frame.pull());
            assertEquals(0f,frame.dive());
            if (frame.elapsed()>=0) assertEquals(1f,frame.wipe());
            assertTrue(frame.progress()>=previous);
            previous = frame.progress();
        }
        assertEquals(1f,previous);
        assertTrue(timeline.wideDuration<timeline.duration);
    }

    @Test void skipAndManualComparisonDoNotRestartTheSecondPass() {
        for (int steps : new int[]{0,1,1355}) {
            var timeline = new FlightTimeline(steps);
            var after = timeline.frame(timeline.end,false);
            var before = timeline.frame(timeline.end,true);
            assertFalse(before.wide());
            assertFalse(after.wide());
            assertEquals(1f,after.pull());
            assertEquals(1f,before.pull());
            assertTrue(before.elapsed()<0);
            assertTrue(after.elapsed()>after.duration());
            if (steps<=1) assertEquals(0f,timeline.wideDuration);
        }
    }
}
