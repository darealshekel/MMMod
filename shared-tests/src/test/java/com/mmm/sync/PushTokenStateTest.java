package com.mmm.sync;

import java.time.Instant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PushTokenStateTest
{
    private static final long NOW = Instant.parse("2026-11-25T12:00:00Z").toEpochMilli();
    private final PushTokenState state = PushTokenState.get();

    @AfterEach void reset()
    {
        state.resetForTests();
    }

    @Test void mirrorsTheBalanceFromSyncResponses()
    {
        state.applySyncResponse("{\"ok\":true,\"push_tokens\":3,\"last_push_token_used_at\":null,\"push_token_available_at\":null}");
        assertEquals(3, state.pushTokens());
        assertNull(state.blockedReason(NOW));
        state.applySyncResponse("{\"ok\":true}");
        assertEquals(3, state.pushTokens(), "absent fields leave the mirror unchanged");
    }

    @Test void addsTheForceParameterOnlyWhereAsked()
    {
        assertEquals("https://www.mmmaniacs.com/api/mmm-sync?force=true", PushTokenState.withForce("https://www.mmmaniacs.com/api/mmm-sync"));
        assertEquals("https://x/api/mmm-sync?a=1&force=true", PushTokenState.withForce("https://x/api/mmm-sync?a=1"));
    }

    @Test void otherSyncAnswersDoNotFinishAPendingPush()
    {
        state.applySyncResponse("{\"push_tokens\":1}");
        assertTrue(state.beginPush(NOW));
        // An older queued session answered first (the reproduced bug): the push must stay pending.
        state.applySyncResponse("{\"ok\":true,\"source_sync_accepted\":true,\"push_tokens\":1}");
        assertTrue(state.isPushPending());
        assertFalse(state.beginPush(NOW), "only one push at a time");
        state.completeForcedPush("{\"forced_by_push_token\":true,\"push_tokens\":0,\"last_push_token_used_at\":\"2026-11-25T12:00:00Z\"}");
        assertFalse(state.isPushPending());
        assertEquals(0, state.pushTokens());
    }

    @Test void refusesWithoutTokensOrDuringTheHourlyCooldown()
    {
        assertNotNull(state.blockedReason(NOW));
        assertFalse(state.beginPush(NOW));
        state.applySyncResponse("{\"push_tokens\":2,\"last_push_token_used_at\":\"2026-11-25T11:30:00Z\"}");
        assertTrue(state.blockedReason(NOW).contains("30 min"));
        assertNull(state.blockedReason(NOW + 30 * 60_000L));
    }

    @Test void recordsWhyTheWebsiteRejectedAToken()
    {
        state.applySyncResponse("{\"push_tokens\":1}");
        state.beginPush(NOW);
        state.completeForcedPush("{\"push_token_rejected\":\"cooldown\",\"push_tokens\":1}");
        assertFalse(state.isPushPending());
        assertEquals("cooldown", state.lastRejection());
    }

    @Test void aDroppedOrStalePushStopsBlocking()
    {
        state.applySyncResponse("{\"push_tokens\":2}");
        state.beginPush(NOW);
        state.forcedPushDropped();
        assertFalse(state.isPushPending());
        assertTrue(state.beginPush(NOW));
        assertNull(state.blockedReason(NOW + PushTokenState.PENDING_TIMEOUT_MS), "a push lost by the queue expires");
    }
}
