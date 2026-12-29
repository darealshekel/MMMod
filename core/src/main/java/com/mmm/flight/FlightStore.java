package com.mmm.flight;

import com.mmm.storage.AsyncPersistence;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Owns a client-thread recording. Disk writes see only snapshots or completed logs. */
public final class FlightStore {
    private static final Logger LOG = Logger.getLogger("MMM");
    private FlightLog active = new FlightLog();
    private FlightLog finished;
    private Path lastFile;
    private long saved;

    public interface Terrain {
        String state(int x, int y, int z);
        default int grass() { return 0x91bd59; }
        default int foliage() { return 0x77ab2f; }
        default int water() { return 0x3f76e4; }
    }

    public void record(String dimension, int x, int y, int z, String original, Terrain terrain) {
        if (dimension == null || original == null) return;
        FlightLog.Chunk chunk = active.add(dimension,x,y,z);
        if (chunk == null) return;
        if (terrain != null) {
            if (chunk.terrain.isEmpty()) {
                chunk.grass = terrain.grass();
                chunk.foliage = terrain.foliage();
                chunk.water = terrain.water();
            }
            if (!chunk.terrain.containsKey(y-3) || !chunk.terrain.containsKey(y+3)) {
                for (int level = y-5; level <= y+12; level++) {
                    if (chunk.terrain.containsKey(level)) continue;
                    short[] row = active.layer(chunk, level);
                    if (row == null) break;
                    for (int i=0; i<256; i++) {
                        String state = terrain.state(chunk.x+(i&15), level, chunk.z+(i>>4));
                        if (state != null) row[i] = active.paletteIndex(state);
                    }
                }
            }
        }
        short[] row = active.layer(chunk, y);
        int column = (x & 15) + (z & 15)*16;
        short before = active.paletteIndex(original);
        if (row != null && row[column] != before) {
            short[] updated = row.clone();
            updated[column] = before;
            chunk.terrain.put(y, updated);
        }
    }

    private static Path path(Path root, long start) {
        return root.resolve("flights").resolve(start + ".flight");
    }

    public void reset() {
        active = new FlightLog();
        saved = 0;
    }

    public void restore(Path root, long start) {
        active = load(path(root,start), start);
        saved = 0;
    }

    public void checkpoint(Path root, long start) {
        if (active.empty() || active.changes == saved) return;
        saved = active.changes;
        write(path(root,start), start, active.snapshot(), null, null);
    }

    public void finish(Path root, long start, boolean qualifying, String world, String stats) {
        if (active.empty()) return;
        lastFile = path(root,start);
        finished = active;
        reset();
        write(lastFile,start,finished,qualifying ? null : world,stats);
    }

    private static void write(Path file, long start, FlightLog log, String shortWorld, String stats) {
        // Coalesce the final save with any pending checkpoint, never with a different session.
        AsyncPersistence.submit(file.toString(), () -> {
            try {
                if (shortWorld == null) {
                    log.save(file,start);
                } else {
                    log.save(file.resolveSibling("latest-short.flight"),start);
                    Files.write(file.resolveSibling("latest-short.txt"),
                            Arrays.asList(shortWorld.replaceAll("[\\r\\n]"," "),stats));
                    Files.deleteIfExists(file);
                }
            } catch (IOException error) {
                LOG.log(Level.WARNING,"[MMM] Cannot save replay",error);
            }
        });
    }

    public String[] latestShort(Path root) {
        Path folder = root.resolve("flights");
        Path info = folder.resolve("latest-short.txt");
        if (!Files.isRegularFile(info) || !Files.isRegularFile(folder.resolve("latest-short.flight"))) return null;
        try {
            List<String> lines = Files.readAllLines(info);
            if (lines.size() == 2) return lines.toArray(new String[2]);
        } catch (IOException error) {
            LOG.log(Level.WARNING,"[MMM] Cannot read short replay",error);
        }
        return null;
    }

    public boolean available(Path root, long start, boolean current) {
        Path file = path(root,start);
        if (file.equals(lastFile)) return true;
        if (current) return !active.empty();
        return Files.isRegularFile(file) || shortMatches(file,start);
    }

    private boolean shortMatches(Path file, long start) {
        Path recent = file.resolveSibling("latest-short.flight");
        return Files.isRegularFile(recent) && FlightLog.matches(recent,start);
    }

    public FlightLog preview(Path root, long start, boolean current) {
        Path file = path(root,start);
        if (file.equals(lastFile)) return finished;
        if (current) return active.snapshot();
        if (!Files.isRegularFile(file) && shortMatches(file,start)) file = file.resolveSibling("latest-short.flight");
        return load(file,start);
    }

    private FlightLog load(Path file, long start) {
        if (Files.isRegularFile(file)) {
            try { return FlightLog.read(file,start); }
            catch (IOException error) { LOG.log(Level.WARNING,"[MMM] Cannot load replay",error); }
        }
        return new FlightLog();
    }
}
