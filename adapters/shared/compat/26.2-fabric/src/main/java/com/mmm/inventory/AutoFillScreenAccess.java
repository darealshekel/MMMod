package com.mmm.inventory;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

public final class AutoFillScreenAccess {
    private AutoFillScreenAccess() {}

    public static Screen current() { return Minecraft.getInstance().gui.screen(); }
}
