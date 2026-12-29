package com.mmm.smoke;

import com.mmm.config.Configs;
import com.mmm.storage.*;
import com.mmm.tracker.*;
import com.mmm.ui.*;
import com.mmm.hud.SummaryScreen;
import java.nio.file.*;
import java.time.Duration;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.widget.*;
import net.minecraft.client.util.ScreenshotRecorder;

final class MiningFeaturesSmoke
{
    private int phase, ticks;
    private long started = System.currentTimeMillis();
    private CollectionBookScreen book;
    private MmmSettingsScreen settings;
    private SessionData demo;
    private SummaryScreen efficiency;
    private net.minecraft.world.GameMode originalMode;

    void install() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (phase == 99) return;
            try {
                if (System.currentTimeMillis() - started > 90_000) throw new AssertionError("Features smoke timeout: " + phase);
                if (phase == 0) {
                    client.options.pauseOnLostFocus = false;
                    var commands = net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.getActiveDispatcher();
                    var mmm = commands == null ? null : commands.getRoot().getChild("mmm");
                    if (mmm == null || mmm.getChild("collections") == null || mmm.getChild("timelapse") != null)
                        throw new AssertionError("Incorrect release command registration");
                    if (field(com.mmm.advancement.MmmAdvancementManager.class, "notificationRenderer") == null)
                        throw new AssertionError("Achievement renderer was not registered");
                    MiningStats.startNewSession();
                    client.setScreen(null);
                    checkClassification(client);
                    checkNonInstantDeepslate(client);
                    SidebarChecks.run(client);
                    CollectionChatSmoke.verify(client);
                    ticks = 0; phase = 1;
                } else if (phase == 1 && ++ticks > 12) {
                    shot(client, "leaderboard-sidebar.png");
                    Configs.Generic.MMM_LEADERBOARD_SIDEBAR.setBooleanValue(false);
                    com.mmm.leaderboard.LeaderboardSidebar.tick(client);
                    var session = MiningStats.getCurrentSession();
                    if (session.efficiency.tracked() == 0) throw new AssertionError("Live activity sampler inactive; igt=" + session.getActiveDurationMs()
                            + " active=" + MiningStats.isSessionActive() + " paused=" + MiningStats.isSessionPaused() + " screen=" + client.currentScreen);
                    client.setScreen(new InventoryScreen(client.player)); ticks = 0; phase = 2;
                } else if (phase == 2 && ++ticks > 12) {
                    if (MiningStats.getCurrentSession().efficiency.time(SessionEfficiency.Activity.INVENTORY) == 0)
                        throw new AssertionError("Inventory time not observed");
                    shot(client, "inventory-collections-book.png");
                    checkInventoryBook(client);
                    ticks = 0; phase = 20;
                } else if (phase == 20 && ++ticks > 12) {
                    shot(client, "inventory-collections-recipe-open.png");
                    var button = inventoryButton(client.currentScreen);
                    var access = (com.mmm.mixin.HandledScreenAccessor)client.currentScreen;
                    if (button.getX() != access.mmm$getInventoryX() + access.mmm$getInventoryWidth() - 20)
                        throw new AssertionError("Book did not follow recipe layout");
                    originalMode = client.interactionManager.getCurrentGameMode();
                    client.interactionManager.setGameMode(net.minecraft.world.GameMode.CREATIVE);
                    client.setScreen(new InventoryScreen(client.player));
                    if (!(client.currentScreen instanceof net.minecraft.client.gui.screen.ingame.CreativeInventoryScreen))
                        throw new AssertionError("Creative inventory did not open");
                    ticks = 0; phase = 21;
                } else if (phase == 21 && ++ticks > 12) {
                    shot(client, "inventory-collections-creative.png");
                    var creative = client.currentScreen;
                    var button = inventoryButton(creative);
                    if (button.getX() < 0 || button.getX() + button.getWidth() > creative.width)
                        throw new AssertionError("Creative book outside screen");
                    button.onPress();
                    if (!(client.currentScreen instanceof CollectionBookScreen)) throw new AssertionError("Creative book did not open collections");
                    client.currentScreen.close();
                    if (client.currentScreen != creative) throw new AssertionError("Creative inventory return failed");
                    client.interactionManager.setGameMode(originalMode);
                    client.setScreen(null);
                    MiningStats.togglePauseSession();
                    ticks = 0; phase = 3;
                } else if (phase == 3 && ++ticks > 12) {
                    var session = MiningStats.getCurrentSession();
                    if (!MiningStats.isSessionPaused()) throw new AssertionError("Session did not pause");
                    long before = session.efficiency.tracked();
                    for (int i = 0; i < 10; i++) EfficiencyTracker.tick(client);
                    if (before != session.efficiency.tracked()) throw new AssertionError("Paused samples gained time");
                    MiningStats.togglePauseSession();
                    client.options.getGuiScale().setValue(1); client.onResolutionChanged();
                    var world = Configs.getOrCreateWorldStats(WorldSessionContext.getCurrentWorldId(), "Smoke world", "singleplayer", "");
                    world.blockBreakdown = new java.util.LinkedHashMap<>(Map.of("minecraft:stone", 99_800L,
                            "minecraft:dirt", 10_000_000L, "minecraft:netherrack", 200_000L));
                    for (String block : java.util.List.of("diamond_ore", "emerald_ore", "deepslate_emerald_ore", "raw_iron_block", "spawner"))
                        world.blockBreakdown.put("minecraft:" + block, 1000L);
                    book = new CollectionBookScreen(null); client.setScreen(book);
                    checkBounds(book); ticks = 0; phase = 4;
                } else if (phase == 4 && ++ticks > 20) {
                    shot(client, "collections-categories.png");
                    Configs.WORLD_STATS.forEach(world -> world.blockBreakdown.keySet().removeIf(id -> CollectionProgress.cap(id) == 1000));
                    var otherWorld = Configs.getOrCreateWorldStats("collection-smoke-other", "Other world", "singleplayer", "");
                    otherWorld.blockBreakdown = new java.util.LinkedHashMap<>(Map.of("minecraft:stone", 1200L));
                    for (int i = 0; i < 20; i++) book.tick();
                    if (!Long.valueOf(101000).equals(((Map<?, ?>)field(book, "counts")).get("minecraft:stone")))
                        throw new AssertionError("All local worlds not included");
                    clickSlot(book, "World scope");
                    if (!Long.valueOf(99800).equals(((Map<?, ?>)field(book, "counts")).get("minecraft:stone")))
                        throw new AssertionError("Current world filter did not switch");
                    var websiteField = book.getClass().getDeclaredField("website"); websiteField.setAccessible(true);
                    websiteField.set(book, new CollectionWebsiteClient.Snapshot(Map.of("minecraft:stone", 800000L, "minecraft:diamond_ore", 1234L), 10));
                    clickSlot(book, "World scope");
                    if (!Long.valueOf(800000).equals(((Map<?, ?>)field(book, "counts")).get("minecraft:stone"))
                            || !Long.valueOf(1234).equals(((Map<?, ?>)field(book, "counts")).get("minecraft:diamond_ore")))
                        throw new AssertionError("Global website worlds missing or double counted");
                    LiveCollections.mined("minecraft:stone");
                    for (int i = 0; i < 20; i++) book.tick();
                    if (!Long.valueOf(800001).equals(((Map<?, ?>)field(book, "counts")).get("minecraft:stone")))
                        throw new AssertionError("Global collections did not include unsynced mining");
                    clickSlot(book, "World scope");
                    websiteField.set(book, null);
                    clickSlot(book, "Nether collections");
                    if (!field(book, "category").toString().equals("NETHER")) throw new AssertionError("Nether tab not selected");
                    clickSlot(book, "Ores collections");
                    if (!field(book, "category").toString().equals("ORES")) throw new AssertionError("Direct category switch failed");
                    clickSlot(book, "All collections");
                    var field = book.children().stream().filter(c -> c instanceof TextFieldWidget).map(c -> (TextFieldWidget)c).findFirst().orElseThrow();
                    book.setFocused(field);
                    for (char c : "stone".toCharArray()) book.charTyped(c, 0);
                    book.keyPressed(259, 0, 0);
                    if (!field.getText().equals("ston")) throw new AssertionError("Collection search/backspace failed");
                    field.setText("stone");
                    var counts = (Map<?, ?>) field(book, "counts");
                    if (!Long.valueOf(99800).equals(counts.get("minecraft:stone"))) throw new AssertionError("Wrong collection total");
                    worldStone(100_000L);
                    for (int i = 0; i < 20; i++) book.tick();
                    if (!Long.valueOf(100000).equals(((Map<?, ?>) field(book, "counts")).get("minecraft:stone"))) throw new AssertionError("Collection stale");
                    var completedTiers = (long[])field(book, "tierCompletions");
                    for (int i = 0; i < completedTiers.length; i++) {
                        long goal = CollectionProgress.OVERVIEW_MILESTONES.get(i);
                        long expected = (CollectionProgress.milestones("stone").contains(goal) && goal <= 100000 ? 1 : 0)
                                + (CollectionProgress.milestones("netherrack").contains(goal) && goal <= 200000 ? 1 : 0)
                                + (CollectionProgress.milestones("dirt").contains(goal) && goal <= 10000000 ? 1 : 0);
                        if (completedTiers[i] != expected) throw new AssertionError("Tier count wrong at " + goal);
                    }
                    if (((long[])field(book, "tierTotals"))[CollectionProgress.OVERVIEW_MILESTONES.indexOf(25000000L)] != 2)
                        throw new AssertionError("25M tier must include only two blocks");
                    book.init(client, 320, 240); checkBounds(book);
                    if ((int)field(book, "x") < 0 || (int)field(book, "y") < 0) throw new AssertionError("Collection panel overflows");
                    client.options.getGuiScale().setValue(1); client.onResolutionChanged();
                    field = book.children().stream().filter(c -> c instanceof TextFieldWidget).map(c -> (TextFieldWidget)c).findFirst().orElseThrow();
                    field.setText("");
                    clickSlot(book, "Next page");
                    if ((int)field(book, "page") != 1) throw new AssertionError("Collection pagination failed");
                    clickSlot(book, "Previous page");
                    clickSlot(book, "Sort collections");
                    ticks = 0; phase = 5;
                } else if (phase == 5 && ++ticks > 20) {
                    shot(client, "collections-grid.png");
                    client.options.getGuiScale().setValue(2); client.onResolutionChanged();
                    ticks = 0; phase = 24;
                } else if (phase == 24 && ++ticks > 20) {
                    shot(client, "collections-grid-small.png");
                    checkBounds(book);
                    ((TextFieldWidget)field(book, "searchField")).setText("gilded");
                    clickSlot(book, "Gilded Blackstone");
                    checkTierPanes(book, 5, 0);
                    book.init(client, 320, 240); checkBounds(book);
                    client.onResolutionChanged();
                    clickSlot(book, "Back");
                    ((TextFieldWidget)field(book, "searchField")).setText("oak log");
                    clickSlot(book, "Oak Log");
                    checkTierPanes(book, 7, 0);
                    clickSlot(book, "Back");
                    ((TextFieldWidget)field(book, "searchField")).setText("stone");
                    seedCollectionRank(client, "minecraft:stone", 28, 1000);
                    clickSlot(book, "Stone");
                    if (field(book, "selected") == null) throw new AssertionError("Collection details did not open");
                    if (book.children().stream().filter(CollectionSlotButton.class::isInstance).map(CollectionSlotButton.class::cast)
                            .noneMatch(c -> c.getMessage().getString().equals("Tier VIII")))
                        throw new AssertionError("The next Stone milestone should be visible immediately");
                    checkTierPanes(book, 16, 7);
                    book.init(client, 320, 240); checkBounds(book);
                    checkTierPanes(book, 16, 7);
                    client.onResolutionChanged();
                    ticks = 0; phase = 14;
                } else if (phase == 14 && ++ticks > 20) {
                    shot(client, "collections-tiers-small.png");
                    checkBounds(book);
                    client.options.getGuiScale().setValue(1); client.onResolutionChanged();
                    ticks = 0; phase = 15;
                } else if (phase == 15 && ++ticks > 20) {
                    shot(client, "collections-tiers.png");
                    clickSlot(book, "Pin collection");
                    if (!PinnedCollection.matches("minecraft:stone", false) || PinnedCollection.view().target() != 250000)
                        throw new AssertionError("Collection pin did not activate with next tier");
                    AsyncPersistence.flush(Duration.ofSeconds(3));
                    var saved = new com.google.gson.JsonObject();
                    var write = Configs.class.getDeclaredMethod("writeCustomState", com.google.gson.JsonObject.class);
                    write.setAccessible(true); write.invoke(null, saved);
                    Configs.pinnedCollectionBlock = "";
                    Configs.pinnedCollectionWorld = "";
                    Configs.pinnedCollectionPlayer = "";
                    var read = Configs.class.getDeclaredMethod("readCustomState", com.google.gson.JsonObject.class);
                    read.setAccessible(true); read.invoke(null, saved);
                    if (!PinnedCollection.matches("minecraft:stone", false)) throw new AssertionError("Pin did not survive config reload");
                    worldStone(10000000);
                    var sample = PinnedCollection.class.getDeclaredField("nextSample"); sample.setAccessible(true); sample.setLong(null, 0);
                    PinnedCollection.tick(client);
                    if (PinnedCollection.view().completed() || PinnedCollection.view().target() != 15000000)
                        throw new AssertionError("Stone pin failed to advance to 15M");
                    worldStone(25000000);
                    for (int i = 0; i < 20; i++) book.tick();
                    if ((int)field(book, "firstEarned") != 8 || (int)field(book, "lastEarned") != 16)
                        throw new AssertionError("Only newly reached tiers should pulse");
                    long earnedAt = (long)field(book, "earnedAt");
                    for (int i = 0; i < 20; i++) book.tick();
                    if ((long)field(book, "earnedAt") != earnedAt) throw new AssertionError("Refresh replayed the unlock");
                    checkTierPanes(book, 16, 16);
                    sample.setLong(null, 0); PinnedCollection.tick(client);
                    if (!PinnedCollection.view().completed() || PinnedCollection.view().fraction() != 1)
                        throw new AssertionError("Completed pin failed");
                    worldStone(125000); sample.setLong(null, 0); PinnedCollection.tick(client);
                    if (PinnedCollection.view().count() != 125000 || PinnedCollection.view().target() != 250000)
                        throw new AssertionError("Pin did not update with local mining count");
                    client.setScreen(null);
                    ticks = 0; phase = 18;
                } else if (phase == 18 && ++ticks > 20) {
                    shot(client, "collections-pinned-hud.png");
                    client.setScreen(book);
                    clickSlot(book, "Unpin collection");
                    if (PinnedCollection.hasPin() || PinnedCollection.view() != null) throw new AssertionError("Unpin did not clear HUD");
                    clickSlot(book, "Back");
                    if (field(book, "selected") != null) throw new AssertionError("Back to block grid failed");
                    clickSlot(book, "Collection progress");
                    if (field(book, "category") != null) throw new AssertionError("Red book did not return to tier overview");
                    var progressBook = book.children().stream().filter(c -> c instanceof CollectionSlotButton)
                            .map(c -> (CollectionSlotButton)c).filter(c -> c.getMessage().getString().equals("Collection progress")).findFirst().orElseThrow();
                    if (progressBook.details.get().stream().noneMatch(line -> line.getString().contains("discovered /") && line.getString().endsWith("mastered")))
                        throw new AssertionError("Book tooltip missing collection summary");
                    book.init(client, 320, 240); checkBounds(book);
                    for (int i = 0; i < 40; i++) book.mouseScrolled((int)field(book, "x") + 20, (int)field(book, "gridY") + 20, 0, -1);
                    var maxScroll = book.getClass().getDeclaredMethod("maxOverviewScroll"); maxScroll.setAccessible(true);
                    if ((int)field(book, "overviewScroll") != (int)maxScroll.invoke(book) || (int)field(book, "overviewScroll") <= 0)
                        throw new AssertionError("Final overview tiers unreachable on small screen");
                    client.onResolutionChanged();
                    demo = new SessionData(1700000000000L); demo.endTimeMs = demo.startTimeMs + 3600000;
                    int[] seconds = {2100, 300, 450, 200, 100, 150};
                    for (int i = 0; i < seconds.length; i++) for (int s = 0; s < seconds[i] * 4; s++)
                        demo.efficiency.add(SessionEfficiency.Activity.values()[i], 250);
                    EfficiencyStore.save(demo); AsyncPersistence.flush(Duration.ofSeconds(3));
                    var restored = EfficiencyStore.load(demo).get();
                    if (restored.tracked() != demo.efficiency.tracked()) throw new AssertionError("Saved efficiency lost");
                    demo.totalBlocks = 55000;
                    demo.blockBreakdown.put("minecraft:stone", 55000L);
                    for (int i = 0; i < 60; i++) demo.miningRateBuckets.add(900);
                    demo.efficiency = new SessionEfficiency();
                    client.getWindow().setWindowedSize(1280, 900);
                    efficiency = new SummaryScreen(demo, null); client.setScreen(efficiency);
                    checkBounds(efficiency); ticks = 0; phase = 6;
                } else if (phase == 6 && ++ticks > 20) {
                    shot(client, "efficiency-large.png");
                    if (demo.efficiency.tracked() != 3300000) throw new AssertionError("Summary did not load saved activity");
                    client.options.getGuiScale().setValue(2); client.onResolutionChanged();
                    efficiency.mouseScrolled(efficiency.width - 30, 130, 0, -5);
                    ticks = 0; phase = 7;
                } else if (phase == 7 && ++ticks > 20) {
                    shot(client, "efficiency-small.png");
                    efficiency.init(client, 320, 240); checkBounds(efficiency);
                    ticks = 0; phase = 8;
                } else if (phase == 8 && ++ticks > 4) {
                    int before = (int)field(efficiency, "leftScroll");
                    efficiency.mouseScrolled(90, 140, 0, -1);
                    if ((int)field(efficiency, "leftScroll") <= before) throw new AssertionError("Summary scrolling failed");
                    efficiency.mouseScrolled(90, 140, 0, -100);
                    if ((int)field(efficiency, "leftScroll") != (int)field(efficiency, "maxLeft")) throw new AssertionError("Summary bottom unreachable");
                    var search = (TextFieldWidget)field(efficiency, "searchField");
                    if (!search.visible) throw new AssertionError("Summary search inaccessible");
                    search.setText("stone");
                    var exit = SummaryScreen.worldExit(demo, null, "Smoke world");
                    client.setScreen(exit); exit.init(client, 320, 240); checkBounds(exit);
                    button(exit, "Full details").onPress();
                    checkBounds(exit);
                    if (!((TextFieldWidget)field(exit, "searchField")).visible) throw new AssertionError("World exit search inaccessible");
                    exit.close();
                    button(exit, "Done").onPress();
                    if (client.currentScreen != null) throw new AssertionError("Close failed");
                    checkCollectionPreferences(client);
                    client.getTutorialManager().setStep(net.minecraft.client.tutorial.TutorialStep.NONE);
                    client.getToastManager().clear();
                    client.getWindow().setWindowedSize(1280,720);
                    client.options.getGuiScale().setValue(2); client.onResolutionChanged();
                    settings = new MmmSettingsScreen(null);
                    client.setScreen(settings);
                    ticks = 0; phase = 30;
                } else if (phase == 30) {
                    ticks++;
                    motionFrame(client,"settings",ticks);
                    if (ticks == 5) {
                        if (!settingsCategory().equals("Everyday settings")) throw new AssertionError("Expected Everyday entry");
                        client.setNavigationType(net.minecraft.client.gui.navigation.GuiNavigationType.KEYBOARD_TAB);
                        settings.setFocused(button(settings, "Everyday settings"));
                    }
                    if (ticks == 19) {
                        var hud = button(settings, "HUD");
                        for (int i = 0; i < settings.children().size() && settings.getFocused() != hud; i++)
                            settings.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_TAB, 0, 0);
                        if (settings.getFocused() != hud || !hud.isFocused() || !settingsCategory().equals("Everyday settings"))
                            throw new AssertionError("Tab did not focus the HUD rail without opening it");
                        if (!settings.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0))
                            throw new AssertionError("Focused HUD rail did not accept Enter");
                    }
                    if (ticks == 29) {
                        var hudX = (TextFieldWidget)((Map<?, ?>)field(settings, "textFields")).get(Configs.Generic.HUD_X);
                        if (!settingsCategory().equals("HUD") || !hudX.isVisible()
                                || !((java.util.List<?>)field(settings, "navigationButtons")).isEmpty())
                            throw new AssertionError("Keyboard activation did not reveal inline HUD settings");
                        shot(client,"settings-category-board.png");
                    }
                    if (ticks == 36) {
                        worldStone(240000);
                        book = new CollectionBookScreen(null); client.setScreen(book);
                        if ((boolean)field(book,"allWorlds")) clickSlot(book,"World scope");
                        clickSlot(book,"All collections");
                        ((TextFieldWidget)field(book,"searchField")).setText("stone");
                        clickSlot(book,"Stone");
                        book.setFocused(null);
                        ticks = 0; phase = 31;
                    }
                } else if (phase == 31) {
                    ticks++;
                    motionFrame(client,"collections",ticks);
                    if (ticks == 10) clickSlot(book,"Tier IX");
                    if (ticks == 20) {
                        if (((CollectionBoardState)field(book,"board")).inspectedTier() != 9 || PinnedCollection.hasPin())
                            throw new AssertionError("Inspection changed the pin or lost the inspected tier");
                        shot(client,"collections-tier-board.png");
                        clickSlot(book,"Tier IX");
                        worldStone(250000);
                        for (int i=0;i<20;i++) book.tick();
                    }
                    if (ticks < 38) return;
                    if (((CollectionBoardState)field(book,"board")).inspectedTier() != 0 || (int)field(book,"lastEarned") != 8)
                        throw new AssertionError("Next tier did not advance after releasing inspection");
                    client.setScreen(settings);
                    ticks = 0; phase = 32;
                } else if (phase == 32 && ++ticks > 8) {
                    clickButton(settings, "Website Link");
                    if (!(client.currentScreen instanceof WebsiteLinkScreen)) throw new AssertionError("Header did not open account linking");
                    ticks = 0; phase = 33;
                } else if (phase == 33 && ++ticks > 8) {
                    var account = (WebsiteLinkScreen)client.currentScreen;
                    var submit = button(account, "Link Account");
                    if (submit.active || !button(account, "Open Website").active) throw new AssertionError("Invalid unlinked form");
                    shot(client, "settings-website-link.png");
                    var input = (TextFieldWidget)field(account, "code");
                    input.setText("ab-c1234");
                    if (!submit.active || !input.getText().equals("ABC1234")) throw new AssertionError("Code validation failed");
                    account.resize(client, 320, 240);
                    if (!((TextFieldWidget)field(account, "code")).getText().equals("ABC1234")) throw new AssertionError("Resize lost draft");
                    checkBounds(account);
                    account.keyPressed(256, 0, 0);
                    if (client.currentScreen != settings) throw new AssertionError("Back did not restore settings");
                    ((TextFieldWidget)field(settings, "searchField")).setText("Website Link");
                    ticks = 0; phase = 34;
                } else if (phase == 34 && ++ticks > 5) {
                    var targets = (java.util.List<?>)field(settings, "clickTargets");
                    var open = targets.getLast();
                    settings.mouseClicked((int)field(open, "x") + 3, (int)field(open, "y") + 3, 0);
                    if (!(client.currentScreen instanceof WebsiteLinkScreen)) throw new AssertionError("Search did not open account linking");
                    client.currentScreen.close();
                    for (Screen editor : java.util.List.of(new GoalSoundSettingsScreen(settings), new PerimeterBlockListScreen(settings),
                            new MmmChatIgnoreListScreen(settings), new SyncScoreboardScreen(settings))) {
                        client.setScreen(editor);
                        // The old left rail would consume this click and open another screen.
                        editor.mouseClicked(13, 54, 0);
                        if (client.currentScreen != editor) throw new AssertionError("Hidden sidebar in " + editor.getTitle());
                        editor.close();
                        if (client.currentScreen != settings) throw new AssertionError("Wrong editor return screen");
                    }
                    client.options.getGuiScale().setValue(1); client.onResolutionChanged();
                    client.setScreen(new MmmColorEditorScreen(settings, Configs.Generic.HUD_TITLE_HEX_COLOR, null));
                    ticks = 0; phase = 35;
                } else if ((phase == 35 || phase == 36) && ++ticks > 6) {
                    var picker = (MmmColorEditorScreen)client.currentScreen;
                    var hex = (TextFieldWidget)field(picker, "hexField");
                    hex.setText("#8080FF00");
                    int x = (int)field(picker, "planeX"), y = (int)field(picker, "planeY");
                    if (!picker.mouseClicked(x, y, 0)) throw new AssertionError("Color field missed its white corner");
                    picker.mouseReleased(x, y, 0);
                    if (!hex.getText().equalsIgnoreCase("#80FFFFFF")) throw new AssertionError("Picker lost alpha or missed white endpoint");
                    int right = x + (int)field(picker, "planeWidth") - 1, bottom = y + (int)field(picker, "planeHeight") - 1;
                    picker.mouseClicked(right, bottom, 0); picker.mouseReleased(right, bottom, 0);
                    if (!hex.getText().equalsIgnoreCase("#80000000")) throw new AssertionError("Picker missed black endpoint");
                    hex.setText("#8080FF00");
                    shot(client, phase == 35 ? "picker-scale-1.png" : "picker-scale-2.png");
                    if (phase == 35) {
                        client.options.getGuiScale().setValue(2); client.onResolutionChanged();
                        ticks = 0; phase = 36; return;
                    }
                    picker.close();
                    if (client.currentScreen != settings) throw new AssertionError("Color picker did not return to Settings");
                    client.setScreen(new GoalSoundSettingsScreen(settings));
                    ticks = 0; phase = 37;
                } else if (phase == 37 && ++ticks > 6) {
                    shot(client, "settings-sounds.png");
                    button(client.currentScreen, "Done").onPress();
                    if (client.currentScreen != settings) throw new AssertionError("Sound editor Done lost parent");
                    ((TextFieldWidget)field(settings, "searchField")).setText("");
                    clickButton(settings, "Hotkeys");
                    if (!(client.currentScreen instanceof com.mmm.gui.GuiConfigs)) throw new AssertionError("Header Hotkeys missed");
                    ticks = 0; phase = 38;
                } else if (phase == 38 && ++ticks > 6) {
                    shot(client, "settings-hotkeys.png");
                    clickButton(client.currentScreen, "Back");
                    if (client.currentScreen != settings || !settingsCategory().equals("HUD"))
                        throw new AssertionError("Hotkeys Back lost originating HUD category");
                    ticks = 0; phase = 39;
                } else if (phase == 39 && ++ticks > 5) {
                    clickButton(settings, "Tools");
                    ticks = 0; phase = 40;
                } else if (phase == 40 && ++ticks > 8) {
                    shot(client, "settings-tools.png");
                    if (!settingsCategory().equals("Tools") || !((java.util.List<?>)field(settings, "navigationButtons"))
                            .contains(button(settings, "Projects"))) throw new AssertionError("Projects tile missing from Tools");
                    clickButton(settings, "Projects");
                    if (!(client.currentScreen instanceof ProjectManagerScreen)) throw new AssertionError("Projects tile opened wrong screen");
                    ticks = 0; phase = 41;
                } else if (phase == 41 && ++ticks > 6) {
                    shot(client, "settings-projects.png");
                    clickButton(client.currentScreen, "Back");
                    if (client.currentScreen != settings || !settingsCategory().equals("Tools")
                            || !((java.util.List<?>)field(settings, "navigationButtons")).contains(button(settings, "Projects")))
                        throw new AssertionError("Projects Back lost Tools directory");
                    phase = 99;
                    Files.writeString(Path.of("mmm-features-smoke-result.txt"), "PASS: inventory book, collections, mining, settings routes, color picker at GUI scales 1 and 2, screenshots");
                    System.out.println("MMM_FEATURES_SMOKE_PASS"); client.scheduleStop();
                }
            } catch (Throwable error) {
                phase = 99; error.printStackTrace();
                try { Files.writeString(Path.of("mmm-features-smoke-result.txt"), "FAIL: " + error); } catch (Exception ignored) {}
                client.scheduleStop();
            }
        });
    }
    private static Object field(Object object, String name) throws Exception {
        Class<?> owner = object instanceof SummaryScreen ? SummaryScreen.class.getSuperclass()
                : object instanceof Class<?> type ? type : object.getClass();
        var field = owner.getDeclaredField(name);
        field.setAccessible(true); return field.get(object instanceof Class<?> ? null : object);
    }
    private static ButtonWidget button(Screen screen, String label) {
        return screen.children().stream().filter(ButtonWidget.class::isInstance).map(ButtonWidget.class::cast)
                .filter(b -> b.visible && b.getMessage().getString().equals(label)).findFirst().orElseThrow();
    }
    private String settingsCategory() throws Exception {
        return ((SettingsNavigation.Page<?, ?>)field(settings, "currentPage")).title();
    }
    private static void clickButton(Screen screen, String label) {
        var b = button(screen, label);
        if (!b.active || !screen.mouseClicked(b.getX() + b.getWidth()/2.0, b.getY() + b.getHeight()/2.0, 0))
            throw new AssertionError("Inactive button: " + label);
    }
    private static void checkCollectionPreferences(MinecraftClient client) throws Exception {
        var screen = new CollectionBookScreen(null);
        client.setScreen(screen);
        clickSlot(screen, "Ores collections");
        clickSlot(screen, "Progress filter");
        clickSlot(screen, "Sort collections");
        clickSlot(screen, "World scope");
        int filter = (int)field(screen, "filter"), sort = (int)field(screen, "sort");
        boolean global = (boolean)field(screen, "allWorlds");
        ((TextFieldWidget)field(screen, "searchField")).setText("iron");
        screen.close();
        AsyncPersistence.flush(Duration.ofSeconds(5));
        Configs.Generic.COLLECTION_SORT.resetToDefault();
        Configs.Generic.COLLECTION_FILTER.resetToDefault();
        Configs.Generic.COLLECTION_CATEGORY.resetToDefault();
        Configs.Generic.COLLECTION_GLOBAL.setBooleanValue(!global);
        Configs.loadFromFile();
        var reopened = new CollectionBookScreen(null);
        client.setScreen(reopened);
        if ((int)field(reopened, "filter") != filter || (int)field(reopened, "sort") != sort
                || (boolean)field(reopened, "allWorlds") != global || !field(reopened, "category").toString().equals("ORES")
                || !((TextFieldWidget)field(reopened, "searchField")).getText().isEmpty())
            throw new AssertionError("Collection choices did not survive a config reload and reopen");
        reopened.close();
    }
    private static InventoryCollectionButton inventoryButton(Screen screen) {
        return screen.children().stream().filter(c -> c instanceof InventoryCollectionButton)
                .map(c -> (InventoryCollectionButton)c).findFirst().orElseThrow();
    }
    private static void checkInventoryBook(MinecraftClient client) {
        Screen inventory = client.currentScreen;
        var button = inventoryButton(inventory);
        checkBounds(inventory);
        client.player.currentScreenHandler.setCursorStack(new net.minecraft.item.ItemStack(net.minecraft.item.Items.STONE));
        button.onPress();
        if (client.currentScreen != inventory || client.player.currentScreenHandler.getCursorStack().getCount() != 1)
            throw new AssertionError("Book interfered with a held stack");
        client.player.currentScreenHandler.setCursorStack(net.minecraft.item.ItemStack.EMPTY);
        button.onPress();
        if (!(client.currentScreen instanceof CollectionBookScreen)) throw new AssertionError("Inventory book did not open Collections");
        client.currentScreen.close();
        if (client.currentScreen != inventory) throw new AssertionError("Collections did not return to inventory");
        long buttons = inventory.children().stream().filter(c -> c instanceof InventoryCollectionButton).count();
        if (buttons != 1) throw new AssertionError("Duplicate inventory book after reopening");
        inventory.children().stream().filter(c -> c instanceof TexturedButtonWidget)
                .map(c -> (TexturedButtonWidget)c).findFirst().orElseThrow().onPress();
    }
    private static void checkTierPanes(Screen screen, int total, int green) throws Exception {
        int opened = (int)field(screen, "detailPage");
        while ((int)field(screen, "detailPage") > 0) clickSlot(screen, "Previous milestones");
        int completed = 0, found = 0;
        var labels = new java.util.HashSet<String>();
        do {
            checkBounds(screen);
            var panes = screen.children().stream().filter(c -> c instanceof CollectionSlotButton)
                    .map(c -> (CollectionSlotButton)c).filter(c -> c.getMessage().getString().startsWith("Tier ")).toList();
            for (var pane : panes) {
                if (!labels.add(pane.getMessage().getString())) throw new AssertionError("Duplicate milestone page");
                if (pane.getY() + pane.getHeight() > (int)field(screen, "footerY") - 4)
                    throw new AssertionError("Milestone overlaps footer");
                String state = field(pane, "tier").toString();
                String expected = found < green ? "EARNED" : found == green ? "NEXT" : "LOCKED";
                if (!state.equals(expected)) throw new AssertionError("Unexpected milestone state: " + state + " at " + found);
                if (state.equals("EARNED")) completed++;
                if (pane.details.get().stream().noneMatch(line -> line.getString().contains("Milestone:")))
                    throw new AssertionError("Milestone tooltip missing target");
                found++;
            }
            var next = screen.children().stream().filter(c -> c instanceof CollectionSlotButton)
                    .map(c -> (CollectionSlotButton)c).filter(c -> c.getMessage().getString().equals("Next milestones") && c.active).findFirst();
            if (next.isEmpty()) break;
            next.get().onPress();
        } while (true);
        if (found != total) throw new AssertionError("Wrong number of glass-pane tiers: " + found + "/" + total);
        if (completed != green) throw new AssertionError("Tier pane colors did not update: " + completed + "/" + green);
        while ((int)field(screen, "detailPage") > opened) clickSlot(screen, "Previous milestones");
    }

    private static void clickSlot(Screen screen, String label) {
        screen.children().stream().filter(c -> c instanceof CollectionSlotButton)
                .map(c -> (CollectionSlotButton)c).filter(c -> c.getMessage().getString().equals(label)).findFirst().orElseThrow().onPress();
    }
    private static void checkClassification(MinecraftClient client) throws Exception {
        var method = EfficiencyTracker.class.getDeclaredMethod("classify", MinecraftClient.class, boolean.class, boolean.class);
        method.setAccessible(true);
        if (method.invoke(null, client, true, false) != SessionEfficiency.Activity.MOVING) throw new AssertionError("Moving misclassified");
        if (method.invoke(null, client, false, true) != SessionEfficiency.Activity.MINING) throw new AssertionError("Harvest misclassified");
        var pos = client.player.getBlockPos().add(2, 0, 0);
        var original = client.world.getBlockState(pos);
        var target = client.crosshairTarget;
        var breaking = client.interactionManager.getClass().getDeclaredField("breakingBlock"); breaking.setAccessible(true);
        boolean wasBreaking = breaking.getBoolean(client.interactionManager);
        try {
            client.world.setBlockState(pos, net.minecraft.block.Blocks.STONE.getDefaultState());
            client.crosshairTarget = new net.minecraft.util.hit.BlockHitResult(net.minecraft.util.math.Vec3d.ofCenter(pos), net.minecraft.util.math.Direction.UP, pos, false);
            client.options.attackKey.setPressed(true); breaking.setBoolean(client.interactionManager, true);
            if (method.invoke(null, client, false, false) != SessionEfficiency.Activity.NON_INSTANT) throw new AssertionError("Slow breaking misclassified");
        } finally {
            client.world.setBlockState(pos, original); client.crosshairTarget = target;
            client.options.attackKey.setPressed(false); breaking.setBoolean(client.interactionManager, wasBreaking);
        }
    }
    private static void checkBounds(Screen screen) {
        for (var child : screen.children()) if (child instanceof ClickableWidget widget && widget.visible)
            if (widget.getX() < 0 || widget.getX() + widget.getWidth() > screen.width || widget.getY() < 0 || widget.getY() + widget.getHeight() > screen.height)
                throw new AssertionError("Widget overflows: " + widget.getMessage().getString());
    }
    private static void checkNonInstantDeepslate(MinecraftClient client) {
        var pos = client.player.getBlockPos().add(4, 0, 0);
        var original = client.world.getBlockState(pos);
        var mode = client.interactionManager.getCurrentGameMode();
        var hand = client.player.getMainHandStack();
        String world = WorldSessionContext.getCurrentWorldId();
        long before = LiveCollections.localCounts(Map.of(), world).get("mmm:non_insta_deepslate");
        try {
            client.interactionManager.setGameMode(net.minecraft.world.GameMode.SURVIVAL);
            client.player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, net.minecraft.item.ItemStack.EMPTY);
            client.world.setBlockState(pos, net.minecraft.block.Blocks.DEEPSLATE.getDefaultState());
            var attempt = com.mmm.timer.MmmBlockBreakDetector.beginBreak(pos);
            com.mmm.timer.MmmBlockBreakDetector.completeBreak(attempt, true);
            client.world.setBlockState(pos, net.minecraft.block.Blocks.AIR.getDefaultState());
            com.mmm.timer.MmmBlockBreakDetector.acknowledged(client.world, pos, net.minecraft.block.Blocks.AIR.getDefaultState());
            com.mmm.timer.MmmBlockBreakDetector.acknowledged(client.world, pos, net.minecraft.block.Blocks.AIR.getDefaultState());
            if (LiveCollections.localCounts(Map.of(), world).get("mmm:non_insta_deepslate") != before + 1)
                throw new AssertionError("Non-insta Deepslate was missed or counted twice");
        } finally {
            client.world.setBlockState(pos, original);
            client.player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND, hand);
            client.interactionManager.setGameMode(mode);
            com.mmm.timer.MmmBlockBreakDetector.clear();
        }
    }
    private static void worldStone(long count) {
        Configs.WORLD_STATS.stream().filter(world -> world.worldId.equals(WorldSessionContext.getCurrentWorldId()))
                .forEach(world -> world.blockBreakdown.put("minecraft:stone", count));
    }
    private static void shot(MinecraftClient client, String file) {
        ScreenshotRecorder.saveScreenshot(client.runDirectory, file, client.getFramebuffer(), message -> {});
    }
    private static void motionFrame(MinecraftClient client, String screen, int frame) {
        if ("true".equalsIgnoreCase(System.getenv("MMM_BOARD_CAPTURE")))
            shot(client, String.format(java.util.Locale.ROOT,"motion-%s-%03d.png",screen,frame));
    }
    private static void seedCollectionRank(MinecraftClient client, String block, long rank, long population) throws Exception {
        var cacheField = CollectionRankClient.class.getDeclaredField("CACHE"); cacheField.setAccessible(true);
        var cachedType = Class.forName("com.mmm.tracker.CollectionRankClient$Cached");
        var constructor = cachedType.getDeclaredConstructors()[0]; constructor.setAccessible(true);
        var value = new CollectionRankClient.Rank(CollectionRankClient.Status.RANKED, rank, population);
        var cached = constructor.newInstance(java.util.concurrent.CompletableFuture.completedFuture(value), System.currentTimeMillis() + 120000);
        synchronized (CollectionRankClient.class) {
            ((Map)cacheField.get(null)).put(block + ":" + client.player.getGameProfile().getName().toLowerCase(java.util.Locale.ROOT), cached);
        }
    }
}
