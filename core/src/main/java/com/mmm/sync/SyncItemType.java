package com.mmm.sync;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Objects;

public enum SyncItemType
{
    CLOUD_LIVE_STATE,
    CLOUD_FINISHED_SESSION,
    PLAYER_TOTAL_DIGS,
    WEBSITE_LINK_CLAIM;

    boolean supersedes(QueuedSyncItem old, String key, JsonObject payload)
    {
        if (this != WEBSITE_LINK_CLAIM || old.type != this || Objects.equals(key, old.dedupeKey)
                || payload == null || old.payload == null) return false;
        JsonElement uuid = payload.get("minecraft_uuid");
        return uuid != null && uuid.isJsonPrimitive() && !uuid.getAsString().isEmpty()
                && uuid.equals(old.payload.get("minecraft_uuid"));
    }
}
