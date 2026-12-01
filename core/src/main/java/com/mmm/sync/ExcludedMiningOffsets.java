package com.mmm.sync;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Base64;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Absolute vanilla/scoreboard offsets. Never apply these to local accepted counts or to queued payloads. */
public final class ExcludedMiningOffsets
{
    private static final Logger LOG = Logger.getLogger(ExcludedMiningOffsets.class.getName());
    private static final ScheduledExecutorService WRITER = Executors.newSingleThreadScheduledExecutor(task -> {
        Thread thread = new Thread(task, "MMM excluded mining offsets");
        thread.setDaemon(true);
        return thread;
    });

    private final Path file;
    private final Object fileWriter = new Object();
    private Map<String, Long> counts = new HashMap<>();
    private Map<String, Long> totals = new HashMap<>();
    private Map<String, Long> pending = new HashMap<>();
    private Map<String, Long> checkpoints = new HashMap<>();
    private Map<String, Long> changedCheckpoints = new HashMap<>();
    private boolean scheduled;

    public ExcludedMiningOffsets(Path file)
    {
        this.file = file.toAbsolutePath();
        try
        {
            replaceCounts(read());
        }
        catch (IOException | IllegalArgumentException ex)
        {
            LOG.log(Level.WARNING, "Could not load excluded mining offsets", ex);
        }
    }

    public synchronized void record(String playerUuid, String worldId, String blockId)
    {
        if (blank(playerUuid) || blank(worldId) || blank(blockId)) return;
        String scope = scope(playerUuid, worldId);
        String key = scope + blockId;
        counts.merge(key, 1L, Long::sum);
        totals.merge(scope, 1L, Long::sum);
        pending.merge(key, 1L, Long::sum);
        schedule(1);
    }

    public synchronized boolean hasOffsets(String playerUuid, String worldId)
    {
        return !totals.isEmpty() && !blank(playerUuid) && !blank(worldId) && totals.containsKey(scope(playerUuid, worldId));
    }

    public synchronized long adjustTotal(String playerUuid, String worldId, long raw)
    {
        return adjustTotal(playerUuid, worldId, "", raw);
    }

    public synchronized long adjustTotal(String playerUuid, String worldId, String objective, long raw)
    {
        if (!hasOffsets(playerUuid, worldId)) return Math.max(0, raw);
        String scope = scope(playerUuid, worldId);
        String counter = scope + "score/" + (objective == null ? "" : objective.trim().toLowerCase(Locale.ROOT));
        return project(counter, totals.get(scope), raw);
    }

    public synchronized long adjustBlock(String playerUuid, String worldId, String blockId, long raw)
    {
        return adjustBlock(playerUuid, worldId, "vanilla", blockId, raw);
    }

    public synchronized long adjustBlock(String playerUuid, String worldId, String channel, String blockId, long raw)
    {
        if (counts.isEmpty() || blank(playerUuid) || blank(worldId) || blank(blockId)) return Math.max(0, raw);
        String scope = scope(playerUuid, worldId);
        long excluded = counts.getOrDefault(scope + blockId, 0L);
        return project(scope + channel + "/" + blockId, excluded, raw);
    }

    private long project(String counter, long excluded, long raw)
    {
        long retained = Math.max(0L, excluded - checkpoints.getOrDefault("@retired/" + counter, 0L));
        return Math.max(0L, Math.max(0L, raw) - retained);
    }

    /** Only for explicitly confirmed counter resets. A smaller snapshot does not prove a reset. */
    public synchronized void observeBlockReset(String player, String world, String channel, String block, long confirmedRaw)
    {
        if (blank(player) || blank(world) || blank(channel) || blank(block) || confirmedRaw < 0L) return;
        String scope = scope(player, world);
        retire(scope + channel + "/" + block, counts.getOrDefault(scope + block, 0L), confirmedRaw);
    }

    public synchronized void observeTotalReset(String player, String world, String objective, long confirmedRaw)
    {
        if (!hasOffsets(player, world) || blank(objective) || confirmedRaw < 0L) return;
        String scope = scope(player, world);
        retire(scope + "score/" + objective.trim().toLowerCase(Locale.ROOT), totals.get(scope), confirmedRaw);
    }

    private void retire(String counter, long excluded, long confirmedRaw)
    {
        String key = "@retired/" + counter;
        long retired = Math.max(0L, excluded - confirmedRaw);
        if (retired <= checkpoints.getOrDefault(key, 0L)) return;
        checkpoints.put(key, retired);
        changedCheckpoints.put(key, retired);
        schedule(1);
    }

    private void schedule(int delaySeconds)
    {
        if (scheduled) return;
        scheduled = true;
        WRITER.schedule(() -> {
            synchronized (this)
            {
                scheduled = false;
            }
            flush();
        }, delaySeconds, TimeUnit.SECONDS);
    }

    /** Flush on disconnect. Merge only pending increments so another instance cannot lose its offsets. */
    public void flush()
    {
        synchronized (fileWriter) { flushBatch(); }
    }

    private void flushBatch()
    {
        Map<String, Long> increments, resets;
        synchronized (this)
        {
            if (pending.isEmpty() && changedCheckpoints.isEmpty()) return;
            increments = pending;
            resets = changedCheckpoints;
            pending = new HashMap<>();
            changedCheckpoints = new HashMap<>();
        }
        try
        {
            Files.createDirectories(file.getParent());
            try (FileChannel channel = FileChannel.open(file.resolveSibling(file.getFileName() + ".lock"),
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE); FileLock ignored = channel.lock())
            {
                Map<String, Long> merged = read();
                increments.forEach((key, delta) -> merged.merge(key, delta, Long::sum));
                resets.forEach((key, value) -> merged.merge(key, value, Math::max));
                Properties data = new Properties();
                merged.forEach((key, value) -> data.setProperty(key, value.toString()));
                Path tmp = Files.createTempFile(file.getParent(), "excluded-mining-", ".tmp");
                try
                {
                    try (OutputStream out = Files.newOutputStream(tmp)) { data.store(out, null); }
                    try
                    {
                        Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                    }
                    catch (AtomicMoveNotSupportedException ex)
                    {
                        Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
                finally { Files.deleteIfExists(tmp); }
                replaceCounts(merged);
            }
        }
        catch (IOException | RuntimeException ex)
        {
            LOG.log(Level.WARNING, "Could not save excluded mining offsets; will retry", ex);
            synchronized (this)
            {
                increments.forEach((key, delta) -> pending.merge(key, delta, Long::sum));
                resets.forEach((key, value) -> changedCheckpoints.merge(key, value, Math::max));
                schedule(10);
            }
        }
    }

    private Map<String, Long> read() throws IOException
    {
        Map<String, Long> result = new HashMap<>();
        if (Files.notExists(file)) return result;
        Properties data = new Properties();
        try (InputStream input = Files.newInputStream(file)) { data.load(input); }
        for (String key : data.stringPropertyNames())
        {
            long count = Long.parseLong(data.getProperty(key));
            if (count < 0 || key.indexOf('|') < 0) throw new IOException("Invalid excluded mining offset");
            result.put(key, count);
        }
        return result;
    }

    private void replaceCounts(Map<String, Long> loaded)
    {
        Map<String, Long> savedCounts = new HashMap<>(), savedTotals = new HashMap<>(), savedResets = new HashMap<>();
        loaded.forEach((key, count) -> {
            if (key.startsWith("@")) savedResets.put(key, count);
            else
            {
                savedCounts.put(key, count);
                savedTotals.merge(key.substring(0, key.lastIndexOf('|') + 1), count, Long::sum);
            }
        });
        // Hits during disk I/O already affected the live counters. Carry those hits
        // into the merged snapshot without marking the committed batch dirty again.
        synchronized (this)
        {
            pending.forEach((key, delta) -> {
                savedCounts.merge(key, delta, Long::sum);
                savedTotals.merge(key.substring(0, key.lastIndexOf('|') + 1), delta, Long::sum);
            });
            changedCheckpoints.forEach((key, value) -> savedResets.merge(key, value, Math::max));
            counts = savedCounts;
            totals = savedTotals;
            checkpoints = savedResets;
        }
    }

    private static String scope(String uuid, String world)
    {
        return uuid.trim().replace("-", "").toLowerCase(Locale.ROOT) + "|"
                + Base64.getUrlEncoder().withoutPadding().encodeToString(world.getBytes(StandardCharsets.UTF_8)) + "|";
    }

    private static boolean blank(String value) { return value == null || value.trim().isEmpty(); }
}
