package com.mmm.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Push Tokens: only the item /mmm push queued is forced, and that survives replacement and restarts. */
class PendingSyncQueueForcePushTest
{
    @TempDir
    Path tempDir;

    private PendingSyncQueue newQueue(String name)
    {
        PendingSyncQueue queue = new PendingSyncQueue(
                this.tempDir.resolve(name),
                item -> SyncSendResult.success(200, "{}"),
                new PendingSyncQueue.Listener() {});
        queue.initialize();
        return queue;
    }

    @Test
    void anOlderQueuedSessionIsNeverForced()
    {
        PendingSyncQueue queue = newQueue("older.json");
        queue.enqueue(SyncItemType.CLOUD_FINISHED_SESSION, "old-session", new JsonObject(), false, "finished session");
        queue.enqueue(SyncItemType.CLOUD_LIVE_STATE, "cloud-live-state", new JsonObject(), true, "push token", true);

        QueuedSyncItem older = queue.snapshotItemsForTests().stream()
                .filter(item -> item.type == SyncItemType.CLOUD_FINISHED_SESSION).findFirst().orElseThrow();
        QueuedSyncItem pushed = queue.snapshotItemsForTests().stream()
                .filter(item -> item.type == SyncItemType.CLOUD_LIVE_STATE).findFirst().orElseThrow();
        assertFalse(older.forcePush);
        assertTrue(pushed.forcePush);
        queue.shutdown();
    }

    @Test
    void aNewerLivePayloadDoesNotDropTheForce()
    {
        PendingSyncQueue queue = newQueue("replace.json");
        JsonObject newer = new JsonObject();
        newer.addProperty("total", 200L);
        queue.enqueue(SyncItemType.CLOUD_LIVE_STATE, "cloud-live-state", new JsonObject(), true, "push token", true);
        queue.enqueue(SyncItemType.CLOUD_LIVE_STATE, "cloud-live-state", newer, true, "live state");

        assertEquals(1, queue.snapshotItemsForTests().size());
        QueuedSyncItem item = queue.snapshotItemsForTests().get(0);
        assertTrue(item.forcePush);
        assertEquals(200L, item.payload.get("total").getAsLong());
        queue.shutdown();
    }

    @Test
    void replayOfOfflinePushUsesCapturedEligibleTotalNotLaterOffsets()
    {
        Path queueFile = tempDir.resolve("offline.json");
        Path offsetFile = tempDir.resolve("excluded.properties");
        ExcludedMiningOffsets offsets = new ExcludedMiningOffsets(offsetFile);
        offsets.record("player", "world", "stone");
        JsonObject payload = com.google.gson.JsonParser.parseString(
                "{\"minecraft_uuid\":\"player\",\"username\":\"Alice\",\"current_world_totals\":{\"total_blocks\":11}}")
                .getAsJsonObject();
        ExcludedMiningEvidence.preparePayload(payload, offsets, "world", 11L);
        PendingSyncQueue offline = new PendingSyncQueue(queueFile,
                item -> SyncSendResult.retry(-1, "offline", ""), new PendingSyncQueue.Listener() {});
        offline.initialize();
        offline.enqueue(SyncItemType.CLOUD_LIVE_STATE, "live", payload, true, "push token", true);
        offline.requestFlush("offline");
        offline.shutdown();

        offsets.record("player", "world", "stone");
        offsets.flush();
        assertEquals(9L, new ExcludedMiningOffsets(offsetFile).adjustTotal("player", "world", 11L));
        java.util.concurrent.atomic.AtomicReference<QueuedSyncItem> sent = new java.util.concurrent.atomic.AtomicReference<>();
        PendingSyncQueue restarted = new PendingSyncQueue(queueFile, item -> {
            sent.set(item);
            return SyncSendResult.success(200, "{}");
        }, new PendingSyncQueue.Listener() {});
        restarted.initialize();
        restarted.forceFlush("manual retry");
        restarted.shutdown();
        assertTrue(sent.get().forcePush);
        assertEquals(10L, sent.get().payload.getAsJsonObject("current_world_totals").get("total_blocks").getAsLong());
    }

    @Test
    void theForceSurvivesARestart()
    {
        PendingSyncQueue first = newQueue("restart.json");
        first.enqueue(SyncItemType.CLOUD_LIVE_STATE, "cloud-live-state", new JsonObject(), true, "push token", true);
        first.shutdown();

        PendingSyncQueue reopened = newQueue("restart.json");
        assertTrue(reopened.snapshotItemsForTests().get(0).forcePush);
        reopened.shutdown();
    }
}
