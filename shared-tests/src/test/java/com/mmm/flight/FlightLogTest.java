package com.mmm.flight;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class FlightLogTest {
    @TempDir Path directory;

    @Test void sectionsAndDimensions() {
        FlightLog log = new FlightLog();
        for (int x : new int[]{-17,-16,-1,0,15,16}) {
            for (int y : new int[]{-64,-1,0,15,16,319}) {
                log.add("overworld", x, y, -x);
                log.add("overworld", x, y, -x);
            }
        }
        log.add("nether",-16,-64,16);
        var region = log.regions.get("overworld");
        assertEquals(36,region.count);
        assertEquals(1,log.regions.get("nether").count);
        assertTrue(region.contains(-16,-64,16));
        assertFalse(region.contains(-16,-63,16));
        assertEquals(region.chunks.size()+1,log.chunkCount());
        assertEquals("nether", log.lastDimension);
    }

    @Test void snapshotRoundTrip() throws IOException {
        FlightLog log = new FlightLog();
        var chunk = log.add("overworld",-1,47,15);
        String stair = "minecraft:stone_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]";
        short state = log.paletteIndex(stair);
        log.layer(chunk,47)[255] = state;
        chunk.water = 0x445566;
        var checkpoint = log.snapshot();
        log.add("overworld",-2,47,15);
        log.add("overworld",17,47,15);
        log.add("nether",17,47,15);
        log.paletteIndex("minecraft:dirt");
        Path file = directory.resolve("test.flight");
        checkpoint.save(file, 1);
        var copy = FlightLog.read(file, 1);
        assertEquals(1,copy.chunkCount());
        assertFalse(copy.regions.get("overworld").contains(-2,47,15));
        var saved = copy.regions.get("overworld").chunks.get(FlightLog.key(-1,15));
        assertEquals(state,saved.terrain.get(47)[255]);
        assertEquals(stair,copy.palette.get(state-1));
        assertEquals(0x445566,saved.water);
        assertEquals(state,copy.paletteIndex(stair));
        log.save(file, 1);
        assertEquals(3,FlightLog.read(file, 1).chunkCount());
        assertThrows(IOException.class, () -> FlightLog.read(file, 2));
        Files.write(file,new byte[]{1,2,3});
        assertThrows(IOException.class, () -> FlightLog.read(file, 1));
    }

    @Test void halfMillionPositions() throws IOException {
        FlightLog log = new FlightLog();
        for (int x=0;x<500;x++) for (int z=0;z<500;z++) {
            log.add("quarry",x,-16,z);
            log.add("quarry",x,-17,z);
        }
        Path file = directory.resolve("large.flight");
        log.snapshot().save(file, 123);
        FlightLog restored = FlightLog.read(file, 123);
        assertEquals(500000,restored.regions.get("quarry").count);
        var trail = restored.regions.get("quarry");
        assertEquals(500000,trail.steps);
        assertEquals(499,FlightLog.Region.x(trail.position(499999)));
        assertEquals(-17,FlightLog.Region.y(trail.position(499999)));
        assertEquals(1024,restored.chunkCount());
        assertFalse(restored.partial());
    }

    @Test void timelinePreservesTurnsRevisitsAndDimensions() throws IOException {
        var log = new FlightLog();
        log.add("a",32,-64,-31);
        log.add("b",5,255,9);
        log.add("a",-13,100,1);
        log.add("a",32,-64,-31);
        var checkpoint = log.snapshot();
        log.add("a",31,62,6);
        var file = directory.resolve("timeline.flight");
        checkpoint.save(file,77);
        var copy = FlightLog.read(file,77);
        var trail = copy.regions.get("a");
        assertEquals(2,trail.count);
        assertEquals(3,trail.steps);
        assertEquals(1,copy.regions.get("b").steps);
        assertEquals(-31,FlightLog.Region.z(trail.position(0)));
        assertEquals(-13,FlightLog.Region.x(trail.position(1)));
        assertEquals(trail.position(0),trail.position(2));
        copy.add("a",2,3,4);
        assertEquals(4,trail.steps);
    }

    @Test void legacyFlightDisplaysFootprintWithoutInventingAnOrder() throws IOException {
        var file = directory.resolve("previous.flight");
        try (var data = new java.io.DataOutputStream(new java.util.zip.GZIPOutputStream(Files.newOutputStream(file)))) {
            data.writeInt(0x4d4d4602);
            data.writeLong(42);
            data.writeBoolean(false);
            data.writeUTF("world");
            data.writeInt(0);
            data.writeInt(1);
            data.writeUTF("world");
            // Focus, one chunk at 0,0 with no terrain, one section containing two positions.
            for (int n : new int[]{0,0,0, 1, 0,0, 0,0,0, 0, 1,0,1}) data.writeInt(n);
            data.writeByte(3);
        }
        var r = FlightLog.read(file,42).regions.get("world");
        assertEquals(2,r.count);
        assertEquals(0,r.steps);
        assertTrue(r.contains(1,0,0));
    }
}
