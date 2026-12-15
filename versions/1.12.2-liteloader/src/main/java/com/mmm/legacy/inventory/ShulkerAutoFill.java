package com.mmm.legacy.inventory;

import com.mmm.inventory.AutoFillItems;
import com.mmm.inventory.ShulkerOpenIntent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity;
import net.minecraft.client.gui.screen.game.inventory.ShulkerBoxScreen;
import net.minecraft.inventory.menu.ActionType;
import net.minecraft.inventory.menu.ShulkerBoxMenu;
import net.minecraft.inventory.slot.InventorySlot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.OpenInventoryMenuS2CPacket;

public final class ShulkerAutoFill implements AutoFillItems.Container {
    private final LocalClientPlayerEntity player;
    private final ShulkerBoxScreen screen;
    private final ShulkerBoxMenu menu;
    private final int menuId;

    private ShulkerAutoFill(LocalClientPlayerEntity player, ShulkerBoxScreen screen, ShulkerBoxMenu menu) {
        this.player = player;
        this.screen = screen;
        this.menu = menu;
        this.menuId = menu.networkId;
    }

    public static void opened(ShulkerOpenIntent intent, OpenInventoryMenuS2CPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (!intent.consumeClick(mc.player, mc.world) || !"minecraft:shulker_box".equals(packet.getMenuType())
                || packet.getMenuId() <= 0 || !(mc.screen instanceof ShulkerBoxScreen)
                || !(mc.player.menu instanceof ShulkerBoxMenu)) return;
        ShulkerBoxScreen screen = (ShulkerBoxScreen) mc.screen;
        ShulkerBoxMenu menu = (ShulkerBoxMenu) mc.player.menu;
        if (screen.menu == menu && menu.networkId == packet.getMenuId())
            intent.awaitContents(menu.networkId, new ShulkerAutoFill(mc.player, screen, menu));
    }

    @Override public boolean current() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == player && mc.interactionManager != null && mc.screen == screen
                && player.menu == menu && screen.menu == menu && menu.networkId == menuId
                && !player.isSpectator() && player.inventory.getCursorItem().isEmpty();
    }

    @Override public int slotCount() { return menu.slots.size(); }

    @Override public String playerItemId(int index) {
        InventorySlot slot = menu.getSlot(index);
        // Vanilla ShulkerBoxMenu appends 27 player main inventory and 9 hotbar slots.
        if (slot.inventory != player.inventory || index < 27 || index >= 63) return null;
        ItemStack stack = slot.getItem();
        return stack.isEmpty() ? null : Item.REGISTRY.getKey(stack.getItem()).toString();
    }

    @Override public void quickMove(int slot) {
        Minecraft.getInstance().interactionManager.clickSlot(menuId, slot, 0, ActionType.QUICK_MOVE, player);
    }

    @Override public void close() { player.closeMenu(); }
}
