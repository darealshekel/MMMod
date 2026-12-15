package com.mmm.inventory;

import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.item.ItemStack;
import net.minecraft.network.packet.s2c.play.OpenScreenS2CPacket;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.screen.ShulkerBoxScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;
import net.minecraft.util.hit.BlockHitResult;

public final class YarnShulkerAutoFill {
    private YarnShulkerAutoFill() {}

    private static ShulkerOpenIntent intent(ClientPlayNetworkHandler connection) {
        return ((ShulkerOpenIntent.Owner) connection).mmm$shulkerIntent();
    }

    public static void clear() {
        ClientPlayNetworkHandler connection = MinecraftClient.getInstance().getNetworkHandler();
        if (connection != null) intent(connection).clear();
    }

    public static void clicked(ClientPlayerEntity player, BlockHitResult hit) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (AutoFillItems.enabled() && AutoFillItems.hasItems() && client.player == player
                && client.world != null && client.currentScreen == null && !player.isSpectator()
                && player.currentScreenHandler == player.playerScreenHandler
                && client.world.getBlockState(hit.getBlockPos()).getBlock() instanceof ShulkerBoxBlock box) {
            intent(player.networkHandler).click(player, client.world, YarnAutoFillPlatform.blockId(box));
        }
    }

    public static void opened(ShulkerOpenIntent intent, OpenScreenS2CPacket packet) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!intent.consumeClick(client.player, client.world) || packet.getSyncId() <= 0
                || packet.getScreenHandlerType() != ScreenHandlerType.SHULKER_BOX
                || !(client.currentScreen instanceof ShulkerBoxScreen screen)) return;
        ShulkerBoxScreenHandler handler = screen.getScreenHandler();
        if (handler == client.player.currentScreenHandler && handler.syncId == packet.getSyncId()) {
            intent.awaitContents(handler.syncId, new Box(client, client.player, screen));
        }
    }

    public static boolean waitingFor(Object screen) {
        MinecraftClient client = MinecraftClient.getInstance();
        return screen instanceof ShulkerBoxScreen box && client.currentScreen == screen && client.player != null
                && intent(client.player.networkHandler).awaitingContents(box.getScreenHandler().syncId);
    }

    private static final class Box implements AutoFillItems.Container {
        private final MinecraftClient client;
        private final ClientPlayerEntity player;
        private final ShulkerBoxScreen screen;
        private final ShulkerBoxScreenHandler handler;

        Box(MinecraftClient client, ClientPlayerEntity player, ShulkerBoxScreen screen) {
            this.client = client;
            this.player = player;
            this.screen = screen;
            this.handler = screen.getScreenHandler();
        }

        public boolean current() {
            return client.player == player && client.currentScreen == screen && client.interactionManager != null
                    && player.currentScreenHandler == handler && !player.isSpectator() && handler.getCursorStack().isEmpty();
        }

        public int slotCount() {
            return handler.slots.size();
        }

        public String playerItemId(int slot) {
            Slot source = handler.getSlot(slot);
            if (source.inventory != player.getInventory() || source.getIndex() < 0 || source.getIndex() >= 36) return null;
            ItemStack stack = source.getStack();
            return stack.isEmpty() ? null : YarnAutoFillPlatform.itemId(stack);
        }

        public void quickMove(int slot) {
            client.interactionManager.clickSlot(handler.syncId, slot, 0, SlotActionType.QUICK_MOVE, player);
        }

        public void close() {
            player.closeHandledScreen();
        }
    }
}
