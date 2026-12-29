package com.mmm.hud;

import com.mmm.ui.MmmUi;
import net.minecraft.client.gui.screen.Screen;

public class SessionHistoryScreen extends HistoryReport {
    public SessionHistoryScreen(Screen parent) {
        super(parent);
    }

    @Override void addBack(int left, int y) {
        addDrawableChild(MmmUi.backButton(this, width - left));
    }

    @Override void header(int left) {
        MmmUi.backdrop(context, width, height);
        MmmUi.boardHeader(context, textRenderer, width, left, "Tools / History");
    }
}
