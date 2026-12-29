package com.mmm.hud;

import com.mmm.ui.BoardChrome;
import com.mmm.ui.MmmUi;
import net.minecraft.client.gui.screen.Screen;

public class SessionHistoryScreen extends HistoryReport implements BoardChrome.Page {
    public SessionHistoryScreen(Screen parent) {
        super(parent);
    }

    @Override void addBack(int left, int y) {
        addDrawableChild(BoardChrome.back(width, this::close));
    }

    @Override void header(int left) {
        MmmUi.editorFrame(context, width, height, "History");
    }
}
