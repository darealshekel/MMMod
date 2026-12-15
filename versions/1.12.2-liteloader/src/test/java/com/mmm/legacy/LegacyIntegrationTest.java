package com.mmm.legacy;

import com.mmm.config.Configs;
import com.mmm.config.FeatureToggle;
import com.mmm.storage.AsyncPersistence;
import com.mmm.storage.SessionData;
import com.mmm.storage.SessionHistory;
import com.mmm.timer.MmmTimerState;
import com.mmm.timer.MmmBlockBreakDetector;
import com.mmm.sync.SourceLeaderboardEntry;
import com.mmm.sync.SourceLeaderboardSnapshot;
import com.mmm.tracker.MiningStats;
import java.time.Duration;
import java.lang.reflect.Field;
import net.minecraft.Bootstrap;
import net.minecraft.block.Blocks;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;

class LegacyIntegrationTest {
    private net.minecraft.client.Minecraft client;
    private Object previousClient;
    private Field singleton;

    private static final class HeadlessPlayer extends net.minecraft.client.entity.living.player.LocalClientPlayerEntity {
        private boolean creative;
        private boolean spectator;
        private java.util.UUID uuid;
        private net.minecraft.item.ItemStack hand;
        private net.minecraft.stat.PlayerStats stats;
        private HeadlessPlayer() { super(null, null, null, null, null); }
        @Override public boolean isCreative() { return creative; }
        @Override public boolean isSpectator() { return spectator; }
        @Override public String getUuidString() { return uuid.toString(); }
        @Override public com.mojang.authlib.GameProfile getGameProfile() {
            return new com.mojang.authlib.GameProfile(uuid, "LocalMiner");
        }
        @Override public net.minecraft.item.ItemStack getItemInMainHand() { return hand; }
        @Override public net.minecraft.stat.PlayerStats getStats() { return stats; }
    }

    private static final class HeadlessWorld extends net.minecraft.client.world.ClientWorld {
        private HeadlessWorld() { super(null, null, 0, null, null); }
        @Override public net.minecraft.block.state.BlockState getBlockState(net.minecraft.util.math.BlockPos pos) {
            return Blocks.OBSIDIAN.defaultState();
        }
    }

    public static final class TestFlags {
        public static final TestFlags TWEAK_FAST_LEFT_CLICK = new TestFlags();
        boolean enabled;
        public boolean getBooleanValue() { return enabled; }
    }

    public static final class ToolOption {
        public static final TestFlags FAST_LEFT_CLICK_ALLOW_TOOLS = new TestFlags();
    }

    private static sun.misc.Unsafe allocator() throws Exception {
        Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return (sun.misc.Unsafe) field.get(null);
    }
    @BeforeAll static void bootstrap() throws Exception {
        // JUnit has no Ornithe loader/access fixes. Initialize only real block/item registries;
        // these tests do not create a world, run biome generation, or claim a client smoke test.
        Field initialized = Bootstrap.class.getDeclaredField("initialized");
        initialized.setAccessible(true);
        if (initialized.getBoolean(null)) return;
        initialized.setBoolean(null, true);
        net.minecraft.sound.SoundEvent.init();
        net.minecraft.block.Block.init();
        net.minecraft.entity.living.effect.StatusEffect.init();
        net.minecraft.enchantment.Enchantment.init();
        net.minecraft.item.Item.init();
    }
    @AfterAll static void restoreLoader() throws Exception {
        AsyncPersistence.flush(Duration.ofSeconds(3));
    }

    @BeforeEach void reset() throws Exception {
        singleton = net.minecraft.client.Minecraft.class.getDeclaredField("INSTANCE");
        singleton.setAccessible(true);
        previousClient = singleton.get(null);
        client = (net.minecraft.client.Minecraft) allocator().allocateInstance(net.minecraft.client.Minecraft.class);
        Field thread = net.minecraft.client.Minecraft.class.getDeclaredField("thread");
        thread.setAccessible(true);
        thread.set(client, Thread.currentThread());
        HeadlessPlayer player = (HeadlessPlayer) allocator().allocateInstance(HeadlessPlayer.class);
        player.uuid = java.util.UUID.randomUUID();
        player.hand = net.minecraft.item.ItemStack.EMPTY;
        client.player = player;
        singleton.set(null, client);
        Configs.WORLD_STATS.clear();
        Configs.Generic.WEBSITE_SYNC_ENABLED.setBooleanValue(false);
        Configs.Generic.GOAL_PICKAXE_ANIMATION.setBooleanValue(false);
        FeatureToggle.MMM_NOTIFICATIONS.setBooleanValue(false);
        FeatureToggle.MMM_SOUND_ALERTS.setBooleanValue(false);
        SessionHistory.loadForWorld("legacy-integration-test");
        MmmTimerState.reset();
        MiningStats.startWorldSession("legacy-integration-test");
        MiningStats.startNewSession();
    }
    @AfterEach void flush() throws Exception {
        try {
            MiningStats.finaliseSession();
            AsyncPersistence.flush(Duration.ofSeconds(3));
            Configs.WORLD_STATS.clear();
        } finally { singleton.set(null, previousClient); }
    }

    @Test void creativeAndSpectatorMiningCannotAdvanceCounters() {
        long before = Configs.totalBlocksMined;
        HeadlessPlayer player = (HeadlessPlayer) client.player;
        player.creative = true;
        MiningStats.recordBlockMined(Blocks.STONE, null, Blocks.STONE.defaultState());
        player.creative = false;
        player.spectator = true;
        MiningStats.recordBlockMined(Blocks.STONE, null, Blocks.STONE.defaultState());
        assertEquals(before, Configs.totalBlocksMined);
        assertEquals(0, MiningStats.getSessionTotal());
        assertEquals(0, MmmTimerState.getBestHourBlocks());
    }

    @Test void confirmedVariantMinesReachSessionTimerAndHudCounters() {
        long before = Configs.totalBlocksMined;
        for (int i = 0; i < 12; i++) MiningStats.recordBlockMined(Blocks.STONE, null, Blocks.STONE.getStateFromMetadata(3));
        assertEquals(12, MiningStats.getSessionTotal());
        assertEquals(12L, MiningStats.getCurrentSession().blockBreakdown.get("minecraft:diorite"));
        assertEquals(before + 12, Configs.totalBlocksMined);
        assertEquals(12, MmmTimerState.getCurrentHourBlocks());
        assertEquals(12, MmmTimerState.getBestHourBlocks());
        assertEquals(MmmTimerState.getBestHourBlocks(), MiningStats.getCurrentSession().getBestHourBlocks());
    }

    @Test void hudTotalRowsCanBeChosenIndependently() throws Exception {
        var global = Configs.Generic.HUD_GLOBAL_TOTAL_VISIBLE;
        var world = Configs.Generic.HUD_WORLD_TOTAL_VISIBLE;
        var session = Configs.Generic.HUD_SESSION_TOTAL_VISIBLE;
        boolean g = global.getBooleanValue(), w = world.getBooleanValue(), s = session.getBooleanValue();
        var build = com.mmm.hud.MiningHudRenderer.class.getDeclaredMethod("buildHudLines", boolean.class, boolean.class);
        build.setAccessible(true);
        try {
            for (int mask = 0; mask < 8; mask++) {
                global.setBooleanValue((mask & 1) != 0);
                world.setBooleanValue((mask & 2) != 0);
                session.setBooleanValue((mask & 4) != 0);
                String lines = build.invoke(null, false, false).toString();
                assertEquals(global.getBooleanValue(), lines.contains("Global Total:"));
                assertEquals(world.getBooleanValue(), lines.contains("World Total:"));
                assertEquals(session.getBooleanValue(), lines.contains("Session Total:"));
            }
        } finally {
            global.setBooleanValue(g); world.setBooleanValue(w); session.setBooleanValue(s);
        }
    }

    @Test void hiddenHudAndNoGoalOrSyncStillCountAcrossTwoSessions() {
        int target = Configs.Generic.DAILY_GOAL.getIntegerValue();
        boolean hud = FeatureToggle.MMM_HUD.getBooleanValue();
        boolean sync = Configs.Generic.WEBSITE_SYNC_ENABLED.getBooleanValue();
        try {
            Configs.Generic.DAILY_GOAL.setIntegerValue(0);
            Configs.Generic.WEBSITE_SYNC_ENABLED.setBooleanValue(false);
            FeatureToggle.MMM_HUD.setBooleanValue(false);
            long before = MiningStats.getDailyBlocksMined();
            MiningStats.recordBlockMined(Blocks.STONE, null, Blocks.STONE.defaultState());
            MiningStats.finaliseSession();
            MiningStats.startNewSession();
            MiningStats.recordBlockMined(Blocks.STONE, null, Blocks.STONE.defaultState());
            assertEquals(1, MiningStats.getSessionTotal());
            assertEquals(before + 2, MiningStats.getDailyBlocksMined());
            assertFalse(MiningStats.getDailyGoalProgress().enabled());
            assertFalse(Configs.Generic.WEBSITE_SYNC_ENABLED.getBooleanValue());
        } finally {
            Configs.Generic.DAILY_GOAL.setIntegerValue(target);
            Configs.Generic.WEBSITE_SYNC_ENABLED.setBooleanValue(sync);
            FeatureToggle.MMM_HUD.setBooleanValue(hud);
        }
    }

    @Test void excludedPredictionSurvivesToggleAndCannotBeRestoredByAbsoluteEvidence() throws Exception {
        var probe = com.mmm.tracker.TweakerooFastLeftClick.class;
        var bind = probe.getDeclaredMethod("bind", Class.class, Class.class);
        var cached = probe.getDeclaredField("cached");
        var clear = probe.getDeclaredMethod("resetForTests");
        bind.setAccessible(true);
        cached.setAccessible(true);
        clear.setAccessible(true);
        TestFlags.TWEAK_FAST_LEFT_CLICK.enabled = true;
        try {
            cached.set(null, bind.invoke(null, TestFlags.class, ToolOption.class));
            client.world = (HeadlessWorld) allocator().allocateInstance(HeadlessWorld.class);
            client.interactionManager = new net.minecraft.client.ClientPlayerInteractionManager(client, null) {
                @Override public net.minecraft.world.GameMode getGameMode() { return net.minecraft.world.GameMode.SURVIVAL; }
            };
            ((HeadlessPlayer) client.player).hand = new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_PICKAXE);
            var pos = new net.minecraft.util.math.BlockPos(1, 2, 3);
            var capture = MmmBlockBreakDetector.class.getDeclaredMethod("beginBreak", net.minecraft.client.Minecraft.class,
                    net.minecraft.util.math.BlockPos.class, boolean.class);
            capture.setAccessible(true);
            assertFalse(((MmmBlockBreakDetector.BreakAttempt) capture.invoke(null, client, pos, false)).excluded());
            client.screen = new net.minecraft.client.gui.screen.menu.GameMenuScreen();
            assertFalse(((MmmBlockBreakDetector.BreakAttempt) capture.invoke(null, client, pos, true)).excluded());
            client.screen = null;
            assertFalse(MiningStats.blocksCurrentBreak(client, true), "Respect a fork's disabled allow-tools option");
            ((HeadlessPlayer) client.player).hand = net.minecraft.item.ItemStack.EMPTY;
            assertTrue(MiningStats.blocksCurrentBreak(client, true));
            ((HeadlessPlayer) client.player).hand = new net.minecraft.item.ItemStack(net.minecraft.item.Items.DIAMOND_PICKAXE);
            assertNotNull(capture.invoke(null, client, pos, false), "Ordinary mining is always tracked locally");
            cached.set(null, bind.invoke(null, TestFlags.class, TestFlags.class));
            client.screen = new net.minecraft.client.gui.screen.menu.GameMenuScreen();
            var attempt = (MmmBlockBreakDetector.BreakAttempt) capture.invoke(null, client, pos, false);
            assertTrue(attempt.excluded(), "Missing Allow Tools excludes even without eligible attack input");
            client.screen = null;
            long lifetime = Configs.totalBlocksMined;
            long daily = MiningStats.getDailyBlocksMined();
            TestFlags.TWEAK_FAST_LEFT_CLICK.enabled = false;
            MmmBlockBreakDetector.completeBreak(attempt, false);
            MmmBlockBreakDetector.acknowledged(pos, Blocks.AIR.defaultState());
            MmmBlockBreakDetector.completeBreak(attempt, true);
            assertTrue(MmmBlockBreakDetector.awaitingExcludedBreak());
            MmmBlockBreakDetector.acknowledged(pos, Blocks.OBSIDIAN.defaultState());
            assertFalse(MmmBlockBreakDetector.awaitingExcludedBreak());
            assertEquals(1, MiningStats.adjustRawTotal("Offset check", 1), "Failed or denied breaks incur no offset");
            MmmBlockBreakDetector.completeBreak(attempt, true);
            if (net.minecraft.stat.Stats.blockMined(Blocks.OBSIDIAN) == null) {
                var init = net.minecraft.stat.Stats.class.getDeclaredMethod("initBlocksMinedStats");
                init.setAccessible(true);
                init.invoke(null);
            }
            var stats = new net.minecraft.stat.PlayerStats();
            ((HeadlessPlayer) client.player).stats = stats;
            stats.set(client.player, net.minecraft.stat.Stats.blockMined(Blocks.OBSIDIAN), 1);
            stats.set(client.player, net.minecraft.stat.Stats.blockMined(Blocks.CLAY), 8);
            com.mmm.tracker.BlockBreakdownTracker.captureVanillaStats(client, System.currentTimeMillis());
            MmmBlockBreakDetector.acknowledged(pos, Blocks.AIR.defaultState());
            MmmBlockBreakDetector.acknowledged(pos, Blocks.AIR.defaultState());
            com.mmm.tracker.BlockBreakdownTracker.onClientTick(client, System.currentTimeMillis());
            var imported = Configs.WORLD_STATS.stream().filter(w -> w.worldId.equals(
                    com.mmm.storage.WorldSessionContext.getCurrentWorldId())).findFirst().orElseThrow().blockBreakdown;
            assertEquals(8L, imported.get("minecraft:clay"));
            assertFalse(imported.containsKey("minecraft:obsidian"), "Early vanilla stats must be filtered after the ACK");
            assertEquals(1, MiningStats.adjustRawTotal("Offset check", 2), "An acknowledged break incurs exactly one offset");
            client.world = null;
            long now = System.currentTimeMillis();
            MiningStats.applyScoreboardTotalMined(1, "Digs", true, now);
            MiningStats.mergeLegacyStatsBlockBreakdown(java.util.Map.of("minecraft:obsidian", 1L), now);
            assertEquals(lifetime, Configs.totalBlocksMined);
            assertEquals(0L, MiningStats.getCurrentSourceTotalMined());
            assertEquals(0L, MiningStats.getSessionTotal());
            assertEquals(0L, MmmTimerState.getBestHourBlocks());
            assertEquals(daily, MiningStats.getDailyBlocksMined());

            MiningStats.recordBlockMined(Blocks.OBSIDIAN);
            for (int i = 0; i < 2; i++) {
                MiningStats.applyScoreboardTotalMined(2, "Digs", true, now + i + 1);
                MiningStats.mergeLegacyStatsBlockBreakdown(java.util.Map.of("minecraft:obsidian", 2L), now);
            }
            assertEquals(lifetime + 1L, Configs.totalBlocksMined);
            assertEquals(1L, MiningStats.getCurrentSourceTotalMined());
            assertEquals(1L, MiningStats.getSessionTotal());
            assertEquals(1L, MmmTimerState.getBestHourBlocks());
            assertEquals(1L, Configs.WORLD_STATS.stream().filter(w -> w.worldId.equals(
                    com.mmm.storage.WorldSessionContext.getCurrentWorldId())).findFirst().orElseThrow()
                    .blockBreakdown.get("minecraft:obsidian"));

            var raw = new SourceLeaderboardSnapshot("Test", "Digs", now, 9, java.util.List.of(
                    new SourceLeaderboardEntry("OtherMiner", 7, 1), new SourceLeaderboardEntry("LocalMiner", 2, 2)));
            var build = com.mmm.sync.CloudSyncManager.class.getDeclaredMethod("buildSourceLeaderboard", SourceLeaderboardSnapshot.class);
            build.setAccessible(true);
            var payload = (com.google.gson.JsonObject) build.invoke(null, raw);
            assertEquals(8L, payload.get("total_digs").getAsLong());
            var entries = payload.getAsJsonArray("entries");
            assertEquals(7L, entries.get(0).getAsJsonObject().get("digs").getAsLong());
            assertEquals(1L, entries.get(1).getAsJsonObject().get("digs").getAsLong());

            MiningStats.applyScoreboardTotalMined(100, "Digs", true, now);
            MiningStats.applyScoreboardTotalMined(0, "Secondary", true, now);
            MiningStats.applyScoreboardTotalMined(101, "Digs", true, now);
            assertEquals(100L, MiningStats.getCurrentSourceTotalMined(), "A different objective cannot retire this offset");
            MiningStats.applyScoreboardTotalMined(0, "Digs", true, now);
            MiningStats.applyScoreboardTotalMined(1, "Digs", true, now);
            assertEquals(0L, MiningStats.getCurrentSourceTotalMined(), "A lower raw score does not certify a reset");
            assertEquals(99L, MiningStats.adjustRawBlock("scoreboard", "minecraft:obsidian", 100));
            assertEquals(0L, MiningStats.adjustRawBlock("vanilla", "minecraft:obsidian", 0));
            assertEquals(100L, MiningStats.adjustRawBlock("scoreboard", "minecraft:obsidian", 101));
            assertEquals(0L, MiningStats.adjustRawBlock("vanilla", "minecraft:obsidian", 1));
        } finally {
            clear.invoke(null);
            MmmBlockBreakDetector.clear();
            client.world = null;
        }
    }

    @Test void pausedMiningDoesNotIncreaseSessionOrBestHour() {
        MiningStats.recordBlockMined(Blocks.STONE, null, Blocks.STONE.defaultState());
        MiningStats.togglePauseSession();
        long active = MiningStats.getSessionDurationMs();
        for (int i = 0; i < 7; i++) MiningStats.recordBlockMined(Blocks.STONE, null, Blocks.STONE.defaultState());
        assertEquals(1, MiningStats.getSessionTotal());
        assertEquals(1, MmmTimerState.getBestHourBlocks());
        assertEquals(active, MiningStats.getSessionDurationMs());
    }

    @Test void endingSessionPersistsBestHourAndBothDurationsWithoutDuplicating() throws Exception {
        SessionData session = MiningStats.getCurrentSession();
        session.totalBlocks = 10_123;
        session.blockBreakdown.put("minecraft:stone", 10_123L);
        session.captureBestHourBlocks(9_876);
        Field accumulated = MiningStats.class.getDeclaredField("pausedAccumulatedMs");
        accumulated.setAccessible(true);
        // Move the start backwards using a complete session snapshot, not a real-time wait.
        SessionData elapsed = new SessionData(System.currentTimeMillis() - 4_800_000L);
        elapsed.totalBlocks = session.totalBlocks;
        elapsed.blockBreakdown.putAll(session.blockBreakdown);
        elapsed.captureBestHourBlocks(9_876);
        Field current = MiningStats.class.getDeclaredField("currentSession");
        current.setAccessible(true); current.set(null, elapsed);
        accumulated.setLong(null, 1_200_000L);
        SessionData saved = MiningStats.finaliseSession();
        assertEquals(9_876, saved.getBestHourBlocks());
        assertTrue(Math.abs(saved.getActiveDurationMs() - 3_600_000) < 1_000);
        assertEquals(1_200_000, saved.getWallDurationMs() - saved.getActiveDurationMs());
        int count = SessionHistory.getHistory().size();
        MiningStats.finaliseSession();
        assertEquals(count, SessionHistory.getHistory().size());
        SessionHistory.loadForWorld("legacy-integration-test");
        assertTrue(SessionHistory.getHistory().stream().anyMatch(s -> s.startTimeMs == saved.startTimeMs && s.getBestHourBlocks() == 9_876));
    }

    @Test void blockIconsRetainFlattenedVariantIdentity() {
        assertEquals(3, LegacyBlockItems.icon("minecraft:diorite").getDamage());
        assertEquals(1, LegacyBlockItems.icon("minecraft:red_sand").getDamage());
        assertEquals(0, LegacyBlockItems.icon("minecraft:oak_log").getDamage());
        assertEquals(1, LegacyBlockItems.icon("minecraft:dark_oak_log").getDamage());
        assertEquals(0, LegacyBlockItems.icon("minecraft:oak_leaves").getDamage());
        assertEquals(1, LegacyBlockItems.icon("minecraft:dark_oak_leaves").getDamage());
        assertEquals(0, LegacyBlockItems.icon("minecraft:brown_mushroom_block").getDamage());
        assertEquals(0, LegacyBlockItems.icon("minecraft:mushroom_stem").getDamage());
        assertTrue(LegacyBlockItems.icon("minecraft:ancient_debris").isEmpty());
    }

    @Test void scoreboardReconciliationDoesNotBecomeSessionMining() {
        MiningStats.recordBlockMined(Blocks.STONE, null, Blocks.STONE.defaultState());
        MiningStats.applyScoreboardTotalMined(1_000_000, "Total Blocks Mined", true, System.currentTimeMillis());
        assertEquals(1_000_000, MiningStats.getCurrentSourceTotalMined());
        assertEquals(1, MiningStats.getSessionTotal());
        assertEquals(1, MmmTimerState.getBestHourBlocks());
    }

    @Test void legacyPartialStatsKeepObservedVariants() {
        MiningStats.recordBlockMined(Blocks.STONE, null, Blocks.STONE.getStateFromMetadata(3));
        MiningStats.mergeLegacyStatsBlockBreakdown(java.util.Map.of("minecraft:obsidian", 123L), System.currentTimeMillis());
        String worldId = com.mmm.storage.WorldSessionContext.getCurrentWorldInfo().id();
        var stats = Configs.WORLD_STATS.stream().filter(s -> s.worldId.equals(worldId)).findFirst().orElseThrow();
        assertEquals(1L, stats.blockBreakdown.get("minecraft:diorite"));
        assertEquals(123L, stats.blockBreakdown.get("minecraft:obsidian"));
        assertTrue(LegacyBlockIds.hasAmbiguousMinedStat("minecraft:stone"));
        assertFalse(LegacyBlockIds.hasAmbiguousMinedStat("minecraft:obsidian"));
    }

    @Test void escapeMenuPausesOnlySingleplayerAndPreservesManualPause() throws Exception {
        // Allocate a headless context for the real pause method, not a replacement session engine.
        sun.misc.Unsafe allocator = allocator();
        client.world = (net.minecraft.client.world.ClientWorld) allocator.allocateInstance(net.minecraft.client.world.ClientWorld.class);
        client.screen = new net.minecraft.client.gui.screen.menu.GameMenuScreen();
        var update = MiningStats.class.getDeclaredMethod("updateMenuPauseState", net.minecraft.client.Minecraft.class, long.class);
        update.setAccessible(true);
        update.invoke(null, client, System.currentTimeMillis());
        assertFalse(MiningStats.isSessionPaused(), "A multiplayer Escape menu must not pause the session");
        Field integrated = net.minecraft.client.Minecraft.class.getDeclaredField("isIntegratedServerRunning");
        integrated.setAccessible(true); integrated.setBoolean(client, true);
        Field server = net.minecraft.client.Minecraft.class.getDeclaredField("server");
        server.setAccessible(true); server.set(client, allocator.allocateInstance(net.minecraft.server.integrated.IntegratedServer.class));
        update.invoke(null, client, System.currentTimeMillis());
        assertTrue(MiningStats.isSessionPaused());
        client.screen = null;
        update.invoke(null, client, System.currentTimeMillis());
        assertFalse(MiningStats.isSessionPaused());
        MiningStats.togglePauseSession();
        client.screen = new net.minecraft.client.gui.screen.menu.GameMenuScreen();
        update.invoke(null, client, System.currentTimeMillis());
        client.screen = null;
        update.invoke(null, client, System.currentTimeMillis());
        assertTrue(MiningStats.isSessionPaused(), "Closing the menu must not undo an explicit manual pause");
    }
}
