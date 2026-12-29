package com.mmm.flight;

import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import static java.lang.Math.*;

/** Detached orthographic renderer. Resolve the palette on the client thread; draw needs no game APIs. */
public final class FlightRaster {
    private static final int MAX_LAYERS = 8192, MAX_FACES = 800000, MAX_CELLS = 64000;
    private static final int LAND = Integer.MAX_VALUE;
    private static final int TOP = 0, WEST = 1, EAST = 2, NORTH = 3, SOUTH = 4;
    private static final int[] AIR = new int[256];

    private final Tile[] tiles;
    private final int[][] textures;
    private final int steps;
    private final float density;
    private final float[] route;
    private final long[] trail;
    private final double ox, oy, oz;
    private final Plane[] planes = {new Plane(), new Plane(), new Plane(), new Plane(), new Plane()};
    private float[] depth = new float[480 * 270];
    private float scale, co, si, up, forward, focusX, focusY, focusZ;
    private int width, height;

    public FlightRaster(FlightLog log, FlightLog.Region region, boolean cutaway, Function<String, int[]> texture) {
        steps = region.steps;
        density = clamp((steps - 1600) / 50000f);
        ox = region.lastX;
        oy = region.lastY;
        oz = region.lastZ;
        route = smoothRoute(region);
        trail = new long[min(8192, steps)];
        for (int i = 0; i < trail.length; i++) trail[i] = region.position(trailStep(i));

        textures = new int[log.palette.size() + 1][];
        int cached = 0;
        for (int i = 1; i < textures.length; i++) {
            String state = log.palette.get(i - 1);
            int[] pixels = texture == null || cached >= 1024 ? null : texture.apply(state);
            if (pixels != null && pixels.length == 256) {
                textures[i] = pixels.clone();
                cached++;
            } else {
                int grey = 104 + (state.hashCode() & 47);
                textures[i] = new int[]{0xff000000 | grey * 0x010101};
            }
        }

        tiles = new Tile[region.chunks.size()];
        Map<Long, Tile> map = new HashMap<>();
        int n = 0, layers = 0;
        for (FlightLog.Chunk c : region.chunks.values()) {
            Tile tile = new Tile(c.x, c.z);
            tiles[n++] = tile;
            map.put(FlightLog.key(c.x, c.z), tile);
            layers += c.terrain.size();
        }
        if (layers > MAX_LAYERS || !build(region, map, cutaway)) overview(region, map, cutaway);
        for (Tile tile : tiles) tile.times = null;
    }

    private static final class Tile {
        final int x, z;
        Map<Integer, int[]> times;
        int[] faces = new int[0];
        int size, bottom = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
        int[] arrivals;

        Tile(int x, int z) {
            this.x = x;
            this.z = z;
        }

        // Four ints per face: height, packed material/direction/column, and a half-open
        // interval of break counts. The final terrain must also stand alone during the wipe.
        void face(int y, int column, int id, int side, int adjacent, int end, int span) {
            if (adjacent >= end) return;
            if (size == faces.length) faces = Arrays.copyOf(faces, max(32, size * 2));
            faces[size++] = y;
            faces[size++] = id << 16 | span << 11 | side << 8 | column;
            faces[size++] = end == LAND ? 0 : adjacent;
            faces[size++] = end;
            bottom = min(bottom, y + 1 - span);
            top = max(top, y + 1);
        }
    }

    private static int[] ceilings(FlightLog.Chunk chunk) {
        int[] tops = new int[256];
        Arrays.fill(tops, Integer.MIN_VALUE);
        for (Map.Entry<Integer, BitSet> section : chunk.sections.entrySet()) {
            BitSet bits = section.getValue();
            for (int i = bits.nextSetBit(0); i >= 0; i = bits.nextSetBit(i + 1)) {
                tops[i & 255] = max(tops[i & 255], section.getKey() * 16 + (i >> 8));
            }
        }
        int[] sorted = tops.clone();
        Arrays.sort(sorted);
        int first = 0;
        while (first < 255 && sorted[first] == Integer.MIN_VALUE) first++;
        int rim = sorted[(first + 255) / 2];
        for (int i = 0; i < 256; i++) if (tops[i] == Integer.MIN_VALUE) tops[i] = rim;
        return tops;
    }

    private static int[] row(Tile tile, int y) {
        return tile == null ? AIR : tile.times.getOrDefault(y, AIR);
    }

    private boolean build(FlightLog.Region region, Map<Long, Tile> map, boolean cutaway) {
        for (FlightLog.Chunk c : region.chunks.values()) {
            Tile tile = map.get(FlightLog.key(c.x, c.z));
            tile.times = new HashMap<>();
            int[] ceiling = cutaway ? ceilings(c) : null;
            for (Map.Entry<Integer, short[]> layer : c.terrain.entrySet()) {
                int y = layer.getKey();
                int[] times = new int[256];
                BitSet bits = c.sections.get(y >> 4);
                for (int i = 0; i < 256; i++) {
                    if (layer.getValue()[i] == 0 || (cutaway && y > ceiling[i])) continue;
                    times[i] = bits != null && bits.get((y & 15) * 256 + i) ? 1 : LAND;
                }
                tile.times.put(y, times);
            }
        }
        // Walk backwards so repeated breaks remove the original block exactly once.
        for (int i = steps - 1; i >= 0; i--) {
            long p = region.position(i);
            int x = FlightLog.Region.x(p), z = FlightLog.Region.z(p);
            int[] times = row(map.get(FlightLog.key(x, z)), FlightLog.Region.y(p));
            int col = (z & 15) * 16 + (x & 15);
            if (times[col] != 0) times[col] = i + 1;
        }

        int remaining = MAX_FACES;
        for (FlightLog.Chunk c : region.chunks.values()) {
            Tile tile = map.get(FlightLog.key(c.x, c.z));
            Tile west = map.get(FlightLog.key(c.x - 16, c.z)), east = map.get(FlightLog.key(c.x + 16, c.z));
            Tile north = map.get(FlightLog.key(c.x, c.z - 16)), south = map.get(FlightLog.key(c.x, c.z + 16));
            for (Map.Entry<Integer, short[]> layer : c.terrain.entrySet()) {
                int y = layer.getKey();
                int[] times = row(tile, y), above = row(tile, y + 1);
                int[] w = row(west, y), e = row(east, y), n = row(north, y), s = row(south, y);
                for (int i = 0; i < 256; i++) {
                    int end = times[i];
                    if (end == 0) continue;
                    int id = layer.getValue()[i];
                    tile.face(y, i, id, TOP, above[i], end, 1);
                    tile.face(y, i, id, WEST, (i & 15) == 0 ? w[i + 15] : times[i - 1], end, 1);
                    tile.face(y, i, id, EAST, (i & 15) == 15 ? e[i - 15] : times[i + 1], end, 1);
                    tile.face(y, i, id, NORTH, i < 16 ? n[i + 240] : times[i - 16], end, 1);
                    tile.face(y, i, id, SOUTH, i >= 240 ? s[i - 240] : times[i + 16], end, 1);
                }
                if (tile.size / 4 > remaining) return false;
            }
            remaining -= tile.size / 4;
        }
        return true;
    }

    // Oversized logs: one real surface and one original block per map cell. Do not
    // expand a sampled break to cover land that was never mined.
    private void overview(FlightLog.Region region, Map<Long, Tile> map, boolean cutaway) {
        int span = 1;
        while (span < 16 && tiles.length * 256 / (span * span) > MAX_CELLS) span *= 2;
        int cells = 256 / (span * span);
        for (Tile tile : tiles) {
            tile.times = null;
            tile.size = 0;
            tile.faces = new int[cells * 40];
            tile.top = Integer.MIN_VALUE;
            tile.bottom = Integer.MAX_VALUE;
            tile.arrivals = new int[cells];
        }
        for (int i = steps - 1; i >= 0; i--) {
            long p = region.position(i);
            int x = FlightLog.Region.x(p), z = FlightLog.Region.z(p);
            Tile tile = map.get(FlightLog.key(x, z));
            tile.arrivals[(x & 15) / span + (z & 15) / span * (16 / span)] = i + 1;
        }
        boolean[] found = new boolean[cells * 2];
        for (FlightLog.Chunk c : region.chunks.values()) {
            Tile tile = map.get(FlightLog.key(c.x, c.z));
            int[] ceiling = cutaway ? ceilings(c) : null;
            Arrays.fill(found, false);
            for (Map.Entry<Integer, short[]> layer : c.terrain.descendingMap().entrySet()) {
                int y = layer.getKey();
                BitSet bits = c.sections.get(y >> 4);
                for (int i = 0; i < 256; i++) {
                    int id = layer.getValue()[i];
                    if (id == 0 || (cutaway && y > ceiling[i])) continue;
                    boolean mined = bits != null && bits.get((y & 15) * 256 + i);
                    int x = (i & 15) / span, z = (i >> 4) / span;
                    int cell = z * (16 / span) + x;
                    int slot = mined ? cell + cells : cell;
                    if (found[slot]) continue;
                    found[slot] = true;
                    int end = mined ? max(1, tile.arrivals[cell]) : LAND;
                    for (int side = TOP; side <= SOUTH; side++) {
                        tile.face(y, mined ? i : (x + z * 16) * span, id, side, 0, end, mined ? 1 : span);
                    }
                }
            }
            tile.arrivals = null;
        }
    }

    private static float clamp(float value) {
        return max(0, min(value, 1));
    }

    private static float ease(float value) {
        float t = clamp(value);
        return t * t * (3 - 2 * t);
    }

    private int trailStep(int i) {
        return (int) ((long) i * (steps - 1) / max(1, trail.length - 1));
    }

    // Smooth in break order, not spatial order. Bin long sessions before applying
    // a triangular filter, so fast reversals across rows don't shake the camera.
    private float[] smoothRoute(FlightLog.Region region) {
        int count = max(1, min(1024, steps));
        float[] bins = new float[count * 3], result = new float[count * 3];
        for (int i = 0; i < count; i++) {
            int from = (int) ((long) i * steps / count), to = (int) ((long) (i + 1) * steps / count);
            double x = 0, y = 0, z = 0;
            for (int j = from; j < to; j++) {
                long p = region.position(j);
                x += FlightLog.Region.x(p) - ox;
                y += FlightLog.Region.y(p) - oy;
                z += FlightLog.Region.z(p) - oz;
            }
            int length = max(1, to - from);
            bins[3 * i] = (float) (x / length + .5);
            bins[3 * i + 1] = (float) (y / length + .5);
            bins[3 * i + 2] = (float) (z / length + .5);
        }
        int radius = count / 42;
        for (int i = 0; i < count; i++) {
            int sum = 0;
            for (int j = max(0, i - radius); j <= min(count - 1, i + radius); j++) {
                int weight = radius + 1 - abs(j - i);
                for (int k = 0; k < 3; k++) result[3 * i + k] += weight * bins[3 * j + k];
                sum += weight;
            }
            for (int k = 0; k < 3; k++) result[3 * i + k] /= sum;
        }
        return result;
    }

    private float follow(float progress, int axis) {
        float index = clamp(progress) * (route.length / 3 - 1);
        int i = 3 * (int) index + axis;
        return route[i] + (route[min(route.length - 3 + axis, i + 3)] - route[i]) * (index - (int) index);
    }

    private void camera(FlightTimeline.Frame frame, float yaw, float pitch, float zoom) {
        float t = frame.pull(), progress = frame.progress();
        float launch = ease(1 - frame.elapsed() / 1.15f);
        float dx = follow(progress + .09f, 0) - follow(progress - .09f, 0);
        float dz = follow(progress + .09f, 2) - follow(progress - .09f, 2);
        double heading = (.78 * dx + .69 * dz) * (1 - density) / (12 + hypot(dx, dz));
        double azimuth = -.34 + toRadians(yaw) + (1 - t) * (heading - .38 + .48 * launch);
        double elevation = 1.02 + toRadians(pitch) + (1 - t) * (.30 * launch - .16 - .32 * frame.dive());
        elevation = max(.10, min(PI / 2, elevation));
        co = (float) cos(azimuth);
        si = (float) sin(azimuth);
        up = (float) cos(elevation);
        forward = (float) sin(elevation);

        // Fit projected occupied chunks rather than the empty corners of a world bounding box.
        float left = Float.POSITIVE_INFINITY, right = -left, low = left, high = -left;
        float half = 8 * (abs(co) + abs(si));
        for (Tile tile : tiles) {
            if (tile.size == 0) continue;
            float x = (float) (tile.x - ox + 8), z = (float) (tile.z - oz + 8);
            float u = co * x + si * z, v = forward * (si * x - co * z);
            left = min(left, u - half);
            right = max(right, u + half);
            low = min(low, v - half * forward + up * (float) (tile.bottom - oy));
            high = max(high, v + half * forward + up * (float) (tile.top - oy));
        }
        if (left > right) {
            left = low = -8;
            right = high = 8;
        }
        float fit = min(width * .94f / (right - left), height * .88f / (high - low));
        float close = min(width / 28f, height / 22f) * (1 + (.48f - .22f * density) * frame.dive())
                / ((1 + 1.35f * launch) * (1 + 3.4f * density));
        scale = max(.05f, zoom) * fit * (float) pow(max(1, close / fit), 1 - t);
        float x = follow(progress, 0), y = follow(progress, 1), z = follow(progress, 2);
        focusX = (1 - t) * (co * x + si * z) + t * (left + right) * .5f;
        focusY = (1 - t) * (forward * (si * x - co * z) + up * y) + t * (low + high) * .5f;
        focusZ = (1 - t) * (up * (co * z - si * x) + forward * y);

        // Projected world axes: screen right, screen down, depth toward camera.
        planes[TOP].set(co, -si * forward, -si * up, si, co * forward, co * up, scale, 256);
        planes[si > 0 ? WEST : EAST].set(si, co * forward, co * up, 0, up, -forward, scale, 169);
        planes[co > 0 ? SOUTH : NORTH].set(co, -si * forward, -si * up, 0, up, -forward, scale, 212);
    }

    // All parallel faces share the inverse screen-to-texture transform. A pixel's
    // local UV gives its exact depth, even where two blocks overlap in projection.
    private static final class Plane {
        float ux, uy, vx, vy, du, dv, halfX, halfY;
        int light;
        boolean visible;

        void set(float ax, float ay, float az, float bx, float by, float bz, float scale, int light) {
            float det = ax * by - ay * bx;
            visible = abs(det) > .00001f;
            if (!visible) return;
            float inv = 1 / (det * scale);
            ux = by * inv;
            uy = -bx * inv;
            vx = -ay * inv;
            vy = ax * inv;
            du = az;
            dv = bz;
            halfX = .5f * scale * (abs(ax) + abs(bx));
            halfY = .5f * scale * (abs(ay) + abs(by));
            this.light = light;
        }
    }

    /** Yaw and pitch are drag offsets in degrees. The caller owns the output buffer. */
    public void draw(int[] argb, int width, int height, FlightTimeline.Frame frame,
                     float yaw, float pitch, float zoom) {
        if (width <= 0 || height <= 0 || width > argb.length / height) return;
        this.width = width;
        this.height = height;
        if (depth.length < width * height) depth = new float[width * height];
        Arrays.fill(depth, 0, width * height, Float.NEGATIVE_INFINITY);
        for (int y = 0; y < height; y++) {
            int color = 0xff0c0b11 + (21 * y / height << 16) + (9 * y / height) * 257;
            Arrays.fill(argb, y * width, y * width + width, color);
        }
        camera(frame, yaw, pitch, zoom);
        int reveal = round(width * frame.wipe());
        float elapsed = frame.elapsed(), duration = frame.duration();
        int broken = elapsed < 0 ? 0 : elapsed >= duration ? max(1, steps)
                : 1 + (int) (frame.progress() * (steps - 1));
        float flash = max(.002f, min(.052f, 10 * duration / max(1, steps)));
        int xSide = si > 0 ? WEST : EAST, zSide = co > 0 ? SOUTH : NORTH;
        for (Tile tile : tiles) {
            float baseX = (float) (tile.x - ox), baseZ = (float) (tile.z - oz);
            float mid = co * (baseX + 8) + si * (baseZ + 8) - focusX;
            if ((abs(mid) - 8 * (abs(co) + abs(si))) * scale > width * .5f) continue;
            int[] faces = tile.faces;
            for (int i = 0; i < tile.size; i += 4) {
                int end = faces[i + 3];
                if (broken >= end || broken < faces[i + 2] || (end != LAND && reveal == 0)) continue;
                int packed = faces[i + 1], side = (packed >> 8) & 7;
                if (side != TOP && side != xSide && side != zSide) continue;
                Plane plane = planes[side];
                if (!plane.visible) continue;
                int span = packed >> 11 & 31;
                float half = span * .5f;
                float x = baseX + (packed & 15) + half;
                float z = baseZ + (packed >> 4 & 15) + half;
                float y = (float) (faces[i] - oy + 1) - half;
                if (side == TOP) y += half;
                else if (side == xSide) x += side == WEST ? -half : half;
                else z += side == NORTH ? -half : half;
                float along = co * z - si * x;
                float sx = width * .5f + scale * (co * x + si * z - focusX);
                float sy = height * .5f + scale * (forward * along - up * y + focusY);
                float d = up * along + forward * y - focusZ;
                float heat = 0;
                if (end != LAND && elapsed >= 0) {
                    float until = duration * ((end - 1f) / max(1, steps - 1)) - elapsed;
                    if (until < flash) heat = ease(1 - until / flash);
                }
                face(argb, plane, sx, sy, d, span, textures[packed >>> 16], end == LAND ? width : reveal, heat);
            }
        }
        if (elapsed >= 0 && steps > 0) drawTrail(argb, frame, reveal);
    }

    private void face(int[] argb, Plane p, float sx, float sy, float d, int span, int[] texture, int clip, float heat) {
        int x0 = max(0, (int) (sx - span * p.halfX)), x1 = min(clip - 1, (int) (sx + span * p.halfX));
        int y0 = max(0, (int) (sy - span * p.halfY)), y1 = min(height - 1, (int) (sy + span * p.halfY));
        if (x0 > x1 || y0 > y1) return;
        float half = .5f * span, texels = 16f / span;
        for (int y = y0; y <= y1; y++) {
            float uy = (y + .5f - sy) * p.uy, vy = (y + .5f - sy) * p.vy;
            for (int x = x0; x <= x1; x++) {
                float u = (x + .5f - sx) * p.ux + uy;
                float v = (x + .5f - sx) * p.vx + vy;
                if (abs(u) > half || abs(v) > half) continue;
                int index = y * width + x;
                float z = d + u * p.du + v * p.dv;
                if (z <= depth[index]) continue;
                int tx = min(15, (int) ((u + half) * texels)), ty = min(15, (int) ((v + half) * texels));
                int color = texture.length == 1 ? texture[0] : texture[ty * 16 + tx];
                if ((color >>> 24) < 26) continue;
                int r = (color >> 16 & 255) * p.light >> 8;
                int g = (color >> 8 & 255) * p.light >> 8;
                int b = (color & 255) * p.light >> 8;
                if (heat > 0) {
                    r = min(255, (int) (r + heat * (138 + .22f * r)));
                    g = min(255, (int) (g + heat * 79));
                    b = (int) (b + heat * (18 - .28f * b));
                }
                depth[index] = z;
                argb[index] = 0xff000000 | r << 16 | g << 8 | b;
            }
        }
    }

    private void drawTrail(int[] argb, FlightTimeline.Frame frame, int clip) {
        float tail = (frame.wide() ? .17f : .85f) * (1 - .5f * density);
        if (frame.elapsed() >= frame.duration() + tail) return;
        for (int i = 0; i < trail.length; i++) {
            float age = frame.elapsed() - frame.duration() * (trailStep(i) / (float) max(1, steps - 1));
            if (age < 0 || age >= tail) continue;
            long pos = trail[i];
            float x = (float) (FlightLog.Region.x(pos) - ox + .5);
            float y = (float) (FlightLog.Region.y(pos) - oy + .65);
            float z = (float) (FlightLog.Region.z(pos) - oz + .5);
            float along = co * z - si * x;
            float sx = width * .5f + scale * (co * x + si * z - focusX);
            float sy = height * .5f + scale * (forward * along - up * y + focusY);
            float d = up * along + forward * y - focusZ;
            float strength = 1 - ease(age / tail), head = 1 - ease(age / .035f);
            float radius = (1.6f * strength + 2.3f * head) * (1 - .60f * density);
            int color = 0xffff0000 | (int) (59 + 137 * strength + 55 * head) << 8 | (int) (8 + 40 * strength + 160 * head);
            for (int py = max(0, (int) (sy - radius)); py < height && py <= sy + radius; py++) {
                for (int px = max(0, (int) (sx - radius)); px < clip && px <= sx + radius; px++) {
                    float dx = px + .5f - sx, dy = py + .5f - sy;
                    int index = py * width + px;
                    if (dx * dx + dy * dy <= radius * radius && d > depth[index]) {
                        depth[index] = d;
                        argb[index] = color;
                    }
                }
            }
        }
    }
}
