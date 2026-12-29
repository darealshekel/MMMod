package com.mmm.flight;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Shared player for platforms without the dedicated 1.21.11 GPU pipeline. */
public final class FlightPlayback {
    private final FlightLog log;
    private final Function<String,int[]> texture;
    private final List<String> dimensions;
    private int index, stats, cue = -1;
    private FlightLog.Region region;
    private FlightRaster raster;
    private FlightTimeline timeline;
    private boolean cutaway, before, skipped, done, dirty = true;
    private long start, lastFrame;
    private float yaw, pitch, zoom = 1, progress, nextBreak;
    private String material = "minecraft:stone";

    public FlightPlayback(FlightLog log, Function<String,int[]> texture) {
        this.log = log;
        this.texture = texture;
        dimensions = new ArrayList<>(log.regions.keySet());
        if (dimensions.isEmpty()) throw new IllegalArgumentException("Empty replay");
        index = Math.max(0, dimensions.indexOf(log.lastDimension));
        replay();
    }

    public void replay() {
        region = log.regions.get(dimension());
        timeline = new FlightTimeline(region.steps);
        start = lastFrame = 0;
        skipped = before = done = false;
        progress = nextBreak = yaw = pitch = 0;
        zoom = 1;
        stats = 0;
        cue = -1;
        dirty = true;
    }

    public void nextDimension() {
        index = (index+1) % dimensions.size();
        raster = null;
        replay();
    }

    public void skip() { skipped = dirty = true; }
    public void toggleBefore() { before = !before; skip(); }
    public void toggleCutaway() { cutaway = !cutaway; raster = null; dirty = true; }
    public void drag(double dx, double dy) {
        yaw += dx * .45f;
        pitch = Math.max(-65f, Math.min(65f, pitch + (float)dy * .4f));
        dirty = true;
    }
    public void zoom(double wheel) {
        zoom = (float)Math.max(.25, Math.min(6, zoom * Math.pow(1.14, wheel)));
        dirty = true;
    }
    public boolean finished() { return done || skipped; }
    public boolean before() { return before; }
    public boolean cutaway() { return cutaway; }
    public String dimension() { return dimensions.get(index); }
    public boolean multipleDimensions() { return dimensions.size() > 1; }
    public float progress() { return progress; }
    public int visibleStats() { return stats; }
    public int cue() { int result = cue; cue = -1; return result; }
    public String material() { return material; }
    public boolean needsFrame() {
        return dirty || (!done && System.nanoTime() - lastFrame >= 33_000_000L);
    }

    public void draw(int[] argb, int width, int height) {
        if (raster == null) raster = new FlightRaster(log, region, cutaway, texture);
        lastFrame = System.nanoTime();
        if (start == 0) start = lastFrame;
        float t = skipped ? timeline.end : (lastFrame - start) * 1e-9f;
        FlightTimeline.Frame shot = timeline.frame(t,before);
        raster.draw(argb,width,height,shot,yaw,pitch,zoom);
        progress = before ? 0 : shot.progress();
        int visible = Math.min(4,(int)((t+.25f)/.9f));
        if (t >= timeline.end) {
            if (!done && !skipped) cue = 4;
            done = true;
        } else if (visible > stats) {
            cue = visible-1;
        } else if (t >= nextBreak && shot.elapsed() >= 0 && shot.elapsed() < shot.duration() && region.steps > 0) {
            long pos = region.position(Math.min(region.steps-1,(int)(progress*region.steps)));
            int x = FlightLog.Region.x(pos), z = FlightLog.Region.z(pos);
            FlightLog.Chunk chunk = region.chunks.get(FlightLog.key(x,z));
            short[] row = chunk.terrain.get(FlightLog.Region.y(pos));
            int id = row == null ? 0 : row[(x&15)+(z&15)*16];
            material = id == 0 ? "minecraft:stone" : log.palette.get(id-1);
            cue = 5;
            nextBreak = t + (shot.wide() ? .29f : .18f);
        }
        stats = visible;
        dirty = false;
    }
}
