package com.mmm.hud;

import com.mmm.ui.MmmUi;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

/** Keeps the native render and scroll signatures out of the two shared reports. */
abstract class SessionScreen extends Screen {
    DrawContext context;

    static final int TOP = 46;

    final int addReportBack(int right) {
        addDrawableChild(SummaryScreen.button("Back", right - 46, 11, 46, 18, this::close));
        return right - 49;
    }

    final void reportHeader(int margin, int split, int room) {
        gradient(0, 0, split, height, 0xff0c0b11, 0xff1e1218);
        context.fill(split, 0, width, height, 0xff110f14);
        context.drawText(textRenderer, "MMM", margin, 11, 0xffff5048, false);
        int prefix = textRenderer.getWidth("MMM");
        String title = room >= textRenderer.getWidth("MMM / Session details") ? " / Session details" : " / Details";
        MmmUi.drawTextWithin(context, textRenderer, title, margin + prefix, 11, room - prefix, 0xfffaf7f4, false);
    }

    final void reportField(int x, int y, int w, boolean focused) {
        context.fill(x, y, x + w, y + 20, 0xff231e26);
        if (focused) context.fill(x, y + 19, x + w, y + 20, 0xffff5048);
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

    @Override public final void renderBackground(DrawContext context, int x, int y, float delta) {}

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double amount) {
        return scroll(x, y, amount) || super.mouseScrolled(x, y, horizontal, amount);
    }

    abstract boolean scroll(double x, double y, double amount);

    final void gradient(int x, int y, int right, int bottom, int topColor, int bottomColor) {
        context.fillGradient(x, y, right, bottom, topColor, bottomColor);
    }
}
