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

    @Test void armsOneForcedSyncAndAddsTheForceParameter()
    {
        state.applySyncResponse("{\"push_tokens\":1}");
        assertTrue(state.arm(NOW));
        assertEquals("https://www.mmmaniacs.com/api/mmm-sync?force=true", state.endpointFor("https://www.mmmaniacs.com/api/mmm-sync"));
        assertEquals("https://x/api/mmm-sync?a=1&force=true", state.endpointFor("https://x/api/mmm-sync?a=1"));
        assertFalse(state.arm(NOW), "only one forced sync at a time");
        state.applySyncResponse("{\"forced_by_push_token\":true,\"push_tokens\":0,\"last_push_token_used_at\":\"2026-11-25T12:00:00Z\"}");
        assertFalse(state.isArmed());
        assertEquals("https://x/api/mmm-sync", state.endpointFor("https://x/api/mmm-sync"));
    }

    @Test void refusesWithoutTokensOrDuringTheHourlyCooldown()
    {
        assertNotNull(state.blockedReason(NOW));
        assertFalse(state.arm(NOW));
        state.applySyncResponse("{\"push_tokens\":2,\"last_push_token_used_at\":\"2026-11-25T11:30:00Z\"}");
        assertTrue(state.blockedReason(NOW).contains("30 min"));
        assertNull(state.blockedReason(NOW + 30 * 60_000L));
    }

    @Test void anySuccessfulResponseEndsTheForcedAttempt()
    {
        state.applySyncResponse("{\"push_tokens\":1}");
        assertTrue(state.arm(NOW));
        state.applySyncResponse("{\"ok\":true,\"source_sync_accepted\":true,\"push_tokens\":1}");
        assertFalse(state.isArmed(), "a normal accepted sync spent no token and must not leave force armed");
        assertEquals(1, state.pushTokens());
    }

    @Test void recordsWhyTheWebsiteRejectedAToken()
    {
        state.applySyncResponse("{\"push_tokens\":1}");
        state.arm(NOW);
        state.applySyncResponse("{\"push_token_rejected\":\"cooldown\",\"push_tokens\":1}");
        assertFalse(state.isArmed());
        assertEquals("cooldown", state.lastRejection());
    }
}
