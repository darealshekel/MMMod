package com.mmm.leaderboard;

import com.mmm.config.Configs;
import com.mmm.config.value.IConfigOptionListEntry;
import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

/** UI-only, polled on the client tick. No objective is installed in the game's scoreboard. */
public final class WebsiteSidebar {
    public enum Ranking implements IConfigOptionListEntry {
        PLAYERS, SERVERS, WORLD, TMC, SSP, HSP, COUNTRIES, BLOCKS;
        public String getDisplayName() { return kind().label; }
        public String getStringValue() { return name(); }
        public IConfigOptionListEntry cycle(boolean forward) {
            return values()[Math.floorMod(ordinal() + (forward ? 1 : -1), values().length)];
        }
        public IConfigOptionListEntry fromString(String value) {
            for (Ranking r : values()) if (r.name().equalsIgnoreCase(value)) return r;
            return PLAYERS;
        }
        LeaderboardData.Kind kind() { return LeaderboardData.Kind.valueOf(name()); }
    }

    public static final WebsiteSidebar INSTANCE = new WebsiteSidebar(q -> LeaderboardClient.load(q, false));
    private final Function<LeaderboardData.Query, CompletableFuture<LeaderboardData.Page>> load;
    private Object world;
    private Ranking ranking;
    private String block;
    private int page = 1, offset;
    private boolean lastChunk;
    private long retryAt;
    private CompletableFuture<LeaderboardData.Page> pending;
    private LeaderboardData.Page data;

    WebsiteSidebar(Function<LeaderboardData.Query, CompletableFuture<LeaderboardData.Page>> load) {
        this.load = load;
    }
    public static void tick(Object world) {
        INSTANCE.update(world, enabled(), selected(), selectedBlock(), System.currentTimeMillis());
    }
    private static boolean enabled() {
        return Configs.Generic.MMM_LEADERBOARD_SIDEBAR.getBooleanValue() && Configs.Generic.SCOREBOARD_VISIBLE.getBooleanValue();
    }
    private static Ranking selected() { return (Ranking) Configs.Generic.SIDEBAR_RANKING.getOptionListValue(); }
    private static String selectedBlock() {
        String pinned = Configs.pinnedCollectionBlock;
        return selected() == Ranking.BLOCKS && pinned != null && !pinned.isBlank() ? pinned : "minecraft:stone";
    }
    void update(Object nextWorld, boolean enabled, Ranking selection, String selectedBlock, long now) {
        if (!enabled) nextWorld = null;
        if (nextWorld != world || ranking != selection || !selectedBlock.equals(block)) {
            if (pending != null) pending.cancel(true);
            pending = null; data = null; page = 1; offset = 0; lastChunk = false; retryAt = 0;
            world = nextWorld; ranking = selection; block = selectedBlock;
        }
        if (world == null) return;
        try {
            if (pending == null && now >= retryAt) {
                data = null;
                pending = load.apply(new LeaderboardData.Query(ranking.kind(), block, "", page));
            }
            if (pending != null && pending.isDone()) {
                data = pending.join(); pending = null;
                if (data != null) page = data.page();
                retryAt = now + 60_000L;
            }
        } catch (RuntimeException failed) {
            pending = null; data = null; retryAt = now + 30_000L;
        }
    }
    boolean ready(Object currentWorld, boolean enabled, Ranking selection, String selectedBlock) {
        return enabled && currentWorld != null && world == currentWorld && ranking == selection && selectedBlock.equals(block)
                && data != null && !data.rows().isEmpty();
    }
    public static boolean replaces(Object world) { return INSTANCE.ready(world, enabled(), selected(), selectedBlock()); }
    public String title() {
        return "MMM " + (ranking == Ranking.BLOCKS ? block.replace("minecraft:", "").replace('_', ' ') : ranking.getDisplayName())
                + (data.pages() > 1 ? " | " + page + "/" + data.pages() : "");
    }
    public List<LeaderboardData.Row> rows(int size) {
        if (size <= 0 || data == null) return List.of();
        int last = (data.rows().size() - 1) / size * size;
        offset = lastChunk ? last : Math.min(offset / size * size, last);
        lastChunk = false;
        return data.rows().subList(offset, Math.min(offset + size, data.rows().size()));
    }
    public boolean move(boolean forward, int size) {
        if (data == null || size <= 0) return false;
        rows(size);
        if (forward && offset + size < data.rows().size()) offset += size;
        else if (!forward && offset > 0) offset = Math.max(0, offset - size);
        else if (forward ? page < data.pages() : page > 1) {
            page += forward ? 1 : -1; offset = 0; lastChunk = !forward; data = null; retryAt = 0;
        } else return false;
        return true;
    }
    public static String score(long n) {
        if (!Configs.Generic.SCOREBOARD_SCORES_VISIBLE.getBooleanValue()) return "";
        if (Configs.Generic.SCOREBOARD_SCORE_ABBREVIATED.getBooleanValue() && n >= 1000) {
            long unit = n >= 1_000_000_000 ? 1_000_000_000 : n >= 1_000_000 ? 1_000_000 : 1000;
            return String.format(Locale.US, "%.2f%s", (double)n / unit, unit == 1000 ? "k" : unit == 1_000_000 ? "M" : "B");
        }
        return Configs.Generic.SCOREBOARD_SCORE_COMMAS.getBooleanValue() ? NumberFormat.getIntegerInstance(Locale.US).format(n) : Long.toString(n);
    }
}
