package com.mmm.tracker;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mmm.config.Configs;
import com.mmm.legacy.collection.CollectionNotifications;
import com.mmm.legacy.collection.CollectionIcons;
import com.mmm.storage.WorldIdentity;
import com.mmm.sync.WebsiteLinkManager;
import com.mmm.util.BlockBreakdownCatalog;
import java.util.*;
import net.minecraft.client.Minecraft;

/** Client-thread coordinator; rendering only reads the prepared counters. */
public final class LiveCollections {
    public static final com.mmm.hud.MinedBlockOverlayState.Display OVERLAY = new com.mmm.hud.MinedBlockOverlayState.Display();
    private static String account = "";
    private static JsonObject accounts = new JsonObject();
    private static CollectionLiveProgress progress = new CollectionLiveProgress();
    private static final Deque<String> outbox = new ArrayDeque<>();
    private static final Map<String, Long> nonInstantWorlds = new HashMap<>();
    private static CollectionWebsiteClient.Snapshot website;
    private static boolean loading, sending, dirty;
    private static long refreshAt, saveAt, sendAt;
    private LiveCollections() {}

    private static boolean activate(Minecraft client) {
        if (client == null || client.player == null) return false;
        String uuid = client.player.getUuidString();
        if (uuid.equals(account)) return true;
        if (!account.isEmpty()) persist();
        try { accounts = JsonParser.parseString(Configs.collectionLiveState).getAsJsonObject(); }
        catch (RuntimeException ignored) { accounts = new JsonObject(); }
        account = uuid;
        progress = new CollectionLiveProgress(); outbox.clear(); nonInstantWorlds.clear();
        try {
            var saved = accounts.getAsJsonObject(uuid);
            if (saved != null) {
                progress = CollectionLiveProgress.load(saved.getAsJsonObject("progress"));
                if (saved.has("nonInstantWorlds")) saved.getAsJsonObject("nonInstantWorlds").entrySet().forEach(entry ->
                        nonInstantWorlds.put(entry.getKey(), Math.max(0, entry.getValue().getAsLong())));
                for (var item : saved.getAsJsonArray("outbox")) {
                    String message = item.getAsString();
                    if (message.length() <= CollectionNotifications.MAX_MESSAGE_LENGTH && outbox.size() < 512) outbox.addLast(message);
                }
            }
        } catch (RuntimeException ignored) { }
        var sources = new ArrayList<CollectionProgress.Source>();
        for (var world : Configs.WORLD_STATS)
            sources.add(new CollectionProgress.Source(WorldIdentity.canonicalWorldId(world.worldId, world.kind, world.host), world.blockBreakdown));
        progress.seed(CollectionProgress.aggregate(sources));
        website = null; loading = false; sending = false; dirty = true; refreshAt = 0; saveAt = 0; sendAt = 0;
        return true;
    }
    public static void tick(Minecraft client) {
        OVERLAY.session(client != null && client.player != null && Configs.Generic.MINED_BLOCK_OVERLAY.getBooleanValue() ? client.world : null);
        if (client == null || client.player == null || client.world == null) {
            if (!account.isEmpty() && dirty) persist();
            return;
        }
        if (!activate(client)) return;
        OVERLAY.sample(System.nanoTime(), progress::counts, id -> CollectionRankClient.get(id, client.player.getGameProfile().getName()));
        long now = System.currentTimeMillis();
        if (dirty && now >= saveAt) persist();
        if (!WebsiteLinkManager.isCurrentPlayerLinked()) return;
        String uuid = account;
        if (!loading && now >= refreshAt) {
            loading = true;
            String name = WebsiteLinkManager.getPersistedUsername();
            if (name.isBlank()) name = client.player.getGameProfile().getName();
            CollectionWebsiteClient.load(uuid, name).whenComplete((result, failure) -> client.executeTask(() -> {
                if (!uuid.equals(account)) return;
                loading = false; refreshAt = System.currentTimeMillis() + (failure == null ? 60_000 : 30_000);
                if (failure == null) accept(result);
            }));
        }
        if (Configs.Generic.SHOW_MMM_CHAT_MESSAGES.getBooleanValue() && !sending && !outbox.isEmpty() && now >= sendAt && Configs.Generic.SHARE_COLLECTION_MILESTONES.getBooleanValue()) {
            sending = true;
            String message = outbox.peekFirst();
            CollectionNotifications.send(message).whenComplete((ok, error) -> client.executeTask(() -> {
                if (!uuid.equals(account)) return;
                sending = false; sendAt = System.currentTimeMillis() + (Boolean.TRUE.equals(ok) ? 3_000 : 30_000);
                if (Boolean.TRUE.equals(ok) && message.equals(outbox.peekFirst())) { outbox.removeFirst(); persist(); }
            }));
        }
    }
    private static void accept(CollectionWebsiteClient.Snapshot snapshot) {
        if (snapshot != null && (website == null || snapshot.receivedAt() > website.receivedAt())) {
            progress.reconcile(snapshot.counts()); website = snapshot; dirty = true;
        }
    }
    public static Map<String, Long> counts(CollectionWebsiteClient.Snapshot snapshot) {
        activate(Minecraft.getInstance());
        accept(snapshot);
        return retainWebsiteHistory(progress.counts(), website);
    }
    // The unchanged modern model treats this counter as local-only. Legacy has no
    // deepslate mining, but must still show a website's explicit historical count.
    static Map<String, Long> retainWebsiteHistory(Map<String, Long> local, CollectionWebsiteClient.Snapshot snapshot) {
        if (snapshot == null) return local;
        String id = "mmm:non_insta_deepslate";
        long history = snapshot.counts().getOrDefault(id, 0L);
        if (history <= local.getOrDefault(id, 0L)) return local;
        var result = new HashMap<>(local);
        result.put(id, history);
        return Map.copyOf(result);
    }
    public static void mined(String block) {
        var client = Minecraft.getInstance();
        if (!activate(client) || (!BlockBreakdownCatalog.isValid(block) && !block.equals("mmm:non_insta_deepslate"))) return;
        var milestones = progress.mined(block);
        dirty = true;
        for (long goal : milestones) {
            String collection = CollectionProgress.collectionId(block);
            String name = CollectionProgress.customName(collection);
            if (name == null) name = CollectionIcons.name(collection);
            String amount = CollectionProgress.targetLabel(goal);
            String message = "completed the " + name + " Collection " + amount + " milestone!";
            if (!Configs.Generic.SHOW_MMM_CHAT_MESSAGES.getBooleanValue()) continue;
            if (WebsiteLinkManager.isCurrentPlayerLinked() && Configs.Generic.SHARE_COLLECTION_MILESTONES.getBooleanValue()) {
                if (outbox.size() < 512) outbox.addLast(message);
            } else {
                CollectionNotifications.local(message);
            }
        }
        if (!milestones.isEmpty()) persist();
    }
    public static void nonInstantDeepslate(String world) {
        if (!activate(Minecraft.getInstance())) return;
        nonInstantWorlds.merge(world, 1L, CollectionProgress::add);
        mined("mmm:non_insta_deepslate");
    }
    public static Map<String, Long> localCounts(Map<String, Long> raw, String world) {
        activate(Minecraft.getInstance());
        var counts = new HashMap<>(CollectionProgress.groupCounts(raw));
        long special = world == null ? nonInstantWorlds.values().stream().reduce(0L, CollectionProgress::add)
                : nonInstantWorlds.getOrDefault(world, 0L);
        counts.put("mmm:non_insta_deepslate", special);
        return Map.copyOf(counts);
    }
    private static void persist() {
        if (account.isEmpty()) return;
        var state = new JsonObject(); state.add("progress", progress.save());
        var special = new JsonObject(); nonInstantWorlds.forEach(special::addProperty); state.add("nonInstantWorlds", special);
        var messages = new JsonArray(); outbox.forEach(messages::add); state.add("outbox", messages);
        accounts.add(account, state);
        while (accounts.size() > 8) {
            String oldest = accounts.keySet().stream().filter(key -> !key.equals(account)).findFirst().orElseThrow();
            accounts.remove(oldest);
        }
        Configs.collectionLiveState = accounts.toString(); dirty = false; saveAt = System.currentTimeMillis() + 5_000;
        Configs.requestSave();
    }

    /** Call before disconnect/shutdown, while the old player identity is still available. */
    public static void flush() { if (dirty) persist(); }
}
