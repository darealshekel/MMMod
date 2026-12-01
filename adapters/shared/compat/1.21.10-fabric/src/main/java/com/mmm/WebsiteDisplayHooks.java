package com.mmm;

import com.mmm.config.Configs;
import com.mmm.event.UnearthedEvent;
import com.mmm.sync.SupporterRoles;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public final class WebsiteDisplayHooks implements ClientModInitializer {
    @Override public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null) return;
            if (Configs.Generic.SHOW_UNEARTHED_BOSS_BAR.getBooleanValue()) UnearthedEvent.refreshIfDue();
            if (Configs.Generic.TIER_NAME_TAGS.getBooleanValue() || Configs.Generic.SHOW_ACTIVE_DIGGERS.getBooleanValue())
                SupporterRoles.refreshIfDue();
        });
    }
}
