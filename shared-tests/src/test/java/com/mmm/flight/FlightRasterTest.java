package com.mmm.flight;

import java.util.Arrays;
import java.util.function.Function;

/** Exercise the CPU renderer without starting Minecraft. */
public final class FlightRasterTest {
    private static final int W = 480, H = 270;
    private static final int RED = 0xffe03020, GREEN = 0xff30d030, BLUE = 0xff2050e0;
    private static final int[] pixels = new int[W * H];

    @org.junit.jupiter.api.Test void replayGeometry() {
        chronologyAndDepth();
        roofAndCutaway();
        texturesAndCamera();
        unorderedAndMissingTexture();
        largePit();
        sparseOverview();
        System.out.println("FlightRasterTest passed");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static int[] solid(int color) {
        int[] texture = new int[256];
        Arrays.fill(texture, color);
        return texture;
    }

    private static int[] texture(String state) {
        if ("red".equals(state)) return solid(RED);
        if ("green".equals(state)) return solid(GREEN);
        if ("blue".equals(state)) return solid(BLUE);
        throw new AssertionError("Unexpected palette entry " + state);
    }

    private static void block(FlightLog log, int x, int y, int z, String state) {
        FlightLog.Chunk c = log.add("world", x, y, z);
        log.layer(c, y)[(x & 15) + (z & 15) * 16] = log.paletteIndex(state);
    }

    private static FlightTimeline.Frame wide(float time, float wipe) {
        return new FlightTimeline.Frame(time, 4, 1, 0, wipe, true);
    }

    private static void overhead(FlightRaster raster, float time) {
        raster.draw(pixels, W, H, wide(time, 1), 0, 60, 1);
    }

    private static int count(int color) {
        int count = 0;
        for (int pixel : pixels) if (pixel == color) count++;
        return count;
    }

    private static void chronologyAndDepth() {
        FlightLog log = new FlightLog();
        block(log, -16, 1, -1, "red");
        block(log, -16, 0, -1, "green");
        block(log, -16, 1, -1, "red");
        block(log, -1, 0, -1, "blue");
        FlightRaster raster = new FlightRaster(log, log.regions.get("world"), false, FlightRasterTest::texture);
        overhead(raster, -1);
        check(count(RED) > 0 && count(GREEN) == 0 && count(BLUE) > 0, "original surface");
        int[] before = pixels.clone();
        overhead(raster, .5f);
        check(count(RED) == 0 && count(GREEN) > 0 && count(BLUE) > 0, "first break reveals next layer");
        overhead(raster, 2);
        check(count(RED) + count(GREEN) == 0 && count(BLUE) > 0, "duplicate does not restore a block");
        overhead(raster, 5);
        check(count(BLUE) == 0, "last block removed");
        int[] after = pixels.clone();
        raster.draw(pixels, W, H, wide(-1, .5f), 0, 60, 1);
        for (int i = 0; i < pixels.length; i++) {
            check(pixels[i] == (i % W < W / 2 ? before[i] : after[i]), "wipe clips original blocks");
        }
        overhead(raster, -1);
        check(Arrays.equals(pixels, before), "backwards seek");
        overhead(raster, 3.995f);
        check(count(BLUE) == 0 && !Arrays.equals(pixels, after), "last block flashes before removal");
        overhead(raster, 4);
        check(!Arrays.equals(pixels, after), "depth-tested trail remains briefly");
    }

    private static void roofAndCutaway() {
        FlightLog log = new FlightLog();
        block(log, 8, -4, 8, "red");
        FlightLog.Region r = log.regions.get("world");
        FlightLog.Chunk c = r.chunks.get(FlightLog.key(8, 8));
        Arrays.fill(log.layer(c, -5), log.paletteIndex("green"));
        Arrays.fill(log.layer(c, -2), log.paletteIndex("blue"));
        FlightRaster full = new FlightRaster(log, r, false, FlightRasterTest::texture);
        overhead(full, -1);
        int[] roof = pixels.clone();
        check(count(BLUE) > 0 && count(RED) == 0, "roof occludes original");
        overhead(full, 0);
        check(Arrays.equals(roof, pixels), "no trail through roof");
        FlightRaster cut = new FlightRaster(log, r, true, FlightRasterTest::texture);
        overhead(cut, -1);
        check(count(BLUE) == 0 && count(RED) > 0, "cutaway removes roof across rim");
        overhead(cut, 5);
        check(count(RED) == 0 && count(GREEN) > 0, "recorded floor survives");
    }

    private static void texturesAndCamera() {
        FlightLog log = new FlightLog();
        String state = "minecraft:oak_log[axis=x]";
        for (int x = 0; x < 80; x++) block(log, 29000000 + x, 12, -29000000, state);
        Thread owner = Thread.currentThread();
        int[] calls = {0};
        Function<String, int[]> provider = key -> {
            check(Thread.currentThread() == owner && state.equals(key), "resolve original state on caller");
            calls[0]++;
            int[] result = solid(RED);
            Arrays.fill(result, 0, 128, GREEN);
            return result;
        };
        FlightLog.Region r = log.regions.get("world");
        FlightRaster raster = new FlightRaster(log, r, false, provider);
        FlightTimeline timeline = new FlightTimeline(r.steps);
        FlightTimeline.Frame before = timeline.frame(timeline.end, true);
        raster.draw(pixels, W, H, before, 0, 0, 1);
        int normal = count(GREEN) + count(RED);
        check(count(GREEN) > 0 && count(RED) > 0, "both texture halves");
        check(count(0xffb9271a) > 0, "shaded side");
        int[] fixed = pixels.clone();
        raster.draw(pixels, W, H, before, 90, -15, 1);
        check(!Arrays.equals(fixed, pixels), "drag rotates view");
        raster.draw(pixels, W, H, before, 0, 0, 2);
        check(count(GREEN) + count(RED) > normal, "zoom magnifies blocks");
        raster.draw(pixels, W, H, timeline.frame(.7f, false), 0, 0, 1);
        check(!Arrays.equals(fixed, pixels) && count(RED) > 0, "follow shot");
        check(calls[0] == 1, "no per-frame texture lookup");
    }

    private static void unorderedAndMissingTexture() {
        FlightLog log = new FlightLog();
        block(log, 0, 2048, 0, "unknown");
        FlightLog.Region r = log.regions.get("world");
        FlightRaster raster = new FlightRaster(log, r, true, state -> null);
        FlightTimeline timeline = new FlightTimeline(r.steps);
        raster.draw(pixels, W, H, timeline.frame(timeline.end, true), 0, 0, 1);
        int[] before = pixels.clone();
        raster.draw(pixels, W, H, timeline.frame(timeline.end, false), 0, 0, 1);
        check(!Arrays.equals(before, pixels), "unordered before/after with missing sprite");
    }

    private static void largePit() {
        FlightLog log = new FlightLog();
        short stone = log.paletteIndex("blue"), floor = log.paletteIndex("green");
        for (int y = 28; y >= 24; y--) {
            for (int z = 0; z < 200; z++) {
                for (int i = 0; i < 200; i++) {
                    int x = (z & 1) == 0 ? i : 199 - i;
                    FlightLog.Chunk c = log.add("world", x, y, z);
                    if (c.terrain.isEmpty()) {
                        for (int level = 19; level <= 28; level++) {
                            Arrays.fill(log.layer(c, level), level < 24 ? floor : stone);
                        }
                    }
                }
            }
        }
        FlightLog.Region r = log.regions.get("world");
        FlightTimeline timeline = new FlightTimeline(r.steps);
        long start = System.nanoTime();
        FlightRaster raster = new FlightRaster(log, r, true, FlightRasterTest::texture);
        long built = System.nanoTime();
        overhead(raster, -1);
        int original = count(BLUE);
        overhead(raster, 2);
        // A small number of pixels are covered by the active flash and trail.
        check(count(BLUE) > original * .95 && count(GREEN) == 0, "intermediate layers retained at 200k");
        overhead(raster, 5);
        check(count(GREEN) > original * .9 && count(BLUE) < original / 5, "wide view of excavated pit");
        for (int i = 0; i < 16; i++) {
            raster.draw(pixels, W, H, timeline.frame(timeline.duration * i / 16, false), 0, 0, 1);
            check(count(BLUE) + count(GREEN) > 1000, "pit in frame");
        }
        System.out.println("200k pit: build " + (built - start) / 1000000 + " ms, 19 draws with checks "
                + (System.nanoTime() - built) / 1000000 + " ms");
    }

    private static void sparseOverview() {
        FlightLog log = new FlightLog();
        for (int x = 0; x < 32; x++) {
            for (int z = 0; z < 32; z++) {
                block(log, x * 16, 0, z * 16, "red");
                FlightLog.Chunk c = log.regions.get("world").chunks.get(FlightLog.key(x * 16, z * 16));
                for (int y = -8; y < 0; y++) Arrays.fill(log.layer(c, y), log.paletteIndex("green"));
            }
        }
        FlightRaster raster = new FlightRaster(log, log.regions.get("world"), false, FlightRasterTest::texture);
        overhead(raster, -1);
        check(count(RED) > 0 && count(GREEN) > 30000, "bounded overview covers distant chunks");
        overhead(raster, 5);
        check(count(RED) == 0, "overview removes original blocks");
    }
}
