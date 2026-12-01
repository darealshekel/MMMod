package com.mmm.event;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UnearthedEventTest {
    private static final long START = Instant.parse("2026-12-01T15:00:00Z").toEpochMilli();
    private static final long END = Instant.parse("2027-01-01T00:00:00Z").toEpochMilli();
    private static final String BODY = """
            {"event":{"eventId":"unearthed_2026","status":"live","generatedAt":"2026-12-01T15:00:00Z",
            "goal":15000000,"progress":16000001,"rawBlocks":18000000,"participants":27,
            "final":false,"milestones":{},"weeks":[],"contributors":[],"standings":[],"reveal":null}}
            """;

    private static final class Fixture {
        long now = START;
        int requests;
        CompletableFuture<UnearthedEvent.Snapshot> pending;
        final UnearthedEvent.Poller poller = new UnearthedEvent.Poller(() -> now, () -> {
            requests++;
            return pending = new CompletableFuture<>();
        });
    }

    @Test void readsPublicEnvelopeAndDoesNotClampOrSubstituteRawBlocks() {
        var snapshot = UnearthedEvent.parse(BODY);
        assertEquals(16_000_001L, snapshot.progress());
        assertEquals(15_000_000L, snapshot.goal());
        assertEquals(18_000_000L, snapshot.rawBlocks());
        assertEquals(27L, snapshot.participants());
        assertEquals(Instant.ofEpochMilli(START), snapshot.generatedAt());
    }

    @Test void refusesInvalidDataInsteadOfPublishingZero() {
        for (String body : List.of("{}", "{\"error\":\"unavailable\"}", BODY.replace("unearthed_2026", "other"),
                BODY.replace("live", "grace"), BODY.replace("16000001", "-1"), BODY.replace("16000001", "5.5"),
                BODY.replace("16000001", "\"123\""), BODY.replace("15000000", "0"),
                BODY.replace("18000000", "9223372036854775808"), BODY.replace("15:00:00Z", "invalid")))
            assertThrows(RuntimeException.class, () -> UnearthedEvent.parse(body));
        assertEquals(0, UnearthedEvent.parse(BODY.replace("16000001", "0")).progress());
    }

    @Test void pollsOnlyInWindowAndNeverReturnsLateResults() {
        var f = new Fixture();
        f.now = START - 1;
        f.poller.refreshIfDue();
        assertEquals(0, f.requests);
        f.now = START;
        f.poller.refreshIfDue();
        assertEquals(1, f.requests);
        assertTrue(f.poller.current().isEmpty());
        f.now = END - 1;
        f.poller.refreshIfDue();
        assertEquals(1, f.requests, "single flight, even past the refresh interval");
        f.pending.complete(UnearthedEvent.parse(BODY));
        assertTrue(f.poller.current().isPresent());
        f.poller.refreshIfDue();
        assertEquals(2, f.requests);
        f.now = END;
        assertTrue(f.poller.current().isEmpty(), "cached data hidden at the exclusive cutoff");
        f.pending.complete(UnearthedEvent.parse(BODY));
        f.poller.refreshIfDue();
        assertEquals(2, f.requests);
        assertTrue(f.poller.current().isEmpty());
        f.now = END - 1;
        assertEquals(Instant.ofEpochMilli(START), f.poller.current().orElseThrow().generatedAt());
    }

    @Test void throttlesRetainsGoodSnapshotOnFailureAndExpiresIt() {
        var f = new Fixture();
        f.poller.refreshIfDue();
        var first = UnearthedEvent.parse(BODY);
        f.pending.complete(first);
        f.now += 59_999;
        f.poller.refreshIfDue();
        assertEquals(1, f.requests);
        f.now++;
        f.poller.refreshIfDue();
        f.pending.completeExceptionally(new IOException("offline"));
        f.poller.refreshIfDue();
        assertEquals(2, f.requests);
        assertEquals(first, f.poller.current().orElseThrow());
        f.now = START + 300_000;
        assertTrue(f.poller.current().isEmpty());
        f.poller.refreshIfDue();
        var fresh = UnearthedEvent.parse(BODY.replace("15:00:00Z", "15:05:00Z"));
        f.pending.complete(fresh);
        assertEquals(fresh, f.poller.current().orElseThrow());
        f.now += 60_000;
        f.poller.refreshIfDue();
        f.pending.complete(first);
        assertEquals(fresh, f.poller.current().orElseThrow(), "ignore an older upstream snapshot");
    }
}
