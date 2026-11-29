package com.mmm.sync;

import com.google.gson.JsonObject;
import java.util.UUID;

final class QueuedSyncItem
{
    String id;
    SyncItemType type;
    String dedupeKey;
    String triggerReason;
    JsonObject payload;
    long createdAtMs;
    int retryCount;
    long lastRetryAtMs;
    long nextRetryAtMs;
    /** Sent with ?force=true: this is the sync a Push Token (/mmm push) asked for. Persisted with the queue. */
    boolean forcePush;

    QueuedSyncItem()
    {
    }

    static QueuedSyncItem create(SyncItemType type, String dedupeKey, JsonObject payload, long now)
    {
        return create(type, dedupeKey, payload, now, "unspecified");
    }

    static QueuedSyncItem create(SyncItemType type, String dedupeKey, JsonObject payload, long now, String triggerReason)
    {
        QueuedSyncItem item = new QueuedSyncItem();
        item.id = UUID.randomUUID().toString();
        item.type = type;
        item.dedupeKey = dedupeKey == null ? "" : dedupeKey;
        item.triggerReason = sanitizeTrigger(triggerReason);
        item.payload = payload == null ? new JsonObject() : payload.deepCopy();
        item.createdAtMs = now;
        item.retryCount = 0;
        item.lastRetryAtMs = 0L;
        item.nextRetryAtMs = 0L;
        return item;
    }

    boolean isValid()
    {
        return this.id != null
        && this.id.isBlank() == false
        && this.type != null
        && this.payload != null
        && this.createdAtMs > 0L
        && this.dedupeKey != null;
    }

    QueuedSyncItem copy()
    {
        QueuedSyncItem item = new QueuedSyncItem();
        item.id = this.id;
        item.type = this.type;
        item.dedupeKey = this.dedupeKey;
        item.triggerReason = this.triggerReason == null ? "legacy queue item" : this.triggerReason;
        item.payload = this.payload == null ? null : this.payload.deepCopy();
        item.createdAtMs = this.createdAtMs;
        item.retryCount = this.retryCount;
        item.lastRetryAtMs = this.lastRetryAtMs;
        item.nextRetryAtMs = this.nextRetryAtMs;
        item.forcePush = this.forcePush;
        return item;
    }

    String summary()
    {
        return this.type
                + (this.dedupeKey == null || this.dedupeKey.isBlank() ? "" : " [" + this.dedupeKey + "]")
                + " trigger=" + sanitizeTrigger(this.triggerReason);
    }

    private static String sanitizeTrigger(String triggerReason)
    {
        if (triggerReason == null || triggerReason.isBlank())
        {
            return "unspecified";
        }
        return triggerReason.trim();
    }
}
