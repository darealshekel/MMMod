package com.mmm.hud;

import com.mmm.ui.BoardChrome;
import com.mmm.ui.MmmUi;
import com.mmm.compat.DrawContext;
import com.mmm.compat.MmmScreen;
import net.minecraft.text.Text;

/** Keeps the native render and scroll signatures out of the two shared reports. */
abstract class SessionScreen extends MmmScreen {
    DrawContext context;

    static final int TOP = MmmUi.TOP_BAR_HEIGHT + 39;

    final int addReportBack(int right) {
        addDrawableChild(BoardChrome.back(width, this::close));
        return right;
    }

    final void reportHeader(int margin, int split, int room) {
        MmmUi.editorFrame(context, width, height, "Session details");
    }

    final void reportField(int x, int y, int w, boolean focused) {
        MmmUi.editorField(context, x, y, w, 20, focused);
    }

    SessionScreen(Text title) {
        super(title);
    }

    @Override public final void render(DrawContext context, int x, int y, float delta) {
        this.context = context;
        try {
            renderReport(x, y, delta);
        } finally {
            this.context = null;
        }
    }

    abstract void renderReport(int x, int y, float delta);

    final void widgets(int x, int y, float delta) {
        super.render(context, x, y, delta);
    }

    @Override public final void renderBackground(DrawContext context) {}

    @Override public boolean mouseScrolled(double x, double y, double amount) {
        return scroll(x, y, amount) || super.mouseScrolled(x, y, amount);
    }

    abstract boolean scroll(double x, double y, double amount);

    private abstract static class Gradient extends net.minecraft.client.gui.DrawableHelper {
        static void draw(DrawContext c, int x, int y, int right, int bottom, int topColor, int bottomColor) {
            fillGradient(c.getMatrices(), x, y, right, bottom, topColor, bottomColor, 0);
        }
    }

    final void gradient(int x, int y, int right, int bottom, int topColor, int bottomColor) {
        Gradient.draw(context, x, y, right, bottom, topColor, bottomColor);
    }
}
