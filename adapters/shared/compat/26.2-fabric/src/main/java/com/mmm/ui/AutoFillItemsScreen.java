package com.mmm.ui;

import com.mmm.inventory.AutoFillItemsEditor;
import java.util.function.Supplier;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class AutoFillItemsScreen extends Screen implements AutoFillItemsEditor.Widgets {
    private final Screen parent;
    private final AutoFillItemsEditor editor = new AutoFillItemsEditor();

    public AutoFillItemsScreen(Screen parent) {
        super(Component.literal("Auto Fill Items"));
        this.parent = parent;
    }

    @Override protected void init() {
        clearWidgets();
        editor.build(this, width, height);
    }

    @Override public Supplier<String> input(int x, int y, int width, String draft) {
        EditBox field = new EditBox(font, x, y, width, 20, Component.literal("Item or block ID"));
        field.setMaxLength(256);
        field.setHint(Component.literal("minecraft:stone"));
        field.setValue(draft);
        addRenderableWidget(field);
        return field::getValue;
    }

    @Override public String heldItemId() {
        var player = net.minecraft.client.Minecraft.getInstance().player;
        if (player == null) return null;
        var stack = player.getMainHandItem();
        return stack.isEmpty() ? null : net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    @Override public void button(int x, int y, int width, String label, boolean active, Runnable click) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> click.run())
                .bounds(x, y, width, 20).build()).active = active;
    }

    @Override public void refresh() { init(); }
    @Override public void done() { onClose(); }
    @Override public void onClose() { BoardPlatform.open(parent); }
}
