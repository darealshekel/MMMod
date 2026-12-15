package com.mmm.sync;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Account-local projection. Only a receipt for this world's upload retires new mining. */
public final class RankProjectionLedger {
    private String epoch = UUID.randomUUID().toString();
    private long website = -1, unattributed;
    private final Map<String, Long> mined = new HashMap<>(), accepted = new HashMap<>(), legacyLimits = new HashMap<>();

    public static boolean accepted(JsonObject response) {
        return response != null && flag(response.get("accepted_public_totals"))
                && flag(response.get("rank_progress_accepted"));
    }

    private static boolean flag(JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() && e.getAsBoolean();
    }

    public void mined(String world) {
        if (world == null || world.isEmpty()) return;
        mined.put(world, add(mined.getOrDefault(world, 0L), 1));
    }

    public JsonObject receipt(String world) {
        JsonObject r = new JsonObject();
        r.addProperty("epoch", epoch);
        r.addProperty("world", world);
        r.addProperty("mined", mined.getOrDefault(world, 0L));
        return r;
    }

    public void acknowledge(JsonObject r) {
        if (r == null || !r.has("world") || !r.get("world").isJsonPrimitive()) return;
        String w = r.get("world").getAsString();
        long limit = mined.getOrDefault(w, 0L);
        if (r.has("epoch")) {
            if (!r.get("epoch").isJsonPrimitive() || !epoch.equals(r.get("epoch").getAsString())) return;
        } else {
            limit = Math.min(limit, legacyLimits.getOrDefault(w, 0L));
        }
        long count = number(r.get("mined"), -1);
        if (count > accepted.getOrDefault(w, 0L) && count <= limit) accepted.put(w, count);
    }

    public void reconcile(long published) {
        if (published < 0) throw new IllegalArgumentException("Negative published blocks");
        // Pre-receipt caches have only one unattributed number. Never apply this heuristic to new mining.
        if (website >= 0 && published > website) unattributed -= Math.min(unattributed, published - website);
        website = published;
    }

    public long website() { return website; }
    public long pending() {
        long total = unattributed;
        for (Map.Entry<String, Long> e : mined.entrySet())
            total = add(total, e.getValue() - accepted.getOrDefault(e.getKey(), 0L));
        return total;
    }
    public long total() { return add(Math.max(0, website), pending()); }
    private static long add(long a, long b) { return a + Math.min(b, Long.MAX_VALUE - a); }
    private static long number(JsonElement e, long fallback) {
        if (e == null || !e.isJsonPrimitive()) return fallback;
        try { return Long.parseLong(e.getAsString()); }
        catch (NumberFormatException ex) { return fallback; }
    }
    private static JsonObject pack(Map<String, Long> map) {
        JsonObject o = new JsonObject(); map.forEach(o::addProperty); return o;
    }
    private static void unpack(JsonElement o, Map<String, Long> map) {
        if (o != null && o.isJsonObject()) for (Map.Entry<String, JsonElement> e : o.getAsJsonObject().entrySet())
            map.put(e.getKey(), Math.max(0, number(e.getValue(), 0)));
    }
    public JsonObject save() {
        JsonObject o = new JsonObject();
        o.addProperty("rankLedgerVersion", 2);
        o.addProperty("epoch", epoch);
        o.addProperty("website", website);
        o.addProperty("pending", pending());
        o.addProperty("legacyPending", unattributed);
        o.add("minedByWorld", pack(mined));
        o.add("acknowledgedByWorld", pack(accepted));
        o.add("legacyReceiptLimits", pack(legacyLimits));
        return o;
    }
    public static RankProjectionLedger load(JsonObject o) {
        RankProjectionLedger v = new RankProjectionLedger();
        if (o == null) return v;
        v.website = Math.max(-1, number(o.get("website"), -1));
        unpack(o.get("minedByWorld"), v.mined);
        unpack(o.get("acknowledgedByWorld"), v.accepted);
        v.accepted.replaceAll((w, n) -> Math.min(n, v.mined.getOrDefault(w, 0L)));
        if (number(o.get("rankLedgerVersion"), 0) == 2) {
            if (o.has("epoch") && o.get("epoch").isJsonPrimitive()) v.epoch = o.get("epoch").getAsString();
            v.unattributed = Math.max(0, number(o.get("legacyPending"), 0));
            unpack(o.get("legacyReceiptLimits"), v.legacyLimits);
        } else {
            long old = Math.max(0, number(o.get("pending"), 0));
            long remaining = old - Math.min(old, Math.max(0, number(o.get("confirmed"), 0)));
            if (v.pending() > remaining) {
                // Inconsistent old aggregates cannot safely be assigned to individual worlds.
                v.mined.clear(); v.accepted.clear();
            }
            v.unattributed = remaining - v.pending();
            v.legacyLimits.putAll(v.mined);
        }
        return v;
    }
}
