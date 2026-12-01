package com.mmm.sync;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class ExcludedMiningEvidenceTest
{
    @TempDir Path dir;
    private static final String PLAYER = "aa-bb";
    private static final String WORLD = "server_a";

    @Test
    void concurrentFlushesKeepNewHitsInMemoryAndOnDisk() throws Exception
    {
        Path file = dir.resolve("concurrent");
        ExcludedMiningOffsets offsets = new ExcludedMiningOffsets(file);
        var executor = java.util.concurrent.Executors.newSingleThreadExecutor();
        try
        {
            offsets.record(PLAYER, WORLD, "stone");
            var writer = executor.submit(() -> { for (int i = 0; i < 100; i++) offsets.flush(); });
            for (int i = 1; i <= 5000; i++)
            {
                offsets.record(PLAYER, WORLD, "stone");
                assertEquals(0, offsets.adjustTotal(PLAYER, WORLD, i + 1));
            }
            writer.get(10, java.util.concurrent.TimeUnit.SECONDS);
            offsets.flush();
            assertEquals(1, new ExcludedMiningOffsets(file).adjustBlock(PLAYER, WORLD, "stone", 5002));
        }
        finally { executor.shutdownNow(); }
    }

    @Test
    void lateRawStatsAfterRestartKeepValidBlocksAndIsolateWorldsAndAccounts()
    {
        Path file = dir.resolve("offsets");
        ExcludedMiningOffsets writing = new ExcludedMiningOffsets(file);
        writing.record(PLAYER, WORLD, "stone");
        writing.record(PLAYER, WORLD, "dirt");
        writing.record(PLAYER, "another", "stone");
        writing.record("ccdd", WORLD, "stone");
        writing.flush();
        ExcludedMiningOffsets reading = new ExcludedMiningOffsets(file);

        Map<String, Long> raw = new HashMap<>(Map.of("stone", 9L, "dirt", 1L, "sand", 2L));
        ExcludedMiningEvidence.filterRawBlocks(reading, "AABB", WORLD, raw);
        assertEquals(Map.of("stone", 8L, "sand", 2L), raw);
        assertEquals(10, reading.adjustTotal(PLAYER, WORLD, 12));
        assertEquals(11, reading.adjustTotal("ccdd", WORLD, 12));
        assertEquals(11, reading.adjustTotal(PLAYER, "another", 12));
        assertEquals(12, reading.adjustTotal("ccdd", "another", 12));
        assertEquals(0, reading.adjustTotal(PLAYER, WORLD, 1));
    }

    @Test
    void sourceSyncProjectsUploaderOnlyAndPreservesAcceptedLifetimeAndSessions()
    {
        ExcludedMiningOffsets offsets = new ExcludedMiningOffsets(dir.resolve("offsets"));
        offsets.record(PLAYER, WORLD, "stone");
        offsets.record(PLAYER, WORLD, "stone");
        offsets.flush();
        JsonObject payload = new JsonParser().parse("""
                {"minecraft_uuid":"aa-bb","username":"Alice",
                 "current_world_totals":{"total_blocks":2},"player_total_digs":{"total_digs":2},
                 "lifetime_totals":{"total_blocks":50},"session":{"total_blocks":4},
                 "source_scan":{"player_total_digs":2,"raw_scan_evidence":{"player_total_digs":2}},
                 "source_leaderboards":[{"total_digs":302,"entries":[
                    {"username":"Alice","minecraft_uuid":"aabb","digs":2,"rank":2},
                    {"username":"Bob","digs":300,"rank":1}]},
                    {"total_digs":300,"entries":[{"username":"Alice","minecraft_uuid":"ccdd","digs":300}]}],
                 "server_player_block_breakdowns":{"players":[
                    {"username":"ALICE","total_count":5,"items":[{"block_id":"stone","count":2},{"block_id":"sand","count":3}]},
                    {"username":"Bob","total_count":5,"items":[{"block_id":"stone","count":5}]}]}}
                """).getAsJsonObject();
        String bob = payload.getAsJsonArray("source_leaderboards").get(0).getAsJsonObject()
                .getAsJsonArray("entries").get(1).toString();
        String bobBlocks = payload.getAsJsonObject("server_player_block_breakdowns")
                .getAsJsonArray("players").get(1).toString();
        ExcludedMiningEvidence.preparePayload(payload, offsets, WORLD, 2);
        assertEquals(0, payload.getAsJsonObject("current_world_totals").get("total_blocks").getAsLong());
        assertEquals(0, payload.getAsJsonObject("player_total_digs").get("total_digs").getAsLong());
        assertEquals(0, payload.getAsJsonObject("source_scan").get("player_total_digs").getAsLong());
        assertEquals(0, payload.getAsJsonObject("source_scan").getAsJsonObject("raw_scan_evidence").get("player_total_digs").getAsLong());
        assertEquals(50, payload.getAsJsonObject("lifetime_totals").get("total_blocks").getAsLong());
        assertEquals(4, payload.getAsJsonObject("session").get("total_blocks").getAsLong());
        JsonObject board = payload.getAsJsonObject("source_leaderboard");
        assertEquals(payload.getAsJsonArray("source_leaderboards").get(0), board);
        assertEquals(300, board.get("total_digs").getAsLong());
        assertEquals(0, board.getAsJsonArray("entries").get(0).getAsJsonObject().get("digs").getAsLong());
        assertEquals(bob, board.getAsJsonArray("entries").get(1).toString());
        assertEquals(300, payload.getAsJsonArray("source_leaderboards").get(1).getAsJsonObject().get("total_digs").getAsLong());
        JsonObject ownBlocks = payload.getAsJsonObject("server_player_block_breakdowns").getAsJsonArray("players").get(0).getAsJsonObject();
        assertEquals(3, ownBlocks.get("total_count").getAsLong());
        assertEquals(1, ownBlocks.getAsJsonArray("items").size());
        assertEquals(bobBlocks, payload.getAsJsonObject("server_player_block_breakdowns").getAsJsonArray("players").get(1).toString());
    }

    @Test
    void sparseRowsAndAbsentUploaderNameNeverMatchByAccident()
    {
        ExcludedMiningOffsets offsets = new ExcludedMiningOffsets(dir.resolve("offsets"));
        offsets.record(PLAYER, WORLD, "stone");
        offsets.flush();
        JsonObject payload = new JsonParser().parse("""
                {"minecraft_uuid":"aa-bb","source_leaderboards":[{"entries":[
                 {},null,{"username":null,"digs":4},{"minecraft_uuid":"aabb","digs":5}],"total_digs":9}],
                 "server_player_block_breakdowns":{"players":[null,{},{"username":null,"items":[]}]}}
                """).getAsJsonObject();
        ExcludedMiningEvidence.preparePayload(payload, offsets, WORLD, 0L);
        JsonObject board = payload.getAsJsonObject("source_leaderboard");
        assertEquals(8, board.get("total_digs").getAsLong());
        assertEquals(4, board.getAsJsonArray("entries").get(2).getAsJsonObject().get("digs").getAsLong());
        assertEquals(4, board.getAsJsonArray("entries").get(3).getAsJsonObject().get("digs").getAsLong());
    }

    @Test
    void staleAndMissingCountersNeverRetireDebtButConfirmedResetsAreScopedAndPersist()
    {
        Path file = dir.resolve("offsets");
        ExcludedMiningOffsets offsets = new ExcludedMiningOffsets(file);
        for (int i = 0; i < 5; i++) offsets.record(PLAYER, WORLD, "stone");
        assertEquals(15L, offsets.adjustTotal(PLAYER, WORLD, "Digs", 20));
        assertEquals(0L, offsets.adjustTotal(PLAYER, WORLD, "Digs", 0));
        assertEquals(0L, offsets.adjustTotal(PLAYER, WORLD, "Other", 1));
        assertEquals(0L, offsets.adjustBlock(PLAYER, WORLD, "stone", 0));
        assertEquals(16L, offsets.adjustTotal(PLAYER, WORLD, "Digs", 21));
        assertEquals(16L, offsets.adjustBlock(PLAYER, WORLD, "stone", 21));

        offsets.observeTotalReset(PLAYER, WORLD, "Digs", 0);
        offsets.observeBlockReset(PLAYER, WORLD, "vanilla", "stone", 0);
        offsets.flush();
        ExcludedMiningOffsets restarted = new ExcludedMiningOffsets(file);
        assertEquals(1L, restarted.adjustTotal(PLAYER, WORLD, "Digs", 1));
        assertEquals(1L, restarted.adjustBlock(PLAYER, WORLD, "stone", 1));
        assertEquals(16L, restarted.adjustTotal(PLAYER, WORLD, "Other", 21));
        assertEquals(16L, restarted.adjustBlock(PLAYER, WORLD, "scoreboard", "stone", 21));
        restarted.record(PLAYER, WORLD, "stone");
        assertEquals(1L, restarted.adjustBlock(PLAYER, WORLD, "stone", 2));
        restarted.flush();
    }

    @Test
    void preConfirmationPacketIsReplayedOnceWithConfirmedOffsetsAndNeverAcrossContexts()
    {
        ExcludedMiningOffsets offsets = new ExcludedMiningOffsets(dir.resolve("offsets"));
        ExcludedMiningEvidence.DeferredCapture capture = new ExcludedMiningEvidence.DeferredCapture();
        Object world = new Object(), player = new Object();
        Map<String, Long> packet = new HashMap<>(Map.of("stone", 11L));
        capture.defer(world, player);
        assertFalse(capture.ready(world, player, true));
        offsets.record(PLAYER, WORLD, "stone");
        assertTrue(capture.ready(world, player, false));
        ExcludedMiningEvidence.filterRawBlocks(offsets, PLAYER, WORLD, packet);
        assertEquals(10L, packet.get("stone").longValue());
        assertFalse(capture.ready(world, player, false));
        capture.defer(world, player);
        assertFalse(capture.ready(new Object(), player, false));
        capture.defer(world, player);
        assertFalse(capture.ready(world, new Object(), false));
        offsets.flush();
    }

    @Test
    void personalOrMissingScoreboardDoesNotSubtractFromFilteredCache()
    {
        ExcludedMiningOffsets offsets = new ExcludedMiningOffsets(dir.resolve("offsets"));
        offsets.record(PLAYER, WORLD, "stone");
        offsets.flush();
        JsonObject payload = new JsonParser().parse("""
                {"minecraft_uuid":"aa-bb","username":"Alice","current_world_totals":{"total_blocks":9},
                 "player_total_digs":{"total_digs":9},"current_world_block_breakdown":{"total_count":9}}
                """).getAsJsonObject();
        String before = payload.toString();
        ExcludedMiningEvidence.preparePayload(payload, offsets, WORLD, 0);
        assertEquals(before, payload.toString());
    }
}
