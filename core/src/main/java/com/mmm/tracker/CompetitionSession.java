package com.mmm.tracker;

import com.google.gson.JsonObject;
import com.mmm.sync.CompetitionSyncSwitches;

/** Client-thread evidence. Never associate live counters with a reconstructed history row. */
public final class CompetitionSession {
    private final SessionAntiCheatCounters counters = new SessionAntiCheatCounters();
    private WeeklyFastest100kTracker weekly = new WeeklyFastest100kTracker();
    private String player, world, sessionKey;
    private Object session;
    private boolean complete, bound, invalid;

    public void begin(Object current, long startMs, boolean restored) {
        session = current;
        sessionKey = "sess_" + startMs;
        complete = !restored;
        bound = invalid = false;
        counters.reset();
        weekly.startSession(sessionKey);
    }

    private boolean bind(String uuid, String worldId) {
        if (invalid || session == null || uuid == null || uuid.isBlank() || worldId == null || worldId.isBlank()) return false;
        if (!uuid.equals(player) || !worldId.equals(world)) {
            if (bound) {
                invalid = true;
                return false;
            }
            if (player != null) {
                weekly = new WeeklyFastest100kTracker();
                weekly.startSession(sessionKey);
                counters.reset();
            }
            player = uuid;
            world = worldId;
        }
        bound = true;
        return true;
    }

    public void accepted(String uuid, String worldId, long now, long pausedMs, boolean attackAtHit) {
        if (!bind(uuid, worldId)) return;
        counters.recordBreak(attackAtHit, false); // Excluded FLC breaks never enter this path.
        weekly.recordBlock(now, pausedMs);
    }

    public void sample(String uuid, String worldId, long now, boolean active) {
        if (bind(uuid, worldId)) counters.sampleFastLeftClick(active, now);
    }

    public void append(JsonObject payload, Object primary, String worldId, long now) {
        if (invalid || !bound || player == null || !world.equals(worldId) || !payload.has("minecraft_uuid")
                || !payload.get("minecraft_uuid").isJsonPrimitive()
                || !player.equals(payload.get("minecraft_uuid").getAsString())) return;
        if (complete && primary == session && payload.has("session") && CompetitionSyncSwitches.sessionAntiCheatEnabled())
            payload.getAsJsonObject("session").add("anti_cheat", counters.toJson());
        if (payload.has("mining_records") && CompetitionSyncSwitches.weeklyFastest100kEnabled()) {
            JsonObject run = weekly.toJson(now);
            if (run != null) payload.getAsJsonObject("mining_records").add("weekly_fastest_100k", run);
        }
    }
}
