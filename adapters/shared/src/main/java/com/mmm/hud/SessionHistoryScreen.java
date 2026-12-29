package com.mmm.hud;

import com.mmm.ui.MmmUi;
import net.minecraft.client.gui.screen.Screen;

public class SessionHistoryScreen extends HistoryReport {
    public SessionHistoryScreen(Screen parent) {
        super(parent);
    }

    @Override void addBack(int left, int y) {
        addDrawableChild(MmmUi.backButton(this, left));
    }

    @Override void header(int left) {
        MmmUi.toolBoard(context, textRenderer, width, height, left, "Tools / History");
    }
}
