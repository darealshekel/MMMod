package com.mmm.flight;

import com.mmm.storage.AsyncPersistence;
import java.nio.file.Path;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class FlightStoreTest {
    @TempDir Path root;

    @Test void checkpointAndShortSlotsAreAccountAndSessionBound() {
        FlightStore store = new FlightStore();
        store.record("world", -1, 50, -2, "minecraft:stone", (x,y,z) -> null);
        store.checkpoint(root, 101);
        assertTrue(AsyncPersistence.flush(Duration.ofSeconds(5)));
        store.reset();
        store.restore(root,101);
        store.record("world", 2, 60, 3, "minecraft:dirt", null);
        store.finish(root,101,false,"Test World","session");
        assertTrue(AsyncPersistence.flush(Duration.ofSeconds(5)));
        FlightStore reopened = new FlightStore();
        assertArrayEquals(new String[]{"Test World","session"},reopened.latestShort(root));
        assertEquals(2,reopened.preview(root,101,false).chunkCount());
        assertFalse(reopened.available(root.resolve("other"),101,false));
        assertFalse(reopened.available(root,102,false));
        assertFalse(java.nio.file.Files.exists(root.resolve("flights/101.flight")));
        reopened.record("world",0,1,2,"minecraft:stone",null);
        reopened.finish(root,103,true,"Test World",null);
        assertTrue(AsyncPersistence.flush(Duration.ofSeconds(5)));
        assertTrue(new FlightStore().available(root,103,false));
        assertTrue(new FlightStore().available(root,101,false));
    }

    @Test void skipAndReplayResetProgressAndCues() {
        FlightStore store = new FlightStore();
        store.record("first",0,64,0,"stone",null);
        store.record("second",0,64,0,"stone",null);
        FlightPlayback playback = new FlightPlayback(store.preview(root,1,true), state -> null);
        playback.skip();
        playback.draw(new int[128*96],128,96);
        assertEquals(4,playback.visibleStats());
        assertEquals(1f,playback.progress());
        assertEquals(-1,playback.cue());
        playback.nextDimension();
        assertFalse(playback.finished());
        assertEquals("first",playback.dimension());
        assertEquals(0,playback.visibleStats());
        assertEquals(0f,playback.progress());
    }
}
