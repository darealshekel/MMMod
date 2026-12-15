package com.mmm.hud;

import com.google.gson.JsonObject;
import com.mmm.config.Configs.Generic;
import com.mmm.config.MmmConfigIO;
import com.mmm.timer.TimerHudRenderer;
import com.mmm.tracker.CollectionRankClient;
import java.util.Map;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CollectionOverlayDisplayTest {
    @Test void actualHudUsesRoundTrippedVisibilityPositionAndScale() {
        var original = new JsonObject();
        MmmConfigIO.writeConfigBase(original, "Generic", Generic.PERSISTED_OPTIONS);
        try {
            Generic.MINED_BLOCK_OVERLAY.setBooleanValue(false);
            Generic.MINED_BLOCK_OVERLAY_X.setIntegerValue(413);
            Generic.MINED_BLOCK_OVERLAY_Y.setIntegerValue(167);
            Generic.MINED_BLOCK_OVERLAY_SCALE.setDoubleValue(1.75);
            var saved = new JsonObject();
            MmmConfigIO.writeConfigBase(saved, "Generic", Generic.PERSISTED_OPTIONS);
            Generic.MINED_BLOCK_OVERLAY.setBooleanValue(true);
            Generic.MINED_BLOCK_OVERLAY_X.resetToDefault();
            Generic.MINED_BLOCK_OVERLAY_Y.resetToDefault();
            Generic.MINED_BLOCK_OVERLAY_SCALE.resetToDefault();
            assertTrue(TimerHudRenderer.isVisible(HudModuleId.MINED_BLOCKS));
            MmmConfigIO.readConfigBase(saved, "Generic", Generic.PERSISTED_OPTIONS);
            assertFalse(TimerHudRenderer.isVisible(HudModuleId.MINED_BLOCKS));
            assertEquals(413, Generic.MINED_BLOCK_OVERLAY_X.getIntegerValue());
            assertEquals(167, Generic.MINED_BLOCK_OVERLAY_Y.getIntegerValue());
            assertEquals(1.75, Generic.MINED_BLOCK_OVERLAY_SCALE.getDoubleValue());
        } finally {
            MmmConfigIO.readConfigBase(original, "Generic", Generic.PERSISTED_OPTIONS);
        }
    }

    @Test void acceptedBreakSamplesGroupedProgressAndRankAndExpiresAcrossWorlds() {
        var display = new MinedBlockOverlayState.Display();
        Object world = new Object();
        display.mined(world, "minecraft:red_terracotta", 0);
        var counts = Map.of("minecraft:terracotta", 12_345L);
        display.sample(0, () -> counts, id -> fail("early rank request"));
        var first = display.frame(id -> fail("group has a custom name"), String::length, 320, 180, 1, -1, -1);
        assertEquals("minecraft:red_terracotta", first.lines().icon());
        assertTrue(first.heading().startsWith("Combined Terracotta Collection"));
        assertTrue(first.lines().target().startsWith("12,345 / "));
        display.sample(50_000_000L, () -> fail("unthrottled sample"), id -> fail());
        display.mined(world, "minecraft:red_terracotta", 700_000_000L);
        display.sample(800_000_000L, () -> counts, id -> {
            assertEquals("minecraft:terracotta", id);
            return new CollectionRankClient.Rank(CollectionRankClient.Status.RANKED, 28, 1000);
        });
        var moved = display.frame(id -> fail(), String::length, 320, 180, 2, 820, 460);
        assertTrue(moved.heading().endsWith(" #28"));
        assertArrayEquals(new int[]{320 - Math.round(moved.width() * moved.layout().scale()),
                180 - Math.round(36 * moved.layout().scale()), 320, 180}, moved.bounds());
        assertTrue(display.opacity(world, 11_000_000_000L) > 0);
        assertEquals(0F, display.opacity(world, 12_000_000_000L));
        display.mined(world, "minecraft:diamond_ore", 13_000_000_000L);
        display.sample(13_000_000_000L, () -> Map.of("minecraft:diamond_ore", 1001L), id -> fail());
        assertEquals("1,001 | Complete (100%)", display.lines().target());
        assertEquals(0F, display.opacity(new Object(), 13_000_000_000L));
        display.session(null);
        assertEquals("minecraft:stone", display.lines().icon());
        assertEquals(0F, display.opacity(world, 13_000_000_000L));
    }
}
