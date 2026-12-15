package com.mmm.tracker;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CompetitionSessionTest {
    private final CompetitionSession tracker = new CompetitionSession();
    private final Object live = new Object();

    private JsonObject payload(Object primary, String player, String world, long now) {
        JsonObject p = new JsonObject();
        p.addProperty("minecraft_uuid", player);
        p.add("session", new JsonObject());
        p.add("mining_records", new JsonObject());
        tracker.append(p, primary, world, now);
        return p;
    }

    @Test void onlyTheObservedSessionGetsCounters() {
        tracker.begin(live, 17, false);
        tracker.accepted("alice", "w", 100, 0, false);
        tracker.sample("alice", "w", 200, true);
        tracker.sample("alice", "w", 2200, false);
        JsonObject counters = payload(live, "alice", "w", 2300).getAsJsonObject("session").getAsJsonObject("anti_cheat");
        assertEquals(1, counters.get("no_click_blocks").getAsInt());
        assertEquals(0, counters.get("fast_left_click_blocks").getAsInt());
        assertEquals(2, counters.get("fast_left_click_active_seconds").getAsInt());
        assertFalse(payload(new Object(), "alice", "w", 2300).getAsJsonObject("session").has("anti_cheat"));
        assertFalse(payload(live, "bob", "w", 2300).getAsJsonObject("session").has("anti_cheat"));
        assertFalse(payload(live, "alice", "other", 2300).getAsJsonObject("session").has("anti_cheat"));
        tracker.begin(live, 17, true);
        tracker.accepted("alice", "w", 2400, 0, true);
        assertFalse(payload(live, "alice", "w", 2500).getAsJsonObject("session").has("anti_cheat"));
    }

    @Test void weeklyBestIsNeverExportedAcrossWorlds() {
        tracker.begin(live, 17, false);
        for (int i = 0; i < 100_000; ++i) tracker.accepted("alice", "w", 51L * i, 0, true);
        long now = 51L * 100_000;
        assertEquals("sess_17", payload(live, "alice", "w", now).getAsJsonObject("mining_records")
                .getAsJsonObject("weekly_fastest_100k").get("session_key").getAsString());
        tracker.begin(new Object(), now, false);
        tracker.sample("alice", "other", now, false);
        assertFalse(payload(null, "alice", "other", now).getAsJsonObject("mining_records").has("weekly_fastest_100k"));
    }
}
