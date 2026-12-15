package com.mmm.advancement;

import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

final class AchievementPlatform {
    private AchievementPlatform() {}
    static UUID player() {
        var player = Minecraft.getInstance().player;
        return player == null ? null : player.getUUID();
    }
    static void toast(MmmAdvancementDefinition award) {
        SystemToast.add(Minecraft.getInstance().getToastManager(), SystemToast.SystemToastId.PERIODIC_NOTIFICATION,
                Component.literal(award.title()), Component.literal(award.description()));
    }
}
