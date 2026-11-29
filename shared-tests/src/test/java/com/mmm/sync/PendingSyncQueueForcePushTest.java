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
