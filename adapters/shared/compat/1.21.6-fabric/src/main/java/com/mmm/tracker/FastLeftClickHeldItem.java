package com.mmm.tracker;

import net.minecraft.client.MinecraftClient;
import net.minecraft.item.ItemStack;

public final class FastLeftClickHeldItem
{
    private static final MalilibToolPredicate TOOLS = new MalilibToolPredicate(ItemStack.class);

    private FastLeftClickHeldItem() {}

    /** Sample at the hit: the key, GUI and main hand may all change before confirmation. */
    public static boolean blocksMining()
    {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.player == null) return false;
        boolean attackEligible = client.currentScreen == null && client.options != null
                && client.options.attackKey.isPressed();

        ItemStack stack = client.player.getMainHandStack();
        return FastLeftClickGuard.blocksMining(attackEligible, client.player.getAbilities().creativeMode, !stack.isEmpty(),
                !stack.isEmpty() && TOOLS.isTool(stack));
    }
}
