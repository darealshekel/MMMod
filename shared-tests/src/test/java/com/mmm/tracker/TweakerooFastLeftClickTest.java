package com.mmm.tracker;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TweakerooFastLeftClickTest
{
    @AfterEach void resetProbe()
    {
        TweakerooFastLeftClick.resetForTests();
        Settings.TWEAK_FAST_LEFT_CLICK.value = false;
        Settings.FAST_LEFT_CLICK_ALLOW_TOOLS.value = false;
        Settings.TWEAK_AREA_SELECTOR.value = false;
    }

    @Test void isFalseWhenTweakerooIsNotInstalled()
    {
        assertFalse(TweakerooFastLeftClick.isActive());
        assertFalse(TweakerooFastLeftClick.isAvailable());
    }

    @Test void reportsTheToggleWhenAvailable()
    {
        TweakerooFastLeftClick.setOverrideForTests(() -> true);
        assertTrue(TweakerooFastLeftClick.isActive());
        assertTrue(TweakerooFastLeftClick.isAvailable());
    }

    public static class Bool {
        boolean value;
        public boolean getBooleanValue() { return value; }
    }
    public static class Settings {
        public static final Bool TWEAK_FAST_LEFT_CLICK = new Bool();
        public static final Bool FAST_LEFT_CLICK_ALLOW_TOOLS = new Bool();
        public static final Bool TWEAK_AREA_SELECTOR = new Bool();
    }
    @Test void readsLiveValuesRatherThanCachingSettingsAtJoin() throws Exception {
        TweakerooFastLeftClick.Probe probe = TweakerooFastLeftClick.bind(Settings.class, Settings.class);
        for (boolean value : new boolean[]{false, true, false}) {
            Settings.TWEAK_FAST_LEFT_CLICK.value = value;
            Settings.FAST_LEFT_CLICK_ALLOW_TOOLS.value = !value;
            assertEquals(value, probe.enabled.getAsBoolean());
            assertEquals(!value, probe.allowTools.getAsBoolean());
        }
    }

    @Test void missingToolOptionUsesOnlyTheLiveToggleForEveryBreak() throws Exception {
        Settings.TWEAK_AREA_SELECTOR.value = true;
        for (Class<?> generic : new Class<?>[]{Object.class, null}) {
            TweakerooFastLeftClick.Probe probe = TweakerooFastLeftClick.bind(Settings.class, generic);
            for (boolean enabled : new boolean[]{false, true, false}) {
                Settings.TWEAK_FAST_LEFT_CLICK.value = enabled;
                assertEquals(enabled, FastLeftClickGuard.blocksMining(probe, false, false, true, true));
                assertEquals(enabled, FastLeftClickGuard.blocksMining(probe, true, false, true, false));
                assertEquals(enabled, FastLeftClickGuard.blocksMining(probe, true, false, false, false));
            }
        }
        assertThrows(NoSuchFieldException.class, () -> TweakerooFastLeftClick.bind(Object.class, null));
    }

    @Test void supportedOptionStillRequiresEligibleInputAndRespectsToolChanges() throws Exception {
        TweakerooFastLeftClick.Probe probe = TweakerooFastLeftClick.bind(Settings.class, Settings.class);
        Settings.TWEAK_FAST_LEFT_CLICK.value = true;
        assertFalse(FastLeftClickGuard.blocksMining(probe, true, false, true, true));
        assertTrue(FastLeftClickGuard.blocksMining(probe, true, false, false, false));
        Settings.FAST_LEFT_CLICK_ALLOW_TOOLS.value = true;
        assertTrue(FastLeftClickGuard.blocksMining(probe, true, false, true, true));
        assertFalse(FastLeftClickGuard.blocksMining(probe, false, false, true, true));
        Settings.TWEAK_AREA_SELECTOR.value = true;
        assertFalse(FastLeftClickGuard.blocksMining(probe, true, false, true, true));
    }

    @Test void areaSelectionSuspendsRepeatedClicks() throws Exception {
        TweakerooFastLeftClick.Probe probe = TweakerooFastLeftClick.bind(Settings.class, Settings.class);
        Settings.TWEAK_FAST_LEFT_CLICK.value = true;
        Settings.TWEAK_AREA_SELECTOR.value = true;
        try { assertFalse(probe.enabled.getAsBoolean()); }
        finally { Settings.TWEAK_AREA_SELECTOR.value = false; }
        assertTrue(probe.enabled.getAsBoolean());
    }
}
