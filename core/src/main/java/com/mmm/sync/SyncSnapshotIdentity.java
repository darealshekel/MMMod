package com.mmm.sync;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import java.util.Locale;

/** Only newer snapshots of the same account, world, source and scope supersede one another. */
public final class SyncSnapshotIdentity {
    private SyncSnapshotIdentity() {}
    private static JsonElement field(JsonObject object, String name) {
        return object != null && object.has(name) ? object.get(name) : JsonNull.INSTANCE;
    }
    public static String key(JsonObject payload) {
        JsonElement world = field(payload, "world"), account = field(payload, "minecraft_uuid");
        JsonObject w = world.isJsonObject() ? world.getAsJsonObject() : null;
        JsonArray identity = new JsonArray();
        identity.add(account.isJsonPrimitive() ? account.getAsString().trim().toLowerCase(Locale.ROOT) : "");
        identity.add(field(w, "key"));
        identity.add(field(w, "source_key"));
        identity.add(field(payload, "sync_scope"));
        return "cloud-live-state:" + identity;
    }
}
