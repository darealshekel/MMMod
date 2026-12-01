package com.mmm.sync;

import com.mmm.storage.SessionData;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SessionVersionPayloadTest
{
    @Test void liveAndEndedRecordsCarryTheirOwnVersionNotTheUploader()
    {
        String first = "1.0.24+1.20.1", later = "1.0.25+1.20.1";
        SessionData session = new SessionData(1000L, first);
        assertEquals(first, CloudSyncManager.buildSession(session, "active", first).get("mod_version").getAsString());
        assertEquals(first, CloudSyncManager.buildSession(session, "ended", later).get("mod_version").getAsString());
        assertFalse(CloudSyncManager.buildSession(new SessionData(1000L), "ended", later).has("mod_version"));
        assertFalse(CloudSyncManager.buildSession(session, "ended", "1.0.24+1.20.10").has("mod_version"));
    }
}
