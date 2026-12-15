package com.mmm.sync;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RankProjectionLedgerTest {
    @Test void sourceSuccessAloneIsNotAnUploaderReceipt() {
        JsonObject result = new JsonObject();
        result.addProperty("accepted_public_totals", true);
        assertFalse(RankProjectionLedger.accepted(result));
        result.addProperty("rank_progress_accepted", "true");
        assertFalse(RankProjectionLedger.accepted(result));
        result.addProperty("rank_progress_accepted", false);
        assertFalse(RankProjectionLedger.accepted(result));
        result.addProperty("rank_progress_accepted", true);
        assertTrue(RankProjectionLedger.accepted(result));
        result.addProperty("accepted_public_totals", false);
        assertFalse(RankProjectionLedger.accepted(result));
    }
    @Test void migrates5hekelSnapshotWithoutCountingConfirmedTwice() {
        JsonObject old = new JsonObject(), mined = new JsonObject(), ack = new JsonObject();
        old.addProperty("website", 31198912);
        old.addProperty("pending", 254305);
        old.addProperty("confirmed", 198147);
        mined.addProperty("A", 585771); mined.addProperty("B", 233484); mined.addProperty("C", 75207);
        ack.addProperty("A", 561352); ack.addProperty("B", 201745); ack.addProperty("C", 75207);
        old.add("minedByWorld", mined); old.add("acknowledgedByWorld", ack);
        RankProjectionLedger v = RankProjectionLedger.load(old);
        assertEquals(56158, v.pending());
        assertEquals(31255070, v.total());
        assertEquals(10931, 31266000 - v.total() + 1);
        assertEquals(v.total(), RankProjectionLedger.load(v.save()).total());
    }

    @Test void receiptAndPublicationCanArriveInEitherOrder() {
        for (boolean publishedFirst : new boolean[]{false, true}) {
            RankProjectionLedger v = new RankProjectionLedger();
            v.mined("A"); v.reconcile(100); v.mined("B");
            JsonObject upload = v.receipt("A"); v.mined("A");
            if (publishedFirst) v.reconcile(101);
            v.acknowledge(upload);
            if (!publishedFirst) v.reconcile(101);
            assertEquals(103, v.total());
            v = RankProjectionLedger.load(v.save());
            v.acknowledge(upload);
            assertEquals(2, v.pending());
            v.acknowledge(v.receipt("A")); v.acknowledge(upload);
            assertEquals(1, v.pending());
            v.reconcile(90); assertEquals(91, v.total());
        }
    }

    @Test void ignoresStaleReceiptsAfterResetAndUnrelatedWebsiteGrowth() {
        RankProjectionLedger a = new RankProjectionLedger(), b = new RankProjectionLedger();
        a.mined("A"); b.mined("A"); b.reconcile(10); b.reconcile(500);
        b.acknowledge(a.receipt("A")); assertEquals(1, b.pending());
        JsonObject forged = b.receipt("A"); forged.addProperty("mined", 100);
        b.acknowledge(forged); assertEquals(1, b.pending());
    }

    @Test void oldUnscopedCacheDoesNotConsumeNewMining() {
        JsonObject old = new JsonObject(); old.addProperty("website", 100); old.addProperty("pending", 5);
        RankProjectionLedger v = RankProjectionLedger.load(old);
        v.mined("B"); v.reconcile(200);
        assertEquals(201, v.total());
    }

    @Test void legacyQueueReceiptCannotRetireMiningAfterMigration() {
        JsonObject old = new JsonObject(), mined = new JsonObject();
        old.addProperty("website", 100); old.addProperty("pending", 4);
        mined.addProperty("A", 4); old.add("minedByWorld", mined);
        RankProjectionLedger v = RankProjectionLedger.load(old);
        v.mined("A");
        JsonObject legacy = new JsonObject(); legacy.addProperty("world", "A"); legacy.addProperty("mined", 5);
        v.acknowledge(legacy); assertEquals(5, v.pending());
        legacy.addProperty("mined", 4); v.acknowledge(legacy);
        assertEquals(1, v.pending());
        v = RankProjectionLedger.load(v.save()); v.acknowledge(legacy);
        assertEquals(1, v.pending());
    }

    @Test void reorderedUploadsAndRestartsAcrossWorldsConserveEveryUnsyncedBlock() {
        java.util.Random rng = new java.util.Random(20261205);
        java.util.List<JsonObject> requests = new java.util.ArrayList<>();
        long[] counts = new long[4], credits = new long[4];
        long published = 100;
        RankProjectionLedger v = new RankProjectionLedger();
        v.reconcile(published);
        for (int i = 0; i < 3000; i++) {
            int world = rng.nextInt(counts.length);
            String key = Integer.toString(world);
            switch (rng.nextInt(7)) {
                case 0: case 1: case 2: v.mined(key); counts[world]++; break;
                case 3: requests.add(v.receipt(key)); break;
                case 4:
                    if (!requests.isEmpty()) {
                        JsonObject upload = requests.get(rng.nextInt(requests.size()));
                        int w = upload.get("world").getAsInt();
                        credits[w] = Math.max(credits[w], upload.get("mined").getAsLong());
                        v.acknowledge(upload);
                    }
                    break;
                case 5: v = RankProjectionLedger.load(v.save()); break;
                default: published = rng.nextInt(10000); v.reconcile(published);
            }
            long expected = published;
            for (int w = 0; w < counts.length; w++) expected += counts[w] - credits[w];
            assertEquals(expected, v.total(), "operation " + i);
        }
    }
}
