package com.mmm.hud;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

public class HudMoveScreen extends HudLayout.Editor {
    public HudMoveScreen(Screen parent) { super(parent); }

    @Override
    void returnToParent() {
        Minecraft.getInstance().gui.setScreen(parent);
    }
}
