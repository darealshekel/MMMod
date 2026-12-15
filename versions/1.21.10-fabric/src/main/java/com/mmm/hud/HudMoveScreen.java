package com.mmm.hud;

import com.mmm.config.Configs;
import static com.mmm.hud.HudLayout.Editor.*;
import com.mmm.timer.TimerHudRenderer;
import com.mmm.ui.MmmUi;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public class HudMoveScreen extends com.mmm.ui.CompatScreen
{
    private final Screen parent;
    private final HudLayout.Editor editor = new HudLayout.Editor();

    public HudMoveScreen(Screen parent) {
        super(Text.literal("Move HUD"));
        this.parent = parent;
    }

    private void button(String text, int x, int y, int w, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(text), b -> action.run()).dimensions(x, y, w, 18).build());
    }

    @Override
    protected void init() {
        MmmUi.ensureCursorVisible();
        MinedBlockOverlayRenderer.preparePreview(MinecraftClient.getInstance());
        editor.init(client, width, height);
        int x = editor.x(), w = editor.panelWidth(), y = editor.footer();
        button(editor.collapsed ? "+" : "_", x + w - 25, 10, 19, () -> { editor.collapsed = !editor.collapsed; clearAndInit(); });
        if (editor.collapsed) return;
        button(editor.left ? ">" : "<", x + w - 48, 10, 19, () -> { editor.left = !editor.left; clearAndInit(); });
        addDrawableChild(ButtonWidget.builder(unearthedToggleLabel(), b -> {
            var setting = Configs.Generic.SHOW_UNEARTHED_BOSS_BAR;
            setting.setBooleanValue(!setting.getBooleanValue());
            b.setMessage(unearthedToggleLabel());
        }).dimensions(x + 6, y, w - 12, 18).build());
        button("-", x + 6, y + 23, 19, () -> editor.adjustScale(-0.05));
        button("+", x + 28, y + 23, 19, () -> editor.adjustScale(0.05));
        button("Reset", x + w - 112, y + 23, 51, editor::reset);
        button("Done", x + w - 57, y + 23, 51, this::close);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MmmUi.ensureCursorVisible();
        context.fill(0, 0, width, height, 0x33050505);
        MiningHudRenderer.render(context, client);
        for (var m : MODULES) {
            if (TimerHudRenderer.isVisible(m) || editor.module == m) {
                TimerHudRenderer.drawModule(context, client, m, true);
                border(context, TimerHudRenderer.getBounds(client, m), editor.module == m);
            }
        }
        for (var part : PARTS) {
            if (part != HudPart.MAIN && !part.free()) continue;
            int[] b = HudLayout.bounds(client, part);
            if (!HudLayout.populated(part, client)) {
                context.fill(b[0], b[1], b[2], b[3], MmmUi.INSET);
                MmmUi.drawTextWithin(context, textRenderer, part.label, b[0] + 2, b[1] + 2,
                        Math.max(0, b[2] - b[0] - 4), MmmUi.MUTED, false);
            }
            border(context, b, editor.module == null && editor.selected == part);
        }
        if (!editor.collapsed && !editor.dragging) drawPanel(context, mouseX, mouseY);
        if (!editor.dragging) super.render(context, mouseX, mouseY, delta);
    }

    private void border(DrawContext context, int[] b, boolean active) {
        MmmUi.drawBorder(context, b[0] - 1, b[1] - 1, b[2] - b[0] + 2, b[3] - b[1] + 2,
                active ? MmmUi.accent() : MmmUi.accentSoft());
    }

    private void drawPanel(DrawContext context, int mx, int my) {
        int x = editor.x(), w = editor.panelWidth();
        MmmUi.card(context, x, 6, w, editor.footer() + 40, MmmUi.PANEL, MmmUi.BORDER);
        MmmUi.drawSectionHeading(context, textRenderer, "MOVE HUD", x + 8, 15, w - 60);
        for (int r = 0; r < editor.capacity(); r++) {
            int i = editor.scroll + r, y = 33 + r * STEP;
            HudPart p = editor.partAt(i);
            HudModuleId m = editor.moduleAt(i);
            boolean active = m == editor.module && (m != null || p == editor.selected);
            boolean hover = mx >= x && mx < x + w && my >= y && my < y + STEP;
            context.fill(x + 5, y, x + w - 8, y + STEP - 1, active || hover ? MmmUi.accentSoft() : MmmUi.INSET);
            String label = m != null ? m.label() : p.label;
            MmmUi.drawTextWithin(context, textRenderer, label, x + 10, y + 5, w - 71, active || hover ? MmmUi.TEXT : MmmUi.MUTED, false);
            String action = m != null ? (TimerHudRenderer.isVisible(m) ? "On" : "Off")
                    : p == HudPart.MAIN ? "" : p.free() ? "Join" : "Split";
            MmmUi.drawTextWithin(context, textRenderer, action, x + w - 50, y + 5, 40,
                    hover && mx >= x + w - 56 ? MmmUi.accent() : MmmUi.TEXT, false);
        }
        int top = 33 + editor.scroll * editor.capacity() * STEP / editor.count();
        context.fill(x + w - 5, top, x + w - 3, top + editor.capacity() * editor.capacity() * STEP / editor.count(), MmmUi.accent());
        MmmUi.drawTextWithin(context, textRenderer, Math.round(editor.scale() * 100) + "%", x + 55, editor.footer() + 28, 53, MmmUi.TEXT, false);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return false;
        for (var child : children()) {
            if (child instanceof ButtonWidget widget && widget.visible && widget.isMouseOver(mx, my)) return false;
        }
        return editor.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double deltaX, double deltaY) {
        return editor.mouseDragged(mx, my, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0) {
            editor.dragging = false;
            editor.save();
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        return editor.mouseScrolled(mx, my, horizontal, vertical);
    }

    @Override public void close() { editor.save(); client.setScreen(parent); }
    @Override public boolean shouldPause() { return MmmUi.shouldPauseGame(); }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}

    private static Text unearthedToggleLabel()
    {
        return Text.literal("Unearthed Boss Bar: " + (Configs.Generic.SHOW_UNEARTHED_BOSS_BAR.getBooleanValue() ? "ON" : "OFF"));
    }

}
