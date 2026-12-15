package com.mmm.legacy.settings;

import com.mmm.inventory.AutoFillItemsEditor;
import com.mmm.legacy.LegacyScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.lwjgl.input.Keyboard;

public final class AutoFillItemsScreen extends LegacyScreen implements AutoFillItemsEditor.Widgets {
    private final AutoFillItemsEditor editor = new AutoFillItemsEditor();
    private final List<Runnable> actions = new ArrayList<>();
    private BoardField input;

    public AutoFillItemsScreen(Screen parent) { super(parent, "Auto Fill Items"); }

    @Override public void init() {
        super.init();
        buttons.clear();
        actions.clear();
        input = null;
        editor.build(this, width, height);
    }

    @Override public Supplier<String> input(int x, int y, int width, String draft) {
        input = new BoardField(0, textRenderer, x, y, width, 20);
        input.setMaxLength(256);
        input.setText(draft);
        return input::getText;
    }

    @Override public String heldItemId() {
        var player = minecraft.player;
        if (player == null) return null;
        var stack = player.getItemInMainHand();
        return stack.isEmpty() ? null : net.minecraft.item.Item.REGISTRY.getKey(stack.getItem()).toString();
    }

    @Override public void button(int x, int y, int width, String label, boolean active, Runnable click) {
        button(actions.size(), x, y, width, label).active = active;
        actions.add(click);
    }

    @Override protected void buttonClicked(ButtonWidget button) {
        if (button.active && button.id >= 0 && button.id < actions.size()) actions.get(button.id).run();
    }

    @Override public boolean hasUndyedBox() { return false; }
    @Override public void tick() { if (input != null) input.tick(); }
    @Override protected void keyPressed(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE) done();
        else if (input != null) input.keyPressed(c, key);
    }
    @Override protected void mouseClicked(int x, int y, int button) {
        if (input != null) input.mouseClicked(x, y, button);
        super.mouseClicked(x, y, button);
    }
    @Override public void render(int x, int y, float delta) {
        shell();
        if (input != null) input.render();
        if (input != null && input.getText().isEmpty() && !input.isFocused())
            fit("minecraft:stone", input.x + 4, input.y + 6, panelWidth - 8, 0xFF949494);
        super.render(x, y, delta);
    }
    @Override public void refresh() { init(); }
    @Override public void done() { minecraft.openScreen(parent); }
}
