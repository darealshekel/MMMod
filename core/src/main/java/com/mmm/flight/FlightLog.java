package com.mmm.flight;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/** Local geometry, deliberately separate from the network session model. */
public final class FlightLog {
    private static final int LEGACY = 0x4d4d4602;
    private static final int FORMAT = 0x4d4d4603;
    private static final int MAX_EVENTS = 4_194_304;
    private int events;
    private static final int MAX_LAYERS = 131072;
    final List<String> palette = new ArrayList<>();
    private final Map<String, Short> indices = new HashMap<>();
    private int layers;
    private static final int MAX_CHUNKS = 16384, MAX_SECTIONS = 65536;
    final Map<String, Region> regions = new LinkedHashMap<>();
    private int chunks, sections;
    private boolean partial;
    String lastDimension;
    long changes;

    static final class Chunk {
        final int x, z;
        final NavigableMap<Integer, short[]> terrain = new TreeMap<>();
        int grass, foliage, water;
        final Map<Integer, BitSet> sections = new HashMap<>();
        Chunk(int x, int z) { this.x = x; this.z = z; }
    }

    static final class Region {
        final Map<Long, Chunk> chunks = new LinkedHashMap<>();
        // Packed positions in break order. Completed pages are immutable, so checkpoints
        // only need to copy the last page, not the entire session on every save.
        private final List<long[]> pages = new ArrayList<>();
        int steps;
        boolean unordered;
        long position(int step) { return pages.get(step >>> 12)[step & 4095]; }
        private void append(long pos) {
            if ((steps & 4095) == 0) pages.add(new long[4096]);
            pages.get(steps >>> 12)[steps & 4095] = pos;
            steps++;
        }
        static int x(long pos) { return (int)(pos >> 38); }
        static int y(long pos) { return (int)(pos << 52 >> 52); }
        static int z(long pos) { return (int)(pos << 26 >> 38); }
        int lastX, lastY, lastZ, count;
        boolean contains(int x, int y, int z) {
            Chunk c = chunks.get(key(x, z));
            BitSet bits = c == null ? null : c.sections.get(y >> 4);
            return bits != null && bits.get(index(x, y, z));
        }
    }

    static long key(int x, int z) {
        return ((long)(x >> 4) << 32) | ((z >> 4) & 0xffffffffL);
    }

    private static int index(int x, int y, int z) {
        return (y & 15) << 8 | (z & 15) << 4 | (x & 15);
    }

    short paletteIndex(String state) {
        if (indices.containsKey(state)) return indices.get(state);
        if (palette.size() >= Short.MAX_VALUE) { partial = true; return 0; }
        palette.add(state);
        short id = (short)palette.size();
        indices.put(state, id);
        return id;
    }

    short[] layer(Chunk chunk, int y) {
        short[] existing = chunk.terrain.get(y);
        if (existing != null) return existing;
        if (layers >= MAX_LAYERS) { partial = true; return null; }
        short[] created = new short[256];
        chunk.terrain.put(y, created);
        layers++;
        return created;
    }

    Chunk add(String dimension, int x, int y, int z) {
        Region region = regions.get(dimension);
        long key = key(x, z);
        Chunk chunk = region == null ? null : region.chunks.get(key);
        if (chunk == null) {
            if (chunks >= MAX_CHUNKS || sections >= MAX_SECTIONS) { partial = true; return null; }
            chunk = new Chunk(x & ~15, z & ~15);
            if (region == null) region = regions.computeIfAbsent(dimension, k -> new Region());
            region.chunks.put(key, chunk);
            chunks++;
        }
        BitSet bits = chunk.sections.get(y >> 4);
        if (bits == null) {
            if (sections >= MAX_SECTIONS) { partial = true; return null; }
            bits = new BitSet(4096);
            chunk.sections.put(y >> 4, bits);
            sections++;
        }
        int index = index(x, y, z);
        if (!bits.get(index)) { bits.set(index); region.count++; }
        if (!region.unordered) {
            if (events >= MAX_EVENTS || y < -2048 || y > 2047) {
                region.unordered = true;
                events -= region.steps;
                region.steps = 0;
                region.pages.clear();
            } else {
                region.append(((long)x << 38) | ((z & 0x3ffffffL) << 12) | (y & 4095L));
                events++;
            }
        }
        lastDimension = dimension;
        region.lastX = x;
        region.lastY = y;
        region.lastZ = z;
        changes++;
        return chunk;
    }

    public boolean empty() { return chunks == 0; }
    public int chunkCount() { return chunks; }
    public boolean partial() { return partial; }

    // Snapshots can share terrain rows. Writers replace a row when editing a mined position.
    public FlightLog snapshot() {
        FlightLog copy = new FlightLog();
        copy.partial = partial;
        copy.lastDimension = lastDimension;
        copy.chunks = chunks;
        copy.sections = sections;
        copy.events = events;
        copy.changes = changes;
        copy.layers = layers;
        copy.palette.addAll(palette);
        copy.indices.putAll(indices);
        regions.forEach((name, r) -> {
            Region next = new Region();
            next.lastX = r.lastX;
            next.lastY = r.lastY;
            next.lastZ = r.lastZ;
            next.count = r.count;
            next.steps = r.steps;
            next.unordered = r.unordered;
            next.pages.addAll(r.pages);
            if ((r.steps & 4095) != 0) next.pages.set(r.steps >>> 12, r.pages.get(r.steps >>> 12).clone());
            r.chunks.forEach((key, c) -> {
                Chunk clone = new Chunk(c.x, c.z);
                clone.terrain.putAll(c.terrain);
                clone.grass = c.grass; clone.foliage = c.foliage; clone.water = c.water;
                c.sections.forEach((y, bits) -> clone.sections.put(y, (BitSet)bits.clone()));
                next.chunks.put(key, clone);
            });
            copy.regions.put(name, next);
        });
        return copy;
    }

    public void save(Path file, long start) throws IOException {
        Files.createDirectories(file.getParent());
        Path temp = Files.createTempFile(file.getParent(), "flight-", ".tmp");
        try {
            try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(
                    new GZIPOutputStream(Files.newOutputStream(temp))))) {
                out.writeInt(FORMAT);
                out.writeLong(start);
                out.writeBoolean(partial);
                out.writeUTF(lastDimension);
                out.writeInt(palette.size());
                for (String state : palette) out.writeUTF(state);
                out.writeInt(regions.size());
                for (Map.Entry<String, Region> entry : regions.entrySet()) {
                    Region r = entry.getValue();
                    out.writeUTF(entry.getKey());
                    out.writeInt(r.lastX); out.writeInt(r.lastY); out.writeInt(r.lastZ);
                    out.writeInt(r.chunks.size());
                    for (Chunk c : r.chunks.values()) {
                        out.writeInt(c.x); out.writeInt(c.z);
                        out.writeInt(c.grass); out.writeInt(c.foliage); out.writeInt(c.water);
                        out.writeInt(c.terrain.size());
                        for (Map.Entry<Integer, short[]> layer : c.terrain.entrySet()) {
                            out.writeInt(layer.getKey());
                            for (short id : layer.getValue()) out.writeShort(id);
                        }
                        out.writeInt(c.sections.size());
                        for (Map.Entry<Integer, BitSet> section : c.sections.entrySet()) {
                            out.writeInt(section.getKey());
                            byte[] data = section.getValue().toByteArray();
                            out.writeInt(data.length);
                            out.write(data);
                        }
                    }
                    out.writeInt(r.steps);
                    for (int i=0; i<r.steps; i++) out.writeLong(r.position(i));
                }
            }
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(temp); }
    }

    private static int size(DataInputStream in, int max) throws IOException {
        int value = in.readInt();
        if (value <= 0 || value > max) throw new IOException("Invalid flight size");
        return value;
    }

    static boolean matches(Path file, long start) {
        try (DataInputStream in = new DataInputStream(new GZIPInputStream(Files.newInputStream(file)))) {
            int format = in.readInt();
            return (format == FORMAT || format == LEGACY) && in.readLong() == start;
        } catch (IOException ignored) {
            return false;
        }
    }

    public static FlightLog read(Path file, long start) throws IOException {
        FlightLog log = new FlightLog();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(
                new GZIPInputStream(Files.newInputStream(file))))) {
            int format = in.readInt();
            if ((format != FORMAT && format != LEGACY) || in.readLong() != start) throw new IOException("Wrong flight");
            log.partial = in.readBoolean();
            log.lastDimension = in.readUTF();
            int entries = in.readInt();
            if (entries < 0 || entries > Short.MAX_VALUE) throw new IOException("Invalid palette");
            for (int i=0; i<entries; i++) log.paletteIndex(in.readUTF());
            for (int d = size(in, MAX_CHUNKS); d > 0; d--) {
                String dimension = in.readUTF();
                Region r = new Region();
                log.regions.put(dimension, r);
                r.lastX = in.readInt(); r.lastY = in.readInt(); r.lastZ = in.readInt();
                for (int n = size(in, MAX_CHUNKS - log.chunks); n > 0; n--) {
                    Chunk c = new Chunk(in.readInt(), in.readInt());
                    log.chunks++;
                    r.chunks.put(key(c.x, c.z), c);
                    c.grass = in.readInt(); c.foliage = in.readInt(); c.water = in.readInt();
                    int layers = in.readInt();
                    if (layers < 0 || layers > MAX_LAYERS - log.layers) throw new IOException("Invalid chunk");
                    for (int i=0; i<layers; i++) {
                        short[] row = log.layer(c, in.readInt());
                        for (int j=0; j<256; j++) {
                            short id = in.readShort();
                            if (id < 0 || id > log.palette.size()) throw new IOException("Invalid state");
                            row[j] = id;
                        }
                    }
                    for (int s = size(in, MAX_SECTIONS - log.sections); s > 0; s--) {
                        int y = in.readInt();
                        byte[] data = new byte[size(in, 512)];
                        in.readFully(data);
                        BitSet bits = BitSet.valueOf(data);
                        c.sections.put(y, bits);
                        r.count += bits.cardinality();
                        log.sections++;
                    }
                }
                if (!r.contains(r.lastX, r.lastY, r.lastZ)) throw new IOException("Invalid flight focus");
                int steps = format == LEGACY ? 0 : in.readInt();
                if (steps < 0 || steps > MAX_EVENTS - log.events || (steps != 0 && steps < r.count))
                    throw new IOException("Invalid flight timeline");
                r.unordered = steps == 0;
                for (int i=0; i<steps; i++) {
                    long pos = in.readLong();
                    if (!r.contains(Region.x(pos), Region.y(pos), Region.z(pos)))
                        throw new IOException("Unknown position in flight timeline");
                    r.append(pos);
                }
                log.events += steps;
            }
            if (!log.regions.containsKey(log.lastDimension) || in.read() != -1) throw new IOException("Invalid flight");
        }
        return log;
    }
}
