package com.mmm.hud;

import com.mmm.config.Configs;
import com.mmm.config.Configs.HudAlignment;
import com.mmm.timer.MmmTimerState;
import com.mmm.timer.TimerHudRenderer;
import com.mmm.ui.MmmUi;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;

public class HudMoveScreen extends com.mmm.ui.CompatScreen
{
    private static final HudModuleId[] MODULES = {HudModuleId.TIMER, HudModuleId.BLOCK_STATS, HudModuleId.ACTIVE_DIGGERS, HudModuleId.MINED_BLOCKS};
    private static final HudPart[] PARTS = HudPart.values();
    private static final int STEP = 19;
    private final Screen parent;
    private HudPart selected = HudPart.MAIN;
    private HudModuleId module;
    private int scroll, dx, dy;
    private boolean dragging, left, collapsed;

    public HudMoveScreen(Screen parent) {
        super(Text.literal("Move HUD"));
        this.parent = parent;
    }

    private int panelWidth() { return Math.min(230, width - 12); }
    private int x() { return left ? 6 : width - panelWidth() - 6; }
    private int capacity() { return Math.max(1, Math.min(12, (height - 100) / STEP)); }
    private int footer() { return 37 + capacity() * STEP; }
    private int count() { return PARTS.length + MODULES.length; }

    private void button(String text, int x, int y, int w, Runnable action) {
        addDrawableChild(ButtonWidget.builder(Text.literal(text), b -> action.run()).dimensions(x, y, w, 18).build());
    }

    @Override
    protected void init() {
        MmmUi.ensureCursorVisible();
        MinedBlockOverlayRenderer.preparePreview(MinecraftClient.getInstance());
        scroll = Math.min(scroll, count() - capacity());
        int x = x(), w = panelWidth(), y = footer();
        button(collapsed ? "+" : "_", x + w - 25, 10, 19, () -> { collapsed = !collapsed; clearAndInit(); });
        if (collapsed) return;
        button(left ? ">" : "<", x + w - 48, 10, 19, () -> { left = !left; clearAndInit(); });
        addDrawableChild(ButtonWidget.builder(unearthedToggleLabel(), b -> {
            var setting = Configs.Generic.SHOW_UNEARTHED_BOSS_BAR;
            setting.setBooleanValue(!setting.getBooleanValue());
            b.setMessage(unearthedToggleLabel());
        }).dimensions(x + 6, y, w - 12, 18).build());
        button("-", x + 6, y + 23, 19, () -> adjustScale(-0.05));
        button("+", x + 28, y + 23, 19, () -> adjustScale(0.05));
        button("Reset", x + w - 112, y + 23, 51, () -> {
            TimerHudRenderer.resetLayout();
            Configs.Generic.HUD_X.resetToDefault();
            Configs.Generic.HUD_Y.resetToDefault();
            Configs.Generic.HUD_SCALE.resetToDefault();
            HudPart.reset();
            selected = HudPart.MAIN;
            module = null;
            MiningHudRenderer.invalidate();
            HudPart.save();
        });
        button("Done", x + w - 57, y + 23, 51, this::close);
    }

    private boolean panel(double mx, double my) {
        return !collapsed && mx >= x() && mx < x() + panelWidth() && my >= 6 && my < footer() + 46;
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        MmmUi.ensureCursorVisible();
        context.fill(0, 0, width, height, 0x33050505);
        MiningHudRenderer.render(context, client);
        for (var m : MODULES) {
            if (TimerHudRenderer.isVisible(m) || module == m) {
                TimerHudRenderer.drawModule(context, client, m, true);
                border(context, TimerHudRenderer.getBounds(client, m), module == m);
            }
        }
        for (var part : PARTS) {
            if (part != HudPart.MAIN && !part.free()) continue;
            int[] b = MiningHudRenderer.bounds(client, part);
            if (!MiningHudRenderer.populated(part, client)) {
                context.fill(b[0], b[1], b[2], b[3], MmmUi.INSET);
                MmmUi.drawTextWithin(context, textRenderer, part.label, b[0] + 2, b[1] + 2,
                        Math.max(0, b[2] - b[0] - 4), MmmUi.MUTED, false);
            }
            border(context, b, module == null && selected == part);
        }
        if (!collapsed && !dragging) drawPanel(context, mouseX, mouseY);
        if (!dragging) super.render(context, mouseX, mouseY, delta);
    }

    private void border(DrawContext context, int[] b, boolean active) {
        MmmUi.drawBorder(context, b[0] - 1, b[1] - 1, b[2] - b[0] + 2, b[3] - b[1] + 2,
                active ? MmmUi.accent() : MmmUi.accentSoft());
    }

    private void drawPanel(DrawContext context, int mx, int my) {
        int x = x(), w = panelWidth();
        MmmUi.card(context, x, 6, w, footer() + 40, MmmUi.PANEL, MmmUi.BORDER);
        MmmUi.drawSectionHeading(context, textRenderer, "MOVE HUD", x + 8, 15, w - 60);
        for (int r = 0; r < capacity(); r++) {
            int i = scroll + r, y = 33 + r * STEP;
            HudPart p = partAt(i);
            HudModuleId m = moduleAt(i);
            boolean active = m == module && (m != null || p == selected);
            boolean hover = mx >= x && mx < x + w && my >= y && my < y + STEP;
            context.fill(x + 5, y, x + w - 8, y + STEP - 1, active || hover ? MmmUi.accentSoft() : MmmUi.INSET);
            String label = m != null ? m.label() : p.label;
            MmmUi.drawTextWithin(context, textRenderer, label, x + 10, y + 5, w - 71, active || hover ? MmmUi.TEXT : MmmUi.MUTED, false);
            String action = m != null ? (TimerHudRenderer.isVisible(m) ? "On" : "Off")
                    : p == HudPart.MAIN ? "" : p.free() ? "Join" : "Split";
            MmmUi.drawTextWithin(context, textRenderer, action, x + w - 50, y + 5, 40,
                    hover && mx >= x + w - 56 ? MmmUi.accent() : MmmUi.TEXT, false);
        }
        int top = 33 + scroll * capacity() * STEP / count();
        context.fill(x + w - 5, top, x + w - 3, top + capacity() * capacity() * STEP / count(), MmmUi.accent());
        MmmUi.drawTextWithin(context, textRenderer, Math.round(scale() * 100) + "%", x + 55, footer() + 28, 53, MmmUi.TEXT, false);
    }

    private HudPart partAt(int i) { return i < 2 ? PARTS[i] : i < 2 + MODULES.length ? null : PARTS[i - MODULES.length]; }
    private HudModuleId moduleAt(int i) { return i >= 2 && i < 2 + MODULES.length ? MODULES[i - 2] : null; }

    private void split(HudPart p) {
        p.toggle();
        int[] b = MiningHudRenderer.bounds(client, p);
        int px = left ? x() + panelWidth() + 10 : Math.max(2, x() - 12 - (b[2] - b[0]));
        int w = b[2] - b[0], h = b[3] - b[1];
        int py = Math.max(5, (height - h) / 2);
        for (int i = 0; i < height; i += 10) {
            int candidate = (py + i) % height;
            if (candidate + h > height) continue;
            boolean clear = true;
            for (HudPart other : PARTS) {
                if (other == p || other != HudPart.MAIN && !other.free()) continue;
                int[] box = MiningHudRenderer.bounds(client, other);
                if (px < box[2] + 4 && px + w + 4 > box[0] && candidate < box[3] + 4 && candidate + h + 4 > box[1]) {
                    clear = false;
                    break;
                }
            }
            if (clear) { py = candidate; break; }
        }
        p.move(client, px, py, b);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return false;
        for (var child : children()) {
            if (child instanceof ButtonWidget widget && widget.visible && widget.isMouseOver(mx, my)) return false;
        }
        if (panel(mx, my)) {
            if (my < 33 || my >= 33 + STEP * capacity()) return true;
            int i = scroll + (int)(my - 33) / STEP;
            HudPart p = partAt(i);
            module = moduleAt(i);
            if (module != null) {
                if (mx >= x() + panelWidth() - 56) TimerHudRenderer.toggleVisible(module);
            } else {
                if (p != HudPart.MAIN && !p.free()) split(p);
                else if (p.free() && mx >= x() + panelWidth() - 56) p.toggle();
                selected = p.group();
            }
            return true;
        }
        if (begin(mx, my, selected, module)) return true;
        for (var m : MODULES)
            if (TimerHudRenderer.isVisible(m) && begin(mx, my, null, m)) return true;
        for (var p : PARTS)
            if (p.free() && begin(mx, my, p, null)) return true;
        return begin(mx, my, HudPart.MAIN, null);
    }

    private boolean begin(double mx, double my, HudPart part, HudModuleId m) {
        int[] b = m == null ? MiningHudRenderer.bounds(client, part) : TimerHudRenderer.getBounds(client, m);
        if (mx < b[0] || mx >= b[2] || my < b[1] || my >= b[3]) return false;
        dragging = true;
        selected = part;
        module = m;
        dx = (int)mx - b[0];
        dy = (int)my - b[1];
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double deltaX, double deltaY) {
        if (!dragging || button != 0) return false;
        int x = (int)mx - dx, y = (int)my - dy;
        if (module != null) TimerHudRenderer.setModulePosition(client, module, x, y);
        else if (selected == HudPart.MAIN) setMainHudPosition(client, x, y);
        else selected.move(client, x, y, MiningHudRenderer.bounds(client, selected));
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (button == 0) {
            dragging = false;
            save();
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double horizontal, double vertical) {
        if (panel(mx, my)) scroll = Math.clamp(scroll - (int)Math.signum(vertical), 0, count() - capacity());
        else adjustScale(Math.signum(vertical) * 0.05);
        return true;
    }

    private void adjustScale(double delta) {
        if (module != null) TimerHudRenderer.adjustScale(module, delta);
        else if (selected == HudPart.MAIN) Configs.Generic.HUD_SCALE.setDoubleValue(Math.clamp(scale() + delta, 0.25, 1.75));
        else selected.resize(delta);
    }

    private double scale() {
        if (module == null) return selected == HudPart.MAIN ? Configs.Generic.HUD_SCALE.getDoubleValue() : selected.scale();
        return switch (module) {
            case BLOCK_STATS -> Configs.Generic.BLOCK_STATS_SCALE.getDoubleValue();
            case TIMER -> Configs.Generic.TIMER_HUD_SCALE.getDoubleValue();
            case ACTIVE_DIGGERS -> Configs.Generic.ACTIVE_DIGGERS_SCALE.getDoubleValue();
            case MINED_BLOCKS -> Configs.Generic.MINED_BLOCK_OVERLAY_SCALE.getDoubleValue();
            default -> 1;
        };
    }

    private void save() {
        Configs.saveToFile();
        MmmTimerState.save();
        HudPart.save();
    }

    @Override public void close() { save(); client.setScreen(parent); }
    @Override public boolean shouldPause() { return MmmUi.shouldPauseGame(); }
    @Override public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {}

    private void setMainHudPosition(MinecraftClient client, int actualX, int actualY)
    {
        int[] bounds = MiningHudRenderer.getBounds(client);
        int width = bounds[2] - bounds[0];
        int height = bounds[3] - bounds[1];
        int maxX = Math.max(1, client.getWindow().getScaledWidth() - width);
        int maxY = Math.max(1, client.getWindow().getScaledHeight() - height);
        int clampedX = Math.max(0, Math.min(maxX, actualX));
        int clampedY = Math.max(0, Math.min(maxY, actualY));
        HudAlignment alignment = (HudAlignment) Configs.Generic.HUD_ALIGNMENT.getOptionListValue();

        int storedX = switch (alignment)
        {
            case TOP_RIGHT, BOTTOM_RIGHT -> (int) Math.round((1.0D - (clampedX / (double) maxX)) * 820.0D);
            default -> (int) Math.round((clampedX / (double) maxX) * 820.0D);
        };
        int storedY = switch (alignment)
        {
            case BOTTOM_LEFT, BOTTOM_RIGHT -> (int) Math.round((1.0D - (clampedY / (double) maxY)) * 460.0D);
            default -> (int) Math.round((clampedY / (double) maxY) * 460.0D);
        };
        Configs.Generic.HUD_X.setIntegerValue(Math.max(0, Math.min(820, storedX)));
        Configs.Generic.HUD_Y.setIntegerValue(Math.max(0, Math.min(460, storedY)));
    }

    private static Text unearthedToggleLabel()
    {
        return Text.literal("Unearthed Boss Bar: " + (Configs.Generic.SHOW_UNEARTHED_BOSS_BAR.getBooleanValue() ? "ON" : "OFF"));
    }

}
