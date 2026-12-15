package com.mmm.inventory;

import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import net.minecraft.registry.Registries;

public final class YarnAutoFillPlatform {
    private YarnAutoFillPlatform() {}

    static String blockId(net.minecraft.block.Block block) {
        return Registries.BLOCK.getId(block).toString();
    }

    static String itemId(ItemStack stack) {
        return Registries.ITEM.getId(stack.getItem()).toString();
    }

    public static void contentsApplied(ShulkerOpenIntent intent, InventoryS2CPacket packet) {
        intent.contents(packet.getSyncId(), packet.getContents().size());
    }
}
