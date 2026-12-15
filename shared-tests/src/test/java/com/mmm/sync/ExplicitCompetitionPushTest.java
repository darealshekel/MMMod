package com.mmm.sync;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExplicitCompetitionPushTest {
    private final ExplicitCompetitionPush state = new ExplicitCompetitionPush();
    private final JsonObject payload = new JsonObject();
    private String ticket;

    private void reserve() {
        payload.addProperty("minecraft_uuid", "alice");
        payload.addProperty("sync_scope", "source");
        JsonObject world = new JsonObject();
        world.addProperty("key", "w");
        payload.add("world", world);
        state.mirror(payload, "alice", "{\"push_tokens\":1}");
        state.request("alice", 10, k -> { ticket = k; return true; });
        assertTrue(ExplicitCompetitionPush.isTicket(ticket));
    }

    @Test void authorizesOnlyOneAttemptForTheExplicitFullSourceItem() {
        reserve();
        assertFalse(state.claim("cloud-live-state", payload, "alice", 20));
        assertFalse(state.claim(ticket, payload, "bob", 20));
        payload.addProperty("sync_scope", "personal");
        assertFalse(state.claim(ticket, payload, "alice", 20));
        payload.addProperty("sync_scope", "source");
        state.finish("unrelated-item");
        assertTrue(state.claim(ticket, payload, "alice", 21));
        assertFalse(state.claim(ticket, payload, "alice", 22));
    }

    @Test void expiredOrRestoredQueueEntriesCannotSpend() {
        reserve();
        assertFalse(new ExplicitCompetitionPush().claim(ticket, payload, "alice", 30));
        assertFalse(state.claim(ticket, payload, "alice", 10 + PushTokenState.PENDING_TIMEOUT_MS));
    }
}
