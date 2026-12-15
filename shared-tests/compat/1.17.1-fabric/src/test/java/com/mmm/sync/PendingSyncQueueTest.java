package com.mmm.sync;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PendingSyncQueueTest
{
    @TempDir
    Path tempDir;

    @Test
    void replacedUploadDeliversItsOwnRankReceiptBeforeSendingReplacement() throws Exception
    {
        assertReplacementCallbacks(SyncSendResult.success(200, "older receipt"),
                List.of("send 100", "success 100: older receipt, pending 1", "send 200",
                        "success 200: newer receipt, pending 0"));
    }

    @Test
    void replacedUploadDropDoesNotDropReplacement() throws Exception
    {
        assertReplacementCallbacks(SyncSendResult.drop(422, "invalid older payload", ""),
                List.of("send 100", "send 200", "success 200: newer receipt, pending 0"));
    }

    private void assertReplacementCallbacks(SyncSendResult olderResult, List<String> expected) throws Exception
    {
        CountDownLatch finished = new CountDownLatch(1);
        List<String> events = new ArrayList<>();
        AtomicReference<PendingSyncQueue> queueRef = new AtomicReference<>();
        JsonObject newer = new JsonObject();
        newer.addProperty("total", 200);
        PendingSyncQueue queue = new PendingSyncQueue(tempDir.resolve("replacement.json"), item -> {
            int total = item.payload.get("total").getAsInt();
            events.add("send " + total);
            if (total == 100)
            {
                // Replace the queued payload while this send still owns the older snapshot.
                queueRef.get().enqueue(item.type, item.dedupeKey, newer, true);
                return olderResult;
            }
            return SyncSendResult.success(200, "newer receipt");
        }, new PendingSyncQueue.Listener() {
            @Override
            public void onItemSucceeded(QueuedSyncItem item, SyncSendResult result, PendingSyncQueue.Snapshot snapshot)
            {
                events.add("success " + item.payload.get("total").getAsInt() + ": " + result.responseBody()
                        + ", pending " + snapshot.queueSize());
                if (snapshot.lastSuccessfulSyncAtMs() == 0L) events.add("missing success timestamp");
            }

            @Override
            public void onItemDropped(QueuedSyncItem item, SyncSendResult result, PendingSyncQueue.Snapshot snapshot)
            {
                events.add("drop " + item.payload.get("total").getAsInt());
            }

            @Override
            public void onFlushFinished(String reason, PendingSyncQueue.Snapshot snapshot)
            {
                finished.countDown();
            }
        });
        queueRef.set(queue);
        try
        {
            queue.initialize();
            JsonObject older = new JsonObject();
            older.addProperty("total", 100);
            queue.enqueue(SyncItemType.CLOUD_LIVE_STATE, "live", older, true);
            queue.requestFlush("replacement test");
            assertTrue(finished.await(5, TimeUnit.SECONDS), "Flush did not finish");
            assertEquals(expected, events);
        }
        finally
        {
            queue.shutdown();
        }
    }

    @Test
    void replacingLiveStateKeepsOnlyTheNewestPayload()
    {
        PendingSyncQueue queue = new PendingSyncQueue(
                this.tempDir.resolve("queue.json"),
                item -> SyncSendResult.success(200, "{}"),
                new PendingSyncQueue.Listener() {});
        queue.initialize();

        JsonObject stale = new JsonObject();
        stale.addProperty("total", 100L);
        JsonObject fresh = new JsonObject();
        fresh.addProperty("total", 200L);

        queue.enqueue(SyncItemType.CLOUD_LIVE_STATE, "cloud-live-state", stale, true);
        queue.enqueue(SyncItemType.CLOUD_LIVE_STATE, "cloud-live-state", fresh, true);

        assertEquals(1, queue.snapshotItemsForTests().size());
        assertEquals(200L, queue.snapshotItemsForTests().get(0).payload.get("total").getAsLong());
        queue.shutdown();
    }

    @Test
    void freshLiveStateIsDeliveredBeforeOlderFinishedSessions() throws Exception
    {
        List<SyncItemType> delivered = Collections.synchronizedList(new ArrayList<>());
        CountDownLatch deliveredBoth = new CountDownLatch(2);
        PendingSyncQueue queue = new PendingSyncQueue(
                this.tempDir.resolve("priority-queue.json"),
                item -> {
                    delivered.add(item.type);
                    deliveredBoth.countDown();
                    return SyncSendResult.success(200, "{}");
                },
                new PendingSyncQueue.Listener() {});
        queue.initialize();

        queue.enqueue(SyncItemType.CLOUD_FINISHED_SESSION, "old-session", new JsonObject(), false);
        queue.enqueue(SyncItemType.CLOUD_LIVE_STATE, "cloud-live-state", new JsonObject(), true);
        queue.requestFlush("test");

        org.junit.jupiter.api.Assertions.assertTrue(deliveredBoth.await(2, TimeUnit.SECONDS));
        assertEquals(List.of(SyncItemType.CLOUD_LIVE_STATE, SyncItemType.CLOUD_FINISHED_SESSION), delivered);
        queue.shutdown();
    }
}
