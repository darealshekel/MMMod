package com.mmm.event;

import com.mmm.advancement.MmmAdvancementManager;
import com.mmm.sync.WebsiteProfileTotals;

import com.mmm.hud.SummaryScreen;
import com.mmm.social.PublicChatClient;
import com.mmm.storage.SessionData;
import com.mmm.tags.TierTagManager;
import com.mmm.timer.MmmBlockBreakDetector;
import com.mmm.timer.MmmTimerState;
import com.mmm.timer.TimerCreditsScreen;

import com.mmm.hotkey.MmmHotkeyManager;
import net.minecraft.client.MinecraftClient;

public class ClientTickHandler
{
    public void onClientTick(MinecraftClient mc)
    {
        if (mc == null)
        {
            return;
        }

        com.mmm.tracker.NativeWorldPlaytime.tick(mc.getNetworkHandler(),
                mc.world != null && mc.player != null && !mc.isPaused(), System.nanoTime());
        MmmHotkeyManager.tick(mc);
        com.mmm.leaderboard.LeaderboardSidebar.tick(mc);
        com.mmm.tracker.MiningStats.onClientTick();
        com.mmm.tracker.LiveCollections.tick(mc);
        com.mmm.tracker.EfficiencyTracker.tick(mc);
        com.mmm.tracker.PinnedCollection.tick(mc);
        MmmAdvancementManager.onClientTick(mc);
        WebsiteProfileTotals.refresh(false);
        com.mmm.sync.RankOvertakeClient.onClientTick(mc);
        MmmBlockBreakDetector.onClientTick(mc);
        MmmTimerState.onClientTick(mc);
        if (com.mmm.config.FeatureToggle.MMM_HUD_SPEED_GRAPH.getBooleanValue()) com.mmm.tracker.MiningSpeedTracker.tick(mc);
        else com.mmm.tracker.MiningSpeedTracker.resetSession();
        PublicChatClient.onClientTick(mc);
        TierTagManager.onClientTick(mc);

        if (MmmTimerState.consumeCreditsPending() && mc.currentScreen == null)
        {
            mc.setScreen(new TimerCreditsScreen(null));
            return;
        }

        SessionData pending = WorldLoadListener.consumePendingSummary();
        if (pending != null && mc.player == null && mc.world == null)
        {
            String worldName = WorldLoadListener.consumePendingSummaryName();
            mc.setScreen(SummaryScreen.worldExit(pending, mc.currentScreen, worldName));
            return;
        }
    }
}
