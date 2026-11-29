package com.mmm.sync;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Instant;

/**
 * Push Token balance mirrored from the website (pushTokens, lastPushTokenUsedAt) and the one-shot
 * "force" request for the next website sync.
 *
 * Using a token sends the next sync to {@code /api/mmm-sync?force=true}. The website spends the token
 * only if the once-per-UTC-day source limit blocked that sync, at most one per hour, and never resets
 * the regular daily timer. The website is authoritative; this class only mirrors its answer.
 * Thread-safe (synchronized).
 */
public final class PushTokenState
{
    public static final long COOLDOWN_MS = 60L * 60L * 1000L;

    private static final PushTokenState INSTANCE = new PushTokenState();

    private int pushTokens;
    private long lastPushTokenUsedAtMs;
    private long availableAtMs;
    private boolean forceArmed;
    private String lastRejection;

    public static PushTokenState get()
    {
        return INSTANCE;
    }

    /** Updates the mirror from a sync response body; fields that are absent are left unchanged. */
    public synchronized void applySyncResponse(String responseBody)
    {
        JsonObject body = parseObject(responseBody);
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
        // Any successful response ends the forced attempt, so a token can never be spent later by a
        // sync the player did not ask to force. If the daily limit was not used yet, the sync simply
        // went through normally and no token was spent.
        if (forceArmed)
        {
            forceArmed = false;
            lastRejection = body.has("push_token_rejected") && body.get("push_token_rejected").isJsonPrimitive()
                    ? body.get("push_token_rejected").getAsString()
                    : null;
        }
    }

    /** Why a token cannot be used right now, or null if it can. */
    public synchronized String blockedReason(long nowMs)
    {
        if (forceArmed)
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

    /** Arms the next sync as a forced push. Returns false (and arms nothing) if a token cannot be used. */
    public synchronized boolean arm(long nowMs)
    {
        if (blockedReason(nowMs) != null)
        {
            return false;
        }
        forceArmed = true;
        lastRejection = null;
        return true;
    }

    /** The endpoint for the next sync: adds {@code force=true} while a forced push is armed. */
    public synchronized String endpointFor(String endpoint)
    {
        if (forceArmed == false || endpoint == null || endpoint.isBlank())
        {
            return endpoint;
        }
        return endpoint + (endpoint.contains("?") ? "&" : "?") + "force=true";
    }

    /** Drops an armed request that could not be sent (e.g. the item was discarded). */
    public synchronized void disarm()
    {
        forceArmed = false;
    }

    public synchronized boolean isArmed()
    {
        return forceArmed;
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
        forceArmed = false;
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
