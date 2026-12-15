package com.mmm.advancement;

import com.mmm.storage.SessionData;
import com.mmm.storage.SessionHistory;
import java.util.EnumSet;
import java.util.Set;

/** Persisted per player. Old session CSV rows do not identify their owner. */
final class OwnedAchievementProgress {
    private String openWorld = "";
    private long openStart, lastFinished, totalMs, longestMs;
    private int bestHour, at40k, at50k;
    final Set<MmmAdvancementDefinition> unlocked = EnumSet.noneOf(MmmAdvancementDefinition.class);

    void begin(String world, SessionData s) {
        openWorld = world;
        openStart = s.startTimeMs;
    }

    boolean owns(String world, SessionData s) {
        return s != null && openStart > lastFinished && openStart == s.startTimeMs && world.equals(openWorld);
    }

    private static int measuredHour(SessionData s) {
        // On these versions getBestHourBlocks falls back to a projected peak if buckets are absent.
        return s.miningRateBuckets == null || s.miningRateBuckets.isEmpty() ? 0
                : (int)Math.min(Math.max(0L, s.totalBlocks), s.getBestHourBlocks());
    }

    MmmAdvancementSnapshot snapshot(String world, SessionData live, int streak) {
        boolean owned = owns(world, live);
        long active = owned ? live.getActiveDurationMs() : 0;
        long total = totalMs + Math.min(active, Long.MAX_VALUE - totalMs);
        return new MmmAdvancementSnapshot(total, streak, owned ? Math.max(bestHour, measuredHour(live)) : bestHour,
                Math.max(longestMs, active), at40k, at50k);
    }

    boolean finish(String world, SessionData s) {
        if (!owns(world, s)) return false;
        if (SessionHistory.isQualifyingSession(s)) {
            MmmAdvancementSnapshot result = snapshot(world, s, 0);
            totalMs = result.totalSessionMs();
            longestMs = result.longestSessionMs();
            bestHour = result.bestHourBlocks();
            if (s.getAverageBlocksPerHour() >= 40_000) at40k++;
            if (s.getAverageBlocksPerHour() >= 50_000) at50k++;
        }
        lastFinished = openStart;
        openStart = 0;
        openWorld = "";
        return true;
    }

    Set<MmmAdvancementDefinition> reconcile(MmmAdvancementSnapshot snapshot) {
        Set<MmmAdvancementDefinition> added = EnumSet.noneOf(MmmAdvancementDefinition.class);
        for (var award : MmmAdvancementDefinition.ORDERED)
            if (award.isReached(snapshot) && unlocked.add(award)) added.add(award);
        return added;
    }
}
