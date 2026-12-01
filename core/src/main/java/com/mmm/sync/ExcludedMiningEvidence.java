package com.mmm.sync;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.Map;

/** Projects absolute server evidence into eligible counts at capture, before fingerprinting or queueing. */
public final class ExcludedMiningEvidence
{
    private ExcludedMiningEvidence() {}

    /** Client-thread gate: coalesce packets, and never replay a capture across a world/account change. */
    public static final class DeferredCapture
    {
        private Object world;
        private Object player;

        public void defer(Object world, Object player)
        {
            this.world = world;
            this.player = player;
        }

        public boolean ready(Object world, Object player, boolean pending)
        {
            if (this.world == null) return false;
            boolean matches = this.world == world && this.player == player && player != null;
            if (matches && pending) return false;
            this.world = null;
            this.player = null;
            return matches;
        }
    }

    static void filterRawBlocks(ExcludedMiningOffsets offsets, String player, String world, Map<String, Long> blocks)
    {
        blocks.replaceAll((id, count) -> offsets.adjustBlock(player, world, id, count));
        blocks.values().removeIf(count -> count == 0L);
    }

    static void preparePayload(JsonObject payload, ExcludedMiningOffsets offsets, String world, long rawPlayerTotal)
    {
        String player = field(payload, "minecraft_uuid");
        if (!offsets.hasOffsets(player, world)) return;
        JsonObject digs = object(payload.get("player_total_digs"));
        String objective = field(digs, "objective_title");

        // Missing objectives and personal snapshots already use eligible cached counts.
        if (rawPlayerTotal > 0L)
        {
            long eligible = offsets.adjustTotal(player, world, objective, rawPlayerTotal);
            JsonObject totals = object(payload.get("current_world_totals"));
            if (totals != null) totals.addProperty("total_blocks", eligible);
            if (digs != null) digs.addProperty("total_digs", eligible);
        }
        JsonObject scan = object(payload.get("source_scan"));
        if (scan != null)
        {
            adjustScan(scan, offsets, player, world, objective);
            adjustScan(object(scan.get("raw_scan_evidence")), offsets, player, world, objective);
        }

        String username = field(payload, "username");
        JsonArray boards = array(payload, "source_leaderboards");
        if (boards != null && boards.size() > 0)
        {
            for (JsonElement board : boards) adjustBoard(object(board), offsets, player, world, username);
            if (object(boards.get(0)) != null) payload.add("source_leaderboard", boards.get(0));
        }
        else adjustBoard(object(payload.get("source_leaderboard")), offsets, player, world, username);

        JsonArray players = array(object(payload.get("server_player_block_breakdowns")), "players");
        if (players == null) return;
        for (JsonElement element : players)
        {
            JsonObject row = object(element);
            if (!isUploader(row, player, username)) continue;
            JsonArray items = array(row, "items");
            if (items == null) continue;
            long removed = 0;
            for (int i = items.size() - 1; i >= 0; i--)
            {
                JsonObject item = object(items.get(i));
                String block = field(item, "block_id");
                long raw = count(item, "count");
                if (block.isEmpty() || raw < 0L) continue;
                long eligible = offsets.adjustBlock(player, world, "scoreboard", block, raw);
                if (eligible == 0L) items.remove(i);
                else item.addProperty("count", eligible);
                removed += raw - eligible;
            }
            subtract(row, "total_count", removed);
        }
    }

    private static void adjustScan(JsonObject scan, ExcludedMiningOffsets offsets, String player, String world, String objective)
    {
        long raw = count(scan, "player_total_digs");
        if (raw > 0L) scan.addProperty("player_total_digs", offsets.adjustTotal(player, world, objective, raw));
    }

    private static void adjustBoard(JsonObject board, ExcludedMiningOffsets offsets, String player, String world, String username)
    {
        JsonArray entries = array(board, "entries");
        if (entries == null) return;
        String objective = field(board, "objective_title");
        long removed = 0;
        for (JsonElement element : entries)
        {
            JsonObject row = object(element);
            long raw = count(row, "digs");
            if (raw < 0L || !isUploader(row, player, username)) continue;
            long eligible = offsets.adjustTotal(player, world, objective, raw);
            row.addProperty("digs", eligible);
            removed += raw - eligible;
        }
        subtract(board, "total_digs", removed);
    }

    private static void subtract(JsonObject row, String key, long removed)
    {
        long total = count(row, key);
        if (removed > 0L && total >= 0L) row.addProperty(key, Math.max(0L, total - removed));
    }

    private static boolean isUploader(JsonObject row, String player, String username)
    {
        String id = field(row, "minecraft_uuid");
        if (!id.isEmpty()) return player.replace("-", "").equalsIgnoreCase(id.replace("-", ""));
        return !username.isEmpty() && username.equalsIgnoreCase(field(row, "username"));
    }

    private static JsonObject object(JsonElement value)
    {
        return value != null && value.isJsonObject() ? value.getAsJsonObject() : null;
    }

    private static JsonArray array(JsonObject row, String key)
    {
        JsonElement value = row == null ? null : row.get(key);
        return value != null && value.isJsonArray() ? value.getAsJsonArray() : null;
    }

    private static String field(JsonObject row, String key)
    {
        JsonElement value = row == null ? null : row.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString() ? value.getAsString().trim() : "";
    }

    private static long count(JsonObject row, String key)
    {
        JsonElement value = row == null ? null : row.get(key);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber() ? value.getAsLong() : -1L;
    }
}
