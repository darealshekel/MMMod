package com.mmm.storage;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SessionProvenanceTest
{
    private static final String V = "1.0.24+1.19.4";
    @TempDir Path dir;

    @Test void historyRemainsReadableOnDowngradeAndMetadataBelongsToExactRow() throws Exception
    {
        SessionData fresh = new SessionData(1000L, V);
        fresh.totalBlocks = 11000;
        Path history = dir.resolve("sessions.csv");
        Files.writeString(history, SessionHistory.historyRecord(fresh) + System.lineSeparator());
        List<String> lines = Files.readAllLines(history);
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).startsWith("#"));
        String row = lines.get(lines.size() - 1);
        assertEquals(9, row.split(",", -1).length);
        assertEquals(fresh.totalBlocks, SessionData.deserialise(row).totalBlocks);
        assertEquals(V, SessionHistory.parseHistoryRow(row, lines.get(0)).originModVersion);
        assertEquals("", SessionHistory.parseHistoryRow(row, "").originModVersion);
        fresh.totalBlocks++;
        assertEquals("", SessionHistory.parseHistoryRow(fresh.serialise(), lines.get(0)).originModVersion);

        // An older writer continuing the same key wins migration on greater totals,
        // but does not inherit the version of the superseded snapshot.
        Path old = dir.resolve("legacy.csv");
        Files.writeString(old, fresh.serialise());
        SessionHistory.mergeSessionFiles(history, old);
        assertEquals(List.of(fresh.serialise()), Files.readAllLines(history));
    }

    @Test void sameProcessRestoreOnlyAndUnknownCannotAcquireAStamp() throws Exception
    {
        Path checkpoint = dir.resolve("open.json");
        SessionData session = new SessionData(1000L, V);
        ActiveSessionCheckpoint.save(checkpoint, state(session));
        JsonObject root = JsonParser.parseString(Files.readString(checkpoint)).getAsJsonObject();
        assertEquals(V, ActiveSessionCheckpoint.deserialize(root, V).session().originModVersion);
        assertEquals("", ActiveSessionCheckpoint.deserialize(root, "1.0.25+1.19.4").session().originModVersion);
        assertEquals("", ActiveSessionCheckpoint.deserialize(root, "1.0.23+1.19.4").session().originModVersion);
        root.addProperty("provenance_process", "another-launch");
        SessionData reused = ActiveSessionCheckpoint.deserialize(root, V).session();
        assertEquals("", reused.originModVersion);
        ActiveSessionCheckpoint.save(checkpoint, state(reused));
        JsonObject rewritten = JsonParser.parseString(Files.readString(checkpoint)).getAsJsonObject();
        assertFalse(rewritten.has("mod_version"));
        assertEquals("", ActiveSessionCheckpoint.deserialize(rewritten, V).session().originModVersion);
        assertEquals("", new SessionData(1, "1.0.24+1.19.40").originModVersion);
    }

    private static ActiveSessionCheckpoint.State state(SessionData session)
    {
        return new ActiveSessionCheckpoint.State(session, true, false, false, 1000, 0, 0, 0, 0, false, 2000);
    }
}
