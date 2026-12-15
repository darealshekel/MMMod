package com.mmm.ui;

import com.mmm.inventory.AutoFillItemsEditor;
import java.util.function.Supplier;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.text.Text;

public final class AutoFillItemsScreen extends Screen implements AutoFillItemsEditor.Widgets {
    private final Screen parent;
    private final AutoFillItemsEditor editor = new AutoFillItemsEditor();

    public AutoFillItemsScreen(Screen parent) {
        super(Text.literal("Auto Fill Items"));
        this.parent = parent;
    }

    @Override protected void init() {
        clearChildren();
        editor.build(this, width, height);
    }

    @Override public Supplier<String> input(int x, int y, int width, String draft) {
        TextFieldWidget field = new TextFieldWidget(textRenderer, x, y, width, 20, Text.literal("Item or block ID"));
        field.setMaxLength(256);
        field.setPlaceholder(Text.literal("minecraft:stone"));
        field.setText(draft);
        addDrawableChild(field);
        return field::getText;
    }

    @Override public String heldItemId() {
        var player = MinecraftClient.getInstance().player;
        if (player == null) return null;
        var stack = player.getMainHandStack();
        return stack.isEmpty() ? null : net.minecraft.registry.Registries.ITEM.getId(stack.getItem()).toString();
    }

    @Override public void button(int x, int y, int width, String label, boolean active, Runnable click) {
        addDrawableChild(ButtonWidget.builder(Text.literal(label), b -> click.run())
                .dimensions(x, y, width, 20).build()).active = active;
    }

    @Override public void refresh() { init(); }
    @Override public void done() { close(); }
    @Override public void close() { MinecraftClient.getInstance().setScreen(parent); }
}
