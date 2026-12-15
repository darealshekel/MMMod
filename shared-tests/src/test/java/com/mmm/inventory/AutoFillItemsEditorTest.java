package com.mmm.inventory;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class AutoFillItemsEditorTest implements AutoFillItemsEditor.Widgets {
    @TempDir Path dir;
    private final AutoFillItemsEditor editor = new AutoFillItemsEditor();
    private final Map<String, Runnable> actions = new HashMap<>();
    private String text, held;
    private boolean closed;

    @BeforeEach void init() {
        AutoFillItems.configure(dir.resolve("controls.properties").toFile());
        refresh();
    }

    @Override public Supplier<String> input(int x, int y, int width, String draft) {
        text = draft;
        return () -> text;
    }
    @Override public String heldItemId() { return held; }
    @Override public void button(int x, int y, int width, String label, boolean active, Runnable click) {
        if (active) actions.put(label, click);
    }
    @Override public void refresh() {
        actions.clear();
        editor.build(this, 320, 152); // One visible item forces paging.
    }
    @Override public void done() { closed = true; }

    @Test void skipsLightBlueOnSmallScreensWithoutDiscardingDraft() {
        text = "stone";
        actions.get("Skip colors (0)").run();
        actions.get("Light blue: Fill").run();
        assertTrue(actions.containsKey("Light blue: Skip"));
        actions.get("Next").run();
        assertTrue(actions.containsKey("Yellow: Fill"));
        actions.get("Previous").run();
        actions.get("Back to items").run();
        assertEquals("stone", text);
        actions.get("Skip colors (1)").run();
        actions.get("Light blue: Skip").run();
        assertTrue(AutoFillItems.skippedColors().isEmpty());
    }

    @Test void editsFromEmptyAndRestoresPersistedState() {
        assertFalse(actions.containsKey("Add held item"));
        actions.get("Auto Fill Items: OFF (0 listed)").run();
        text = "stone";
        actions.get("Add ID").run();
        assertEquals("", text);
        assertEquals(List.of("minecraft:stone"), AutoFillItems.items());

        text = "unfinished";
        held = "mod:tool";
        refresh();
        actions.get("Add held item").run();
        assertEquals("unfinished", text);
        assertTrue(actions.containsKey("Remove: mod:tool"));
        actions.get("Previous").run();
        assertTrue(actions.containsKey("Remove: minecraft:stone"));
        actions.get("Next").run();
        actions.get("Remove: mod:tool").run();
        assertTrue(actions.containsKey("Remove: minecraft:stone"));
        assertFalse(actions.containsKey("Previous"));
        assertFalse(actions.containsKey("Next"));
        actions.get("Done").run();
        assertTrue(closed);

        AutoFillItems.configure(dir.resolve("other.properties").toFile());
        AutoFillItems.configure(dir.resolve("controls.properties").toFile());
        assertTrue(AutoFillItems.enabled());
        assertEquals(List.of("minecraft:stone"), AutoFillItems.items());
    }

    @Test void rejectedAddsKeepTheDraftAndAllowRemovingTheLastId() {
        text = "bad id";
        actions.get("Add ID").run();
        assertTrue(AutoFillItems.items().isEmpty());
        assertEquals("bad id", text);
        text = "stone";
        actions.get("Add ID").run();
        text = "minecraft:stone";
        actions.get("Add ID").run();
        assertEquals(List.of(text), AutoFillItems.items());
        assertEquals("minecraft:stone", text);
        actions.get("Remove: minecraft:stone").run();
        assertEquals(List.of(), AutoFillItems.items());
        assertTrue(actions.containsKey("Auto Fill Items: OFF (0 listed)"));
    }
}
