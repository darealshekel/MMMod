package com.mmm.sync;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class SupporterPaletteTest {
    @Test void cyanMovesAlongTheNameAndLoopsWithoutChangingPalette() {
        var cyan = SupporterRoles.Style.CYAN;
        assertEquals(0x22d3ee, cyan.animatedRgb(0, 0));
        assertNotEquals(cyan.animatedRgb(0, 0), cyan.animatedRgb(1, 0));
        assertNotEquals(cyan.animatedRgb(.5, 0), cyan.animatedRgb(.5, 1200));
        assertEquals(cyan.animatedRgb(.5, 1234), cyan.animatedRgb(.5, 5234));
    }

    @Test void goldShimmerReversesAndUncoloredNamesStayStatic() {
        var gold = SupporterRoles.Style.GOLD;
        assertNotEquals(gold.animatedRgb(.25, 0), gold.animatedRgb(.25, 3200));
        assertEquals(gold.animatedRgb(.25, 1), gold.animatedRgb(.25, 6401));
        assertEquals(0xffffff, SupporterRoles.Style.NONE.animatedRgb(.25, 2100));
    }
}
