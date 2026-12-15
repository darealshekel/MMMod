package com.mmm.advancement;

import com.mmm.storage.SessionData;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OwnedAchievementProgressTest {
    @Test void finalizesOnlyOnceAndOnlyForTheOriginalWorldAndSession() {
        var progress = new OwnedAchievementProgress();
        var session = new SessionData(1000L);
        session.endTimeMs = 2000L;
        progress.begin("world-a", session);
        assertFalse(progress.finish("world-b", session));
        assertFalse(progress.finish("world-a", new SessionData(1100L)));
        assertTrue(progress.finish("world-a", session));
        assertFalse(progress.finish("world-a", session));
    }

    @Test void aPreviouslyUnlockedMilestoneIsNotAnnouncedAgain() {
        var progress = new OwnedAchievementProgress();
        var snapshot = new MmmAdvancementSnapshot(0L, 0, 0, 0L);
        assertTrue(progress.reconcile(snapshot).contains(MmmAdvancementDefinition.FIRST_TIME));
        assertTrue(progress.reconcile(snapshot).isEmpty());
    }
}
