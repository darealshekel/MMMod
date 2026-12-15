package com.mmm.advancement;

import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.toast.SystemToast;
import net.minecraft.text.LiteralText;

final class AchievementPlatform {
    private AchievementPlatform() {}
    static UUID player() {
        var player = MinecraftClient.getInstance().player;
        return player == null ? null : player.getUuid();
    }
    static void toast(MmmAdvancementDefinition award) {
        SystemToast.add(MinecraftClient.getInstance().getToastManager(), SystemToast.Type.TUTORIAL_HINT,
                new LiteralText(award.title()), new LiteralText(award.description()));
    }
}
