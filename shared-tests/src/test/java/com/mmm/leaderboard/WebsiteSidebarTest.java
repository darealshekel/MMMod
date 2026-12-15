package com.mmm.leaderboard;

import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WebsiteSidebarTest {
    private final Object world = new Object();
    private final WebsiteSidebar.Ranking players = WebsiteSidebar.Ranking.PLAYERS;
    private final String stone = "minecraft:stone";
    private final ArrayDeque<CompletableFuture<LeaderboardData.Page>> requests = new ArrayDeque<>();
    private final WebsiteSidebar model = new WebsiteSidebar(q -> {
        var request = new CompletableFuture<LeaderboardData.Page>();
        requests.add(request); return request;
    });
    private boolean ready() { return model.ready(world, true, players, stone); }
    private void tick(long now) { model.update(world, true, players, stone, now); }

    @Test void onlySuccessfulNonemptyPagesReplaceTheObjective() {
        model.update(world, false, players, stone, 0);
        assertTrue(requests.isEmpty());
        tick(1); assertFalse(ready());
        requests.remove().complete(new LeaderboardData.Page(List.of(), 1, 1, 0, 0));
        tick(2); assertFalse(ready());
        tick(60_003);
        var row = new LeaderboardData.Row(1, "Alice", 10, "");
        requests.remove().complete(new LeaderboardData.Page(List.of(row), 1, 1, 1, 10));
        tick(60_004); assertTrue(ready());
        assertEquals(List.of(row), model.rows(10));
        assertFalse(model.ready(new Object(), true, players, stone));
        assertFalse(model.ready(world, false, players, stone));
        tick(120_005); assertFalse(ready());
        requests.remove().completeExceptionally(new IllegalStateException("offline"));
        tick(120_006); assertFalse(ready());
        tick(130_000); assertTrue(requests.isEmpty());
    }

    @Test void disablingWhileLoadingDiscardsThatRequest() {
        tick(0);
        var old = requests.remove();
        model.update(world, false, players, stone, 1);
        assertTrue(old.isCancelled());
        assertFalse(ready());
        tick(2);
        assertFalse(ready());
        assertEquals(1, requests.size());
    }
}
