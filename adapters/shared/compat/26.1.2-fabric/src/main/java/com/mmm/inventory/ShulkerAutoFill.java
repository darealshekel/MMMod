package com.mmm.inventory;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ShulkerBoxScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public record ShulkerAutoFill(LocalPlayer player, ShulkerBoxScreen screen,
                             ShulkerBoxMenu menu) implements AutoFillItems.Container {
    public static void opened(ShulkerOpenIntent intent, ClientboundOpenScreenPacket packet) {
        Minecraft mc = Minecraft.getInstance();
        if (!intent.consumeClick(mc.player, mc.level) || packet.getType() != MenuType.SHULKER_BOX
                || packet.getContainerId() <= 0 || !(AutoFillScreenAccess.current() instanceof ShulkerBoxScreen screen)) return;
        ShulkerBoxMenu menu = screen.getMenu();
        if (menu == mc.player.containerMenu && menu.containerId == packet.getContainerId())
            intent.awaitContents(menu.containerId, new ShulkerAutoFill(mc.player, screen, menu));
    }

    @Override public boolean current() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player == player && mc.gameMode != null && AutoFillScreenAccess.current() == screen
                && player.containerMenu == menu && screen.getMenu() == menu
                && !player.isSpectator() && menu.getCarried().isEmpty();
    }

    @Override public int slotCount() { return menu.slots.size(); }

    @Override public String playerItemId(int index) {
        Slot slot = menu.getSlot(index);
        if (slot.container != player.getInventory() || slot.getContainerSlot() < 0
                || slot.getContainerSlot() >= Inventory.INVENTORY_SIZE) return null;
        ItemStack stack = slot.getItem();
        return stack.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    @Override public void quickMove(int slot) {
        Minecraft.getInstance().gameMode.handleContainerInput(menu.containerId, slot, 0, ContainerInput.QUICK_MOVE, player);
    }

    @Override public void close() { player.closeContainer(); }
}
