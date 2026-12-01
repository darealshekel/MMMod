package com.mmm.storage;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mmm.sync.CloudSyncManager;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class SessionOriginTest
{
    private static final String ORIGIN = "1.0.24+1.21.10";
    private static final String UPLOADER = "1.0.25+1.21.10";
    @TempDir Path directory;

    @Test void laterUploaderUsesPersistedStartVersionForActiveAndEnded() throws Exception
    {
        SessionData started = new SessionData(1000L, ORIGIN);
        started.totalBlocks = 12000;
        Path checkpoint = directory.resolve("active.json");
        save(checkpoint, started);
        SessionData resumed = ActiveSessionCheckpoint.load(checkpoint).session();
        assertOrigin(resumed, "active");
        resumed.endTimeMs = 4000L;
        Path history = directory.resolve("history.csv");
        assertTrue(SessionHistory.saveDurably(history, resumed));
        var lines = Files.readAllLines(history);
        assertOrigin(SessionHistory.parseHistoryRow(lines.getLast(), lines.getFirst()), "ended");
        assertUnknown(SessionHistory.parseHistoryRow(lines.getLast(), ""));
        resumed.totalBlocks++;
        assertUnknown(SessionHistory.parseHistoryRow(resumed.serialise(), lines.getFirst()));
    }

    @Test void legacyOrChangedCheckpointIsNeverRestamped() throws Exception
    {
        Path checkpoint = directory.resolve("active.json");
        SessionData session = new SessionData(1000L, ORIGIN);
        save(checkpoint, session);
        var json = JsonParser.parseString(Files.readString(checkpoint)).getAsJsonObject();
        json.addProperty("mod_version", UPLOADER);
        Files.writeString(checkpoint, json.toString());
        assertUnknown(ActiveSessionCheckpoint.load(checkpoint).session());
        json.addProperty("mod_version", ORIGIN);
        session.totalBlocks++;
        json.addProperty("session", session.serialise());
        Files.writeString(checkpoint, json.toString());
        assertUnknown(ActiveSessionCheckpoint.load(checkpoint).session());
        json.remove("origin_row_sha256");
        json.remove("mod_version");
        Files.writeString(checkpoint, json.toString());
        SessionData legacy = ActiveSessionCheckpoint.load(checkpoint).session();
        save(checkpoint, legacy);
        assertUnknown(ActiveSessionCheckpoint.load(checkpoint).session());
    }

    @Test void backupOrWrongWrapperDoesNotCertifyOrigin() throws Exception
    {
        Path checkpoint = directory.resolve("active.json");
        save(checkpoint, new SessionData(1000L, ORIGIN));
        save(checkpoint, new SessionData(2000L, UPLOADER));
        Files.writeString(checkpoint, "{broken");
        assertUnknown(ActiveSessionCheckpoint.load(checkpoint).session());
        assertUnknown(new SessionData(1000L, "1.0.24+1.21"));
    }

    private static void save(Path path, SessionData session) throws Exception
    {
        ActiveSessionCheckpoint.save(path, new ActiveSessionCheckpoint.State(session,
                false, false, false, 0, 0, 0, 0, 0, false, 3000));
    }

    private static JsonObject payload(SessionData session, String status) throws Exception
    {
        var method = CloudSyncManager.class.getDeclaredMethod("buildSession", SessionData.class, String.class, String.class);
        method.setAccessible(true);
        return (JsonObject) method.invoke(null, session, status, UPLOADER);
    }

    private static void assertOrigin(SessionData session, String status) throws Exception
    {
        assertEquals(ORIGIN, session.originModVersion);
        var json = payload(session, status);
        assertEquals(status, json.get("status").getAsString());
        assertEquals(ORIGIN, json.get("mod_version").getAsString());
    }

    private static void assertUnknown(SessionData session) throws Exception
    {
        assertEquals("", session.originModVersion);
        assertFalse(payload(session, "active").has("mod_version"));
        assertFalse(payload(session, "ended").has("mod_version"));
    }
}
