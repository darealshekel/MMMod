package com.mmm.inventory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AutoFillItemsTest {
    @TempDir Path dir;
    @BeforeEach void start() { AutoFillItems.configure(dir.resolve("settings.properties").toFile()); }

    static final class Box implements AutoFillItems.Container {
        final List<String> actions = new ArrayList<>();
        boolean current = true, closeAfterMove;
        public boolean current() { return current; }
        public int slotCount() { return 5; }
        public String playerItemId(int slot) {
            return new String[] {null, "minecraft:stone", "minecraft:dirt", null, "minecraft:stone"}[slot];
        }
        public void quickMove(int slot) { actions.add("move " + slot); if (closeAfterMove) current = false; }
        public void close() { actions.add("close"); }
    }

    @Test void staysOutOfNormalInteractionsUntilConfigured() {
        Box box = new Box();
        assertFalse(AutoFillItems.transferAndClose(box));
        AutoFillItems.toggle();
        assertFalse(AutoFillItems.transferAndClose(box));
        assertTrue(box.actions.isEmpty());
    }

    @Test void fillsOnlyListedPlayerStacksBeforeClosing() {
        AutoFillItems.add("stone");
        AutoFillItems.toggle();
        Box box = new Box();
        assertTrue(AutoFillItems.transferAndClose(box));
        assertEquals(Arrays.asList("move 1", "move 4", "close"), box.actions);
    }

    @Test void changedContainerIsNeverClickedOrClosed() {
        AutoFillItems.add("stone");
        AutoFillItems.toggle();
        Box box = new Box();
        box.closeAfterMove = true;
        assertFalse(AutoFillItems.transferAndClose(box));
        assertEquals(Arrays.asList("move 1"), box.actions);
    }

    @Test void listChangesPersistWithoutSilentlyAcceptingBadIds() {
        assertTrue(AutoFillItems.add(" Stone "));
        assertFalse(AutoFillItems.add("minecraft:stone"));
        assertTrue(AutoFillItems.add("example:ore"));
        assertFalse(AutoFillItems.replace(Arrays.asList("invalid id")));
        assertFalse(AutoFillItems.add("minecraft:air"));
        assertTrue(AutoFillItems.remove("stone"));
        assertTrue(AutoFillItems.toggle());
        AutoFillItems.configure(dir.resolve("other.properties").toFile());
        assertFalse(AutoFillItems.enabled());
        AutoFillItems.configure(dir.resolve("settings.properties").toFile());
        assertTrue(AutoFillItems.enabled());
        assertEquals(Arrays.asList("example:ore"), AutoFillItems.items());
    }

    @Test void skippedBoxesNeverAuthorizeAHiddenScreenOrTransfer() {
        AutoFillItems.add("stone");
        AutoFillItems.toggle();
        Object player = new Object(), world = new Object();
        ShulkerOpenIntent request = new ShulkerOpenIntent();
        Box box = new Box();
        assertTrue(AutoFillItems.toggleColor("light_blue"));
        request.click(player, world, "minecraft:blue_shulker_box");
        request.click(player, world, "minecraft:light_blue_shulker_box");
        assertFalse(request.consumeClick(player, world));
        assertFalse(request.awaitingContents(1));
        request.contents(1, box.slotCount());
        assertTrue(box.actions.isEmpty());
        request.click(player, world, "minecraft:blue_shulker_box");
        assertTrue(request.consumeClick(player, world));
        request.awaitContents(2, box);
        request.contents(2, box.slotCount());
        assertEquals(Arrays.asList("move 1", "move 4", "close"), box.actions);
    }

    @Test void exclusionsAreIndependentAndPersistWithItemAndHotkeyChanges() {
        assertFalse(AutoFillItems.toggleColor("invalid"));
        for (String color : AutoFillItems.COLORS) {
            String id = "minecraft:" + (color.equals("undyed") ? "" : color + "_") + "shulker_box";
            assertFalse(AutoFillItems.skipsBox(id));
            assertTrue(AutoFillItems.toggleColor(color));
            assertTrue(AutoFillItems.skipsBox(id));
        }
        AutoFillItems.add("stone");
        AutoFillItems.toggle();
        AutoFillItems.configure(dir.resolve("other.properties").toFile());
        assertTrue(AutoFillItems.skippedColors().isEmpty());
        AutoFillItems.configure(dir.resolve("settings.properties").toFile());
        assertEquals(17, AutoFillItems.skippedColors().size());
        assertTrue(AutoFillItems.skipsBox("minecraft:silver_shulker_box"));
        assertTrue(AutoFillItems.toggleColor("light_blue"));
        assertFalse(AutoFillItems.skipsBox("minecraft:light_blue_shulker_box"));
        assertTrue(AutoFillItems.skipsBox("minecraft:blue_shulker_box"));
        assertTrue(AutoFillItems.accepts("minecraft:stone"));
    }

    @Test void onlyTheOriginalClickAndInitialInventoryCanAuthorizeOneFill() {
        AutoFillItems.add("stone");
        AutoFillItems.toggle();
        Object player = new Object(), world = new Object();
        ShulkerOpenIntent request = new ShulkerOpenIntent(() -> 100L);
        Box box = new Box();
        request.click(player, world, "minecraft:shulker_box");
        assertFalse(request.consumeClick(new Object(), world));
        assertFalse(request.consumeClick(player, world));
        request.click(player, world, "minecraft:shulker_box");
        assertTrue(request.consumeClick(player, world));
        request.awaitContents(8, box);
        request.contents(7, box.slotCount());
        assertTrue(box.actions.isEmpty());
        request.contents(8, box.slotCount());
        request.contents(8, box.slotCount());
        assertEquals(Arrays.asList("move 1", "move 4", "close"), box.actions);
    }

    @Test void delayedOrIncompleteInventoryLeavesVanillaGuiAlone() {
        AutoFillItems.add("stone");
        AutoFillItems.toggle();
        long[] nanos = {0};
        ShulkerOpenIntent request = new ShulkerOpenIntent(() -> nanos[0]);
        Object player = new Object(), world = new Object();
        Box box = new Box();
        request.click(player, world, "minecraft:shulker_box");
        nanos[0] += 3_000_000_000L;
        assertFalse(request.consumeClick(player, world));
        request.awaitContents(3, box);
        nanos[0] += 3_000_000_000L;
        request.contents(3, box.slotCount());
        request.awaitContents(4, box);
        request.contents(4, box.slotCount() - 1);
        request.contents(4, box.slotCount());
        assertTrue(box.actions.isEmpty());
    }
}
