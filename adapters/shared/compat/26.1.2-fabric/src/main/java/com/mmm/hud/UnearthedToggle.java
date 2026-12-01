package com.mmm.hud;

import com.mmm.config.Configs;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

final class UnearthedToggle {
    private UnearthedToggle() {}

    static Button button(int x, int y, int width) {
        return Button.builder(label(), button -> {
            var setting = Configs.Generic.SHOW_UNEARTHED_BOSS_BAR;
            setting.setBooleanValue(!setting.getBooleanValue());
            button.setMessage(label());
            Configs.saveToFile();
        }).bounds(x, y, width, 20).build();
    }

    private static Component label() {
        return Component.literal("Unearthed Boss Bar: " + (Configs.Generic.SHOW_UNEARTHED_BOSS_BAR.getBooleanValue() ? "ON" : "OFF"));
    }
}
