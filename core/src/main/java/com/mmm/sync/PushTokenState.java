package com.mmm.sync;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Instant;

/**
 * Push Token balance mirrored from the website (pushTokens, lastPushTokenUsedAt) and whether a
 * Push Token sync is waiting to be answered.
 *
 * The force itself lives on ONE queue item ({@code QueuedSyncItem.forcePush}): only the sync that
 * /mmm push queued is sent to {@code /api/mmm-sync?force=true}, and only that item's answer completes
 * the push. Other queued syncs are never forced and never clear the pending push. The website spends a
 * token only if the once-per-UTC-day source limit blocked that sync, at most one per hour, and never
 * resets the regular daily timer. The website is authoritative; this class only mirrors its answer.
 * Thread-safe (synchronized).
 */
public final class PushTokenState
{
    public static final long COOLDOWN_MS = 60L * 60L * 1000L;
    /** A push still unanswered after this long (e.g. its item was discarded) no longer blocks /mmm push. */
    public static final long PENDING_TIMEOUT_MS = 15L * 60L * 1000L;

    private static final PushTokenState INSTANCE = new PushTokenState();

    private int pushTokens;
    private long lastPushTokenUsedAtMs;
    private long availableAtMs;
    private boolean pushPending;
    private long pushPendingSinceMs;
    private String lastRejection;

    public static PushTokenState get()
    {
        return INSTANCE;
    }

    /** Updates the balance mirror from any sync response; fields that are absent are left unchanged. */
    public synchronized void applySyncResponse(String responseBody)
    {
        mirror(parseObject(responseBody));
    }

    /** The Push Token sync itself was answered: mirror the balance and finish the pending push. */
    public synchronized void completeForcedPush(String responseBody)
    {
        JsonObject body = parseObject(responseBody);
        mirror(body);
        pushPending = false;
        lastRejection = body != null && body.has("push_token_rejected") && body.get("push_token_rejected").isJsonPrimitive()
                ? body.get("push_token_rejected").getAsString()
                : null;
    }

    /** The Push Token sync was dropped without an answer (e.g. discarded by the queue). */
    public synchronized void forcedPushDropped()
    {
        pushPending = false;
    }

    private void mirror(JsonObject body)
    {
        if (body == null)
        {
            return;
        }
        if (body.has("push_tokens") && body.get("push_tokens").isJsonPrimitive())
        {
            pushTokens = Math.max(0, body.get("push_tokens").getAsInt());
        }
        if (body.has("last_push_token_used_at"))
        {
            lastPushTokenUsedAtMs = parseInstant(body.get("last_push_token_used_at"));
        }
        if (body.has("push_token_available_at"))
        {
            availableAtMs = parseInstant(body.get("push_token_available_at"));
        }
    }

    /** Why a token cannot be used right now, or null if it can. */
    public synchronized String blockedReason(long nowMs)
    {
        if (pushPending && nowMs - pushPendingSinceMs >= PENDING_TIMEOUT_MS)
        {
            pushPending = false;
        }
        if (pushPending)
        {
            return "A Push Token sync is already waiting to be sent.";
        }
        if (pushTokens <= 0)
        {
            return "You have no Push Tokens. Buy them in the MMM store.";
        }
        long nextUse = nextUseAtMs();
        if (nextUse > nowMs)
        {
            long minutes = Math.max(1L, (nextUse - nowMs + 59_999L) / 60_000L);
            return "You can use your next Push Token in " + minutes + " min.";
        }
        return null;
    }

    /**
     * Reserves a Push Token sync. Returns false (and reserves nothing) if a token cannot be used.
     * The caller then queues exactly one sync with {@code forcePush = true}.
     */
    public synchronized boolean beginPush(long nowMs)
    {
        if (blockedReason(nowMs) != null)
        {
            return false;
        }
        pushPending = true;
        pushPendingSinceMs = nowMs;
        lastRejection = null;
        return true;
    }

    /** Cancels a reserved push that could not be queued. */
    public synchronized void cancelPush()
    {
        pushPending = false;
    }

    public synchronized boolean isPushPending()
    {
        return pushPending;
    }

    /** The endpoint for a forced queue item: adds {@code force=true}. */
    public static String withForce(String endpoint)
    {
        if (endpoint == null || endpoint.isBlank())
        {
            return endpoint;
        }
        return endpoint + (endpoint.contains("?") ? "&" : "?") + "force=true";
    }

    public synchronized int pushTokens()
    {
        return pushTokens;
    }

    public synchronized long lastPushTokenUsedAtMs()
    {
        return lastPushTokenUsedAtMs;
    }

    public synchronized String lastRejection()
    {
        return lastRejection;
    }

    private long nextUseAtMs()
    {
        long fromLastUse = lastPushTokenUsedAtMs > 0L ? lastPushTokenUsedAtMs + COOLDOWN_MS : 0L;
        return Math.max(fromLastUse, availableAtMs);
    }

    synchronized void resetForTests()
    {
        pushTokens = 0;
        lastPushTokenUsedAtMs = 0L;
        availableAtMs = 0L;
        pushPending = false;
        lastRejection = null;
    }

    private static JsonObject parseObject(String body)
    {
        if (body == null || body.isBlank())
        {
            return null;
        }
        try
        {
            // new JsonParser().parse works with the older Gson bundled with Minecraft 1.17.
            @SuppressWarnings("deprecation")
            JsonElement element = new JsonParser().parse(body);
            return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
        }
        catch (RuntimeException error)
        {
            return null;
        }
    }

    private static long parseInstant(JsonElement value)
    {
        if (value == null || value.isJsonNull() || value.isJsonPrimitive() == false)
        {
            return 0L;
        }
        try
        {
            return Instant.parse(value.getAsString()).toEpochMilli();
        }
        catch (RuntimeException error)
        {
            return 0L;
        }
    }
}
