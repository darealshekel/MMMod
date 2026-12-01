package com.mmm.tracker;

import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;
import net.minecraft.item.MiningToolItem;

public final class FastLeftClickHeldItem
{
    private FastLeftClickHeldItem() {}

    /** Sample at the hit: the key, GUI and main hand may all change before confirmation. */
    public static boolean blocksMining()
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) return false;
        boolean attackEligible = client.currentScreen == null && client.options != null
                && client.options.keyAttack.isPressed();

        ItemStack stack = client.player.getMainHandStack();
        return FastLeftClickGuard.blocksMining(attackEligible, client.player.getAbilities().creativeMode, !stack.isEmpty(),
                stack.getItem() instanceof MiningToolItem);
    }
}
