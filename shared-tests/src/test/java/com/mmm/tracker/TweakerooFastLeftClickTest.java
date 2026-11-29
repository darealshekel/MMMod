package com.mmm.tracker;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TweakerooFastLeftClickTest
{
    @AfterEach void resetProbe()
    {
        TweakerooFastLeftClick.resetForTests();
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
}
