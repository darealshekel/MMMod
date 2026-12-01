package com.mmm.tracker;

import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;

public final class FastLeftClickHeldItem
{
    private static final MalilibToolPredicate TOOLS = new MalilibToolPredicate(ItemStack.class);

    private FastLeftClickHeldItem() {}

    /** Sample at the hit: the key, GUI and main hand may all change before confirmation. */
    public static boolean blocksMining()
    {
        Minecraft client = Minecraft.getInstance();
        if (client == null || client.player == null) return false;
        boolean attackEligible = client.gui.screen() == null && client.options != null
                && client.options.keyAttack.isDown();

        ItemStack stack = client.player.getMainHandItem();
        return FastLeftClickGuard.blocksMining(attackEligible, client.player.getAbilities().instabuild, !stack.isEmpty(),
                !stack.isEmpty() && TOOLS.isTool(stack));
    }
}
