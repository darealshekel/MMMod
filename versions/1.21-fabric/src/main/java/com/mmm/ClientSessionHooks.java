package com.mmm;

import com.mmm.advancement.AchievementCardRenderer;
import com.mmm.advancement.MmmAdvancementManager;
import com.mmm.config.Configs;
import com.mmm.event.UnearthedEvent;
import com.mmm.hud.MinedBlockOverlayRenderer;
import com.mmm.storage.AsyncPersistence;
import com.mmm.sync.SupporterRoles;
import com.mmm.sync.SyncQueueManager;
import com.mmm.tracker.MiningStats;
import com.mmm.tracker.PlaytimeTracker;
import java.time.Duration;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;

public final class ClientSessionHooks implements ClientModInitializer {
    @Override public void onInitializeClient() {
        MmmAdvancementManager.setNotificationRenderer(AchievementCardRenderer::show);
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player != null && Configs.Generic.SHOW_UNEARTHED_BOSS_BAR.getBooleanValue()) UnearthedEvent.refreshIfDue();
            if (client.player != null && (Configs.Generic.TIER_NAME_TAGS.getBooleanValue()
                    || Configs.Generic.SHOW_ACTIVE_DIGGERS.getBooleanValue())) SupporterRoles.refreshIfDue();
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
            AchievementCardRenderer.clear();
            MinedBlockOverlayRenderer.clear();
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            MiningStats.finaliseSession();
            Configs.saveToFile();
            PlaytimeTracker.save();
            SyncQueueManager.shutdown();
            AsyncPersistence.flush(Duration.ofSeconds(2));
        });
    }
}
