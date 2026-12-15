package com.mmm.hud;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class HudPositionsTest {
    @TempDir Path dir;

    @Test void splitsResizesClampsAndRejoinsPerAccount() throws IOException {
        HudPositions rows = new HudPositions();
        Path first = dir.getFileSystem().getPath("one.json");
        rows.load(dir, first);
        rows.toggle("MAIN");
        assertFalse(rows.free("MAIN"));
        rows.toggle("IGT");
        rows.resize("IGT", 8);
        rows.move("IGT", 320, 200, 500, -5, rows.bounds("IGT", 320, 200, 50, 10));
        rows.save();
        rows.load(dir, first.resolveSibling("two.json"));
        assertFalse(rows.free("IGT"));
        rows.load(dir, first);
        assertEquals(3f, rows.scale("IGT"));
        assertArrayEquals(new int[]{170, 0, 320, 30}, rows.bounds("IGT", 320, 200, 50, 10));
        assertArrayEquals(new int[]{340, 0, 490, 30}, rows.bounds("IGT", 640, 400, 50, 10));
        rows.toggle("IGT");
        rows.save();
        rows.load(dir, first);
        assertFalse(rows.free("IGT"));
    }
}
