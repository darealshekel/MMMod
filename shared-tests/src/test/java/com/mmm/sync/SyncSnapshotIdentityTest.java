package com.mmm.sync;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SyncSnapshotIdentityTest {
    @Test void replacingASnapshotCannotReplaceAnotherWorldPlayerOrScope() {
        JsonObject p = new JsonObject(), w = new JsonObject();
        p.addProperty("minecraft_uuid", "AbC");
        w.addProperty("key", "minewave"); w.addProperty("source_key", "dig"); p.add("world", w);
        p.addProperty("sync_scope", "source");
        String original = SyncSnapshotIdentity.key(p);
        p.addProperty("blocks", 999); p.addProperty("minecraft_uuid", "abc");
        assertEquals(original, SyncSnapshotIdentity.key(p));
        p.addProperty("sync_scope", "personal"); assertNotEquals(original, SyncSnapshotIdentity.key(p));
        p.addProperty("sync_scope", "source"); w.addProperty("key", "redtech");
        assertNotEquals(original, SyncSnapshotIdentity.key(p));
        w.addProperty("key", "minewave"); w.addProperty("source_key", "other");
        assertNotEquals(original, SyncSnapshotIdentity.key(p));
        w.addProperty("source_key", "dig"); p.addProperty("minecraft_uuid", "def");
        assertNotEquals(original, SyncSnapshotIdentity.key(p));
    }
}
