package com.mmm.event;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import com.mmm.sync.PublicWebsiteJson;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Read-only community progress from the public Unearthed 2026 snapshot. */
public final class UnearthedEvent {
    private static final long START = Instant.parse("2026-12-01T15:00:00Z").toEpochMilli();
    private static final long END = Instant.parse("2027-01-01T00:00:00Z").toEpochMilli();
    private static final long REFRESH_MS = 60_000L;
    private static final long MAX_STALE_MS = 5 * REFRESH_MS;
    private static final Poller POLLER = new Poller(System::currentTimeMillis,
            () -> CompletableFuture.supplyAsync(UnearthedEvent::fetch));

    private UnearthedEvent() {}

    public record Snapshot(long progress, long goal, long rawBlocks, long participants, Instant generatedAt) {}

    public static boolean isActive() { return inWindow(System.currentTimeMillis()); }

    /** No I/O. Empty before the first successful poll, after cache expiry, or outside the event. */
    public static Optional<Snapshot> current() { return POLLER.current(); }

    public static void refreshIfDue() { POLLER.refreshIfDue(); }

    static boolean inWindow(long now) { return START <= now && now < END; }

    static final class Poller {
        private final LongSupplier clock;
        private final Supplier<CompletableFuture<Snapshot>> load;
        private Snapshot cached;
        private long cachedAt;
        private long nextAttempt;
        private boolean inFlight;

        Poller(LongSupplier clock, Supplier<CompletableFuture<Snapshot>> load) {
            this.clock = clock;
            this.load = load;
        }

        synchronized Optional<Snapshot> current() {
            long now = clock.getAsLong();
            return inWindow(now) && cached != null && now >= cachedAt && now - cachedAt < MAX_STALE_MS
                    ? Optional.of(cached) : Optional.empty();
        }

        synchronized void refreshIfDue() {
            long now = clock.getAsLong();
            if (!inWindow(now) || inFlight || now < nextAttempt) return;
            nextAttempt = now + REFRESH_MS;
            inFlight = true;
            try {
                load.get().whenComplete(this::completed);
            } catch (RuntimeException unavailable) {
                inFlight = false;
            }
        }

        private synchronized void completed(Snapshot value, Throwable failure) {
            inFlight = false;
            long now = clock.getAsLong();
            if (failure == null && value != null && inWindow(now)
                    && (cached == null || !value.generatedAt().isBefore(cached.generatedAt()))) {
                cached = value;
                cachedAt = now;
            }
        }
    }

    private static Snapshot fetch() {
        if (!isActive()) return null; // An executor-queued request can cross the closing boundary.
        try {
            return parse(PublicWebsiteJson.UNEARTHED.read());
        } catch (IOException ex) {
            throw new CompletionException(ex);
        }
    }

    static Snapshot parse(String body) {
        JsonObject event = new JsonParser().parse(body).getAsJsonObject().getAsJsonObject("event");
        if (event == null || !"unearthed_2026".equals(event.get("eventId").getAsString())
                || !"live".equals(event.get("status").getAsString()))
            throw new IllegalArgumentException("Not a live Unearthed 2026 snapshot");
        long goal = counter(event, "goal");
        if (goal == 0) throw new IllegalArgumentException("Expected a positive event goal");
        return new Snapshot(counter(event, "progress"), goal, counter(event, "rawBlocks"),
                counter(event, "participants"), Instant.parse(event.get("generatedAt").getAsString()));
    }

    private static long counter(JsonObject event, String key) {
        JsonElement value = event.get(key);
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber())
            throw new IllegalArgumentException("Missing numeric " + key);
        long count = value.getAsBigDecimal().longValueExact();
        if (count < 0) throw new IllegalArgumentException("Negative " + key);
        return count;
    }
}
