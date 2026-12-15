package com.mmm.advancement;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.mmm.MMM;
import com.mmm.config.Configs;
import com.mmm.storage.AtomicJsonStorage;
import com.mmm.storage.MiningCalendarStore;
import com.mmm.storage.SessionData;
import com.mmm.storage.SharedStoragePaths;
import com.mmm.tracker.MiningStats;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Uses the donor's definitions, not its installation-wide history totals. Client thread only. */
public final class MmmAdvancementManager {
    private static final Gson JSON = new Gson();
    private static UUID owner;
    private static OwnedAchievementProgress progress;
    private static boolean initial, fresh, dirty;
    private static int ticks;

    private MmmAdvancementManager() {}

    private static Path file(UUID id) {
        return SharedStoragePaths.root().resolve("observed-advancements").resolve(id + ".json");
    }

    private static boolean exists(Path path) {
        return Files.isRegularFile(path) || Files.isRegularFile(AtomicJsonStorage.backupPath(path));
    }

    private static boolean activate() {
        UUID id = AchievementPlatform.player();
        if (id == null) return false;
        if (id.equals(owner)) return progress != null;
        save();
        owner = id;
        progress = null;
        initial = true;
        dirty = false;
        try {
            Path path = file(id);
            boolean saved = exists(path);
            OwnedAchievementProgress next = saved ? JSON.fromJson(AtomicJsonStorage.readObjectWithBackup(path).value(),
                    OwnedAchievementProgress.class) : new OwnedAchievementProgress();
            if (next == null || next.unlocked == null) return false;
            Path donor = SharedStoragePaths.root().resolve("advancements").resolve(id + ".json");
            boolean existingDonor = exists(donor);
            if (existingDonor) {
                JsonObject previous = AtomicJsonStorage.readObjectWithBackup(donor).value();
                if (previous != null && previous.has("version") && previous.get("version").getAsInt() == 4
                        && previous.has("unlocked") && previous.get("unlocked").isJsonArray()) {
                    for (var value : previous.getAsJsonArray("unlocked")) {
                        try { dirty |= next.unlocked.add(MmmAdvancementDefinition.valueOf(value.getAsString())); }
                        catch (IllegalArgumentException ignored) { /* Newer donor definition. */ }
                    }
                }
            }
            fresh = !saved && !existingDonor && Configs.totalBlocksMined == 0
                    && !exists(SharedStoragePaths.miningCalendarFile(id.toString()))
                    && !Files.isDirectory(SharedStoragePaths.sessionsDir());
            progress = next;
            return true;
        } catch (Exception failure) {
            MMM.LOGGER.warn("[MMM] Cannot read achievement evidence for {}: {}", id, failure.getMessage());
            return false;
        }
    }

    public static void begin(String world, SessionData s) {
        if (!activate()) return;
        progress.begin(world, s);
        dirty = true;
        save();
    }

    public static void tick(String world) {
        if (++ticks < 20) return;
        ticks = 0;
        if (!activate()) return;
        sample(world, MiningStats.isSessionActive() ? MiningStats.getCurrentSession() : null);
        save();
    }

    public static void finish(String world, SessionData s) {
        if (!activate() || !progress.owns(world, s)) return;
        sample(world, s);
        dirty |= progress.finish(world, s);
        sample(world, null); // Precision requires a completed, qualifying session.
        save();
    }

    private static void sample(String world, SessionData live) {
        int streak = MiningCalendarStore.achievementStreak(owner.toString());
        var added = progress.reconcile(progress.snapshot(world, live, streak));
        dirty |= !added.isEmpty();
        for (var award : added)
            if (!initial || (fresh && award == MmmAdvancementDefinition.FIRST_TIME)) AchievementPlatform.toast(award);
        initial = false;
    }

    public static void disconnect() {
        save();
        owner = null; progress = null; ticks = 0;
    }

    private static void save() {
        if (!dirty || progress == null) return;
        try {
            AtomicJsonStorage.write(file(owner), JSON.toJsonTree(progress).getAsJsonObject(), true);
            dirty = false;
        } catch (Exception failure) {
            MMM.LOGGER.warn("[MMM] Cannot save achievement evidence: {}", failure.getMessage());
        }
    }
}
