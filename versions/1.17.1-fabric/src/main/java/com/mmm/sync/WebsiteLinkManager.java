package com.mmm.sync;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mmm.MMM;
import com.mmm.config.Configs;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.client.MinecraftClient;

public final class WebsiteLinkManager
{
    private static final AtomicReference<LinkState> STATE = new AtomicReference<>(LinkState.idle());
    private static final DateTimeFormatter RETRY_TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private WebsiteLinkManager()
    {
    }

    public static LinkState getState()
    {
        return STATE.get();
    }

    public static void reset()
    {
        STATE.set(LinkState.idle());
    }

    static void invalidatePersistedLink(String detail)
    {
        Configs.websiteLinkedMinecraftUuid = "";
        Configs.websiteLinkedMinecraftUsername = "";
        Configs.websiteSyncToken = "";
        Configs.websiteLinkedAtMs = 0L;
        Configs.clearSourceSyncCooldowns();
        Configs.saveToFile();
        STATE.set(LinkState.error(detail == null || detail.isBlank()
                ? "Website link expired. Generate a new mod link code."
                : detail));
    }

    public static boolean hasPersistedLink()
    {
        return Configs.websiteLinkedMinecraftUuid != null
                && Configs.websiteLinkedMinecraftUuid.isBlank() == false
                && Configs.websiteSyncToken != null
                && Configs.websiteSyncToken.isBlank() == false;
    }

    public static String getPersistedUsername()
    {
        return Configs.websiteLinkedMinecraftUsername == null ? "" : Configs.websiteLinkedMinecraftUsername;
    }

    public static long getPersistedLinkedAtMs()
    {
        return Configs.websiteLinkedAtMs;
    }

    public static boolean isCurrentPlayerLinked()
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null || hasPersistedLink() == false)
        {
            return false;
        }

        return accountUuid(client).equalsIgnoreCase(Configs.websiteLinkedMinecraftUuid);
    }

    /** The launcher account, independent of the server's player entity. */
    public static String accountUuid(MinecraftClient client)
    {
        var session = client == null ? null : client.getSession();
        if (session == null || session.getUuid() == null || session.getUuid().isBlank()) return "";
        var uuid = session.getProfile().getId();
        return uuid == null || (uuid.getMostSignificantBits() == 0 && uuid.getLeastSignificantBits() == 0) ? "" : uuid.toString();
    }

    static SyncSendResult accountError(JsonObject payload, boolean claim, String current, String linked)
    {
        if (current == null || current.isBlank())
            return SyncSendResult.retry(-1, "Minecraft account is unavailable.", "");
        if (!current.equalsIgnoreCase(payloadString(payload, "minecraft_uuid"))
                || (claim && !current.equalsIgnoreCase(payloadString(payload, "minecraftUuid")))
                || (!claim && !current.equalsIgnoreCase(linked)))
            return SyncSendResult.drop(409, "Saved request does not belong to the current account.", "");
        return null;
    }

    public static void claimCode(String rawCode)
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null)
        {
            STATE.set(LinkState.error("Join a world or server before linking."));
            return;
        }

        String code = sanitizeCode(rawCode);
        if (code.length() < 6)
        {
            STATE.set(LinkState.error("Enter a valid link code from the website."));
            return;
        }

        JsonObject payload = buildPayload(client, code);
        String uuid = payload.get("minecraft_uuid").getAsString();
        if (uuid.isEmpty())
        {
            STATE.set(LinkState.error("No Minecraft account ID is available from the launcher."));
            return;
        }
        STATE.set(LinkState.submitting(code));
        SyncQueueManager.enqueueWebsiteLinkClaim("website-link|" + uuid + "|" + code, payload);
        SyncQueueManager.forceFlush("website link request");
    }

    static void onQueued(JsonObject payload)
    {
        STATE.set(LinkState.queued(extractCode(payload), "Link request saved locally. MMM will retry automatically."));
    }

    static void onQueueSuccess(JsonObject payload, String responseBody)
    {
        String linkedUsername = extractUsername(responseBody);
        String syncToken = extractSyncToken(responseBody);
        if (syncToken.isBlank())
        {
            STATE.set(LinkState.error("The website did not return a sync credential. Generate a new link code."));
            return;
        }
        if (persistLink(payload, linkedUsername, syncToken) == false)
        {
            STATE.set(LinkState.error("The link response does not belong to the current Minecraft account."));
            return;
        }
        STATE.set(LinkState.success(linkedUsername));
        MinecraftClient client = MinecraftClient.getInstance();
        client.execute(() -> {
            SyncQueueManager.updateGameMode(client);
            CloudSyncManager.requestPersonalSync();
            CloudSyncManager.requestScheduledSync("website link completed");
        });
    }

    static void onQueueRetry(int statusCode, long nextRetryAtMs)
    {
        String retryLabel = nextRetryAtMs > 0L ? RETRY_TIME_FORMATTER.format(Instant.ofEpochMilli(nextRetryAtMs)) : "soon";
        String reason = statusCode == 429 ? "Too many link attempts."
                : statusCode > 0 ? "Website returned HTTP " + statusCode + "." : "Website could not be reached.";
        STATE.set(LinkState.queued("", reason + " Next retry at " + retryLabel + "."));
    }

    static void onQueueDropped(String detail)
    {
        STATE.set(LinkState.error(detail == null || detail.isBlank() ? "Could not claim link code." : detail));
    }

    static void addUploaderIdentity(JsonObject payload, MinecraftClient client)
    {
        payload.addProperty("minecraft_uuid", accountUuid(client));
        payload.addProperty("username", resolveUsername(client));
    }

    private static JsonObject buildPayload(MinecraftClient client, String code)
    {
        JsonObject payload = new JsonObject();
        addUploaderIdentity(payload, client);
        payload.addProperty("code", code);
        payload.add("minecraftUuid", payload.get("minecraft_uuid"));
        payload.addProperty("clientId", Configs.cloudClientId);
        payload.addProperty("client_id", Configs.cloudClientId);
        return payload;
    }

    private static String extractCode(JsonObject payload)
    {
        return payload != null && payload.has("code") ? payload.get("code").getAsString() : "";
    }

    private static String extractUsername(String body)
    {
        try
        {
            JsonObject object = new JsonParser().parse(body).getAsJsonObject();
            if (object.has("username") && object.get("username").isJsonPrimitive())
            {
                return object.get("username").getAsString();
            }
        }
        catch (Exception e)
        {
            MMM.LOGGER.warn("[MMM_SYNC] failed to parse website link response username: {}", e.getMessage());
        }

        return "";
    }

    private static String extractSyncToken(String body)
    {
        try
        {
            JsonObject object = new JsonParser().parse(body).getAsJsonObject();
            if (object.has("syncToken") && object.get("syncToken").isJsonPrimitive())
            {
                return object.get("syncToken").getAsString().trim();
            }
        }
        catch (Exception e)
        {
            MMM.LOGGER.warn("[MMM_SYNC] failed to parse website sync credential: {}", e.getMessage());
        }

        return "";
    }

    private static String resolveUsername(MinecraftClient client)
    {
        var session = client == null ? null : client.getSession();
        return session == null || session.getUsername() == null ? "" : session.getUsername();
    }

    private static String sanitizeCode(String rawCode)
    {
        return rawCode == null ? "" : rawCode.toUpperCase().replaceAll("[^A-Z0-9]", "");
    }

    private static boolean persistLink(JsonObject payload, String linkedUsername, String syncToken)
    {
        String nextUuid = accountUuid(MinecraftClient.getInstance());
        if (accountError(payload, true, nextUuid, null) != null) return false;

        String payloadUsername = payloadString(payload, "username");
        String nextUsername = linkedUsername == null || linkedUsername.isBlank() ? payloadUsername : linkedUsername;
        boolean identityChanged = nextUuid.equalsIgnoreCase(Configs.websiteLinkedMinecraftUuid) == false
                || nextUsername.equalsIgnoreCase(Configs.websiteLinkedMinecraftUsername) == false;
        Configs.websiteLinkedMinecraftUuid = nextUuid;
        Configs.websiteLinkedMinecraftUsername = nextUsername;
        Configs.websiteSyncToken = syncToken == null ? "" : syncToken.trim();
        Configs.websiteLinkedAtMs = System.currentTimeMillis();
        Configs.Generic.WEBSITE_SYNC_ENABLED.setBooleanValue(true);
        if (identityChanged)
        {
            Configs.websiteGlobalTotalBlocks = 0L;
            Configs.websiteGlobalTotalUpdatedAtMs = 0L;
            Configs.websiteLastSuccessfulSyncMs = 0L;
            Configs.clearSourceSyncCooldowns();
            SyncQueueManager.discardMiningItemsForOtherPlayers(nextUuid);
        }
        Configs.saveToFile();
        return true;
    }

    private static String payloadString(JsonObject payload, String key)
    {
        if (payload == null || key == null || payload.has(key) == false || payload.get(key).isJsonPrimitive() == false)
        {
            return "";
        }
        try
        {
            String value = payload.get(key).getAsString();
            return value == null ? "" : value.trim();
        }
        catch (RuntimeException ignored)
        {
            return "";
        }
    }

    public record LinkState(Status status, String code, String detail, String linkedUsername)
    {
        public static LinkState idle()
        {
            return new LinkState(Status.IDLE, "", "", "");
        }

        public static LinkState submitting(String code)
        {
            return new LinkState(Status.SUBMITTING, code, "Saving link request and attempting claim...", "");
        }

        public static LinkState queued(String code, String detail)
        {
            return new LinkState(Status.QUEUED, code == null ? "" : code, detail == null ? "" : detail, "");
        }

        public static LinkState success(String linkedUsername)
        {
            String detail = linkedUsername == null || linkedUsername.isBlank()
                    ? "Website link completed."
                    : "Website link completed for " + linkedUsername + ".";
            return new LinkState(Status.SUCCESS, "", detail, linkedUsername == null ? "" : linkedUsername);
        }

        public static LinkState error(String detail)
        {
            return new LinkState(Status.ERROR, "", detail, "");
        }
    }

    public enum Status
    {
        IDLE,
        SUBMITTING,
        QUEUED,
        SUCCESS,
        ERROR
    }
}
