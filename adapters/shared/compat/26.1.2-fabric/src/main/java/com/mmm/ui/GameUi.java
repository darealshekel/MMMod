package com.mmm.ui;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;

/** Widget and event signatures for 26.1 through 26.3. */
public final class GameUi {
    private GameUi() {}

    public static KeyEvent key(int key, int scan, int modifiers) {
        return new KeyEvent(key, scan, modifiers);
    }

    public static boolean visible(AbstractWidget widget) {
        return widget.visible;
    }

    public static void show(AbstractWidget widget, boolean visible) {
        widget.visible = visible;
    }

    public static void before(Screen screen, Runnable action) {
        ScreenEvents.beforeExtract(screen).register((current, context, x, y, delta) -> action.run());
    }

    public static void after(Screen screen, Consumer<GuiGraphicsExtractor> action) {
        ScreenEvents.afterExtract(screen).register((current, context, x, y, delta) -> action.accept(context));
    }

    public static SimpleSoundInstance click() {
        return SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F);
    }

    public static SimpleSoundInstance sound(SoundEvent event) {
        return SimpleSoundInstance.forUI(event, 1.0F, 1.0F);
    }

    abstract static class Action extends Button {
        Action(int x, int y, int w, int h, Component label, OnPress press, CreateNarration narration) {
            super(x, y, w, h, label, press, narration);
        }

        @Override protected final void extractContents(GuiGraphicsExtractor c, int mx, int my, float delta) {
            drawButton(c);
        }

        protected abstract void drawButton(GuiGraphicsExtractor c);
    }

    abstract static class Slot extends AbstractButton {
        Slot(int x, int y, int w, int h, Component label) {
            super(x, y, w, h, label);
        }

        @Override protected final void extractContents(GuiGraphicsExtractor c, int mx, int my, float delta) {
            drawButton(c);
        }

        protected abstract void drawButton(GuiGraphicsExtractor c);
    }
}
