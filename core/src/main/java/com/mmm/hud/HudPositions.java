package com.mmm.hud;

import com.google.gson.JsonObject;
import com.mmm.storage.AtomicJsonStorage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/** Account-local row positions in scaled screen coordinates, shared across loaders. */
final class HudPositions {
    private static final class Placement {
        final double x, y, scale;
        Placement(double x, double y, double scale) {
            this.x = x;
            this.y = y;
            this.scale = scale;
        }
    }

    private static final Placement DEFAULT = new Placement(0.5, 0.35, 1);
    private final Map<String, Placement> positions = new HashMap<>();
    private Path file;
    private boolean dirty;

    void load(Path root, Path account) throws IOException {
        positions.clear();
        dirty = false;
        file = null;
        Path target = root.resolve("hud-layout").resolve(account);
        // Only import the old tracker's positions. Never write to its totals file.
        Path source = exists(target) ? target : root.resolve("mining-tracker").resolve(account);
        if (exists(source)) {
            JsonObject data = AtomicJsonStorage.readObjectWithBackup(source).value();
            if (data == null) throw new IOException("Missing layout");
            JsonObject saved = data.getAsJsonObject("positions");
            Map<String, Placement> loaded = new HashMap<>();
            if (saved != null) for (Map.Entry<String, com.google.gson.JsonElement> entry : saved.entrySet()) {
                String name = entry.getKey();
                if ("MAIN".equals(name)) continue;
                JsonObject row = entry.getValue().getAsJsonObject();
                double x = row.get("x").getAsDouble(), y = row.get("y").getAsDouble();
                double scale = row.get("scale").getAsDouble();
                if (Double.isFinite(x) && Double.isFinite(y) && scale >= 0.25 && scale <= 3)
                    loaded.put(name, new Placement(x, y, scale));
            }
            positions.putAll(loaded);
        }
        file = target;
    }

    private static boolean exists(Path path) {
        return Files.exists(path) || Files.exists(AtomicJsonStorage.backupPath(path));
    }

    void save() throws IOException {
        if (!dirty || file == null) return;
        JsonObject data = new JsonObject(), saved = new JsonObject();
        positions.forEach((name, p) -> {
            JsonObject row = new JsonObject();
            row.addProperty("x", p.x);
            row.addProperty("y", p.y);
            row.addProperty("scale", p.scale);
            saved.add(name, row);
        });
        data.add("positions", saved);
        AtomicJsonStorage.write(file, data, true);
        dirty = false;
    }

    void reset() { positions.clear(); dirty = true; }
    boolean free(String name) { return positions.containsKey(name); }
    float scale(String name) { return (float) positions.getOrDefault(name, DEFAULT).scale; }

    private static int clamp(long value, int limit) {
        return (int) Math.max(0, Math.min(value, limit));
    }

    int[] bounds(String name, int sw, int sh, int width, int height) {
        Placement p = positions.getOrDefault(name, DEFAULT);
        int w = (int) Math.ceil(width * p.scale), h = (int) Math.ceil(height * p.scale);
        int x = clamp(Math.round(p.x * sw), sw - w), y = clamp(Math.round(p.y * sh), sh - h);
        return new int[]{x, y, x + w, y + h};
    }

    void move(String name, int sw, int sh, int x, int y, int[] bounds) {
        if (!free(name) || sw <= 0 || sh <= 0) return;
        double px = clamp(x, sw - bounds[2] + bounds[0]) / (double) sw;
        double py = clamp(y, sh - bounds[3] + bounds[1]) / (double) sh;
        positions.put(name, new Placement(px, py, scale(name)));
        dirty = true;
    }

    void resize(String name, double delta) {
        Placement p = positions.get(name);
        if (p == null || !Double.isFinite(delta)) return;
        positions.put(name, new Placement(p.x, p.y, Math.max(0.25, Math.min(3, p.scale + delta))));
        dirty = true;
    }

    void toggle(String name) {
        if ("MAIN".equals(name)) return;
        if (positions.remove(name) == null) positions.put(name, DEFAULT);
        dirty = true;
    }
}
