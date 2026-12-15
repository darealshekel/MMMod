package com.mmm.sync;

import com.google.gson.JsonObject;
import java.util.UUID;
import java.util.function.Predicate;

/** The queued snapshot is durable; permission to spend is deliberately one-shot and process-local. */
public final class ExplicitCompetitionPush {
    private static final String PREFIX = "competition-push:";
    public static final ExplicitCompetitionPush INSTANCE = new ExplicitCompetitionPush();
    private PushTokenState balance = new PushTokenState();
    private String owner = "", ticket;
    private long reservedAt;
    private boolean attempted;

    private static String field(JsonObject payload, String key) {
        return payload != null && payload.has(key) && payload.get(key).isJsonPrimitive()
                ? payload.get(key).getAsString() : "";
    }

    public static boolean sourceFor(JsonObject payload, String linked) {
        return linked != null && !linked.isBlank() && linked.equalsIgnoreCase(field(payload, "minecraft_uuid"))
                && "source".equals(field(payload, "sync_scope")) && payload.has("world")
                && payload.get("world").isJsonObject() && !field(payload.getAsJsonObject("world"), "key").isBlank();
    }

    public synchronized void mirror(JsonObject payload, String linked, String body) {
        if (linked == null || linked.isBlank() || !linked.equalsIgnoreCase(field(payload, "minecraft_uuid"))) return;
        if (!linked.equalsIgnoreCase(owner)) {
            balance = new PushTokenState();
            owner = linked;
            ticket = null;
        }
        balance.applySyncResponse(body);
    }

    public synchronized String request(String linked, long now, Predicate<String> enqueue) {
        if (!CompetitionSyncSwitches.pushTokensEnabled()) return "Push Tokens are disabled.";
        if (linked == null || !linked.equalsIgnoreCase(owner) || owner.isEmpty()) return "Sync your linked account first.";
        String blocked = balance.blockedReason(now);
        if (blocked != null) return blocked;
        if (!balance.beginPush(now)) return "A Push Token sync is already pending.";
        ticket = PREFIX + UUID.randomUUID();
        reservedAt = now;
        attempted = false;
        boolean queued = false;
        try {
            queued = enqueue.test(ticket);
            return queued ? "Push Token sync queued." : "No eligible full source sync; no Push Token requested.";
        } finally {
            if (!queued) { balance.cancelPush(); ticket = null; }
        }
    }

    public static boolean isTicket(String key) { return key != null && key.startsWith(PREFIX); }

    public synchronized boolean claim(String key, JsonObject payload, String linked, long now) {
        if (ticket == null || !ticket.equals(key) || attempted || !CompetitionSyncSwitches.pushTokensEnabled()
                || !owner.equalsIgnoreCase(linked) || !sourceFor(payload, linked)
                || now < reservedAt || now - reservedAt >= PushTokenState.PENDING_TIMEOUT_MS) return false;
        attempted = true;
        return true;
    }

    public synchronized void finish(String key) {
        if (ticket != null && ticket.equals(key)) {
            balance.forcedPushDropped();
            ticket = null;
        }
    }
}
