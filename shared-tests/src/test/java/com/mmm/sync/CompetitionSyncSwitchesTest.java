package com.mmm.sync;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class CompetitionSyncSwitchesTest
{
    @AfterEach
    void clearFlags()
    {
        System.clearProperty(CompetitionSyncSwitches.SESSION_ANTI_CHEAT);
        System.clearProperty(CompetitionSyncSwitches.WEEKLY_FASTEST_100K);
        System.clearProperty(CompetitionSyncSwitches.PUSH_TOKENS);
    }

    @Test
    void everythingIsOnByDefault()
    {
        assertTrue(CompetitionSyncSwitches.sessionAntiCheatEnabled());
        assertTrue(CompetitionSyncSwitches.weeklyFastest100kEnabled());
        assertTrue(CompetitionSyncSwitches.pushTokensEnabled());
    }

    @Test
    void eachFeatureTurnsOffIndependently()
    {
        System.setProperty(CompetitionSyncSwitches.PUSH_TOKENS, "false");
        assertFalse(CompetitionSyncSwitches.pushTokensEnabled());
        assertTrue(CompetitionSyncSwitches.sessionAntiCheatEnabled());
        System.setProperty(CompetitionSyncSwitches.SESSION_ANTI_CHEAT, " FALSE ");
        assertFalse(CompetitionSyncSwitches.sessionAntiCheatEnabled());
        assertTrue(CompetitionSyncSwitches.weeklyFastest100kEnabled());
    }
}
