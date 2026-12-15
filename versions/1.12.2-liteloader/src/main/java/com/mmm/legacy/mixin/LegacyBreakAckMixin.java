package com.mmm.legacy.mixin;

import com.mmm.timer.MmmBlockBreakDetector;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.BlockUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.BlocksUpdateS2CPacket;
import com.mmm.inventory.ShulkerOpenIntent;
import com.mmm.legacy.inventory.ShulkerAutoFill;
import net.minecraft.network.packet.s2c.play.OpenInventoryMenuS2CPacket;
import net.minecraft.network.packet.s2c.play.InventoryMenuContentS2CPacket;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public class LegacyBreakAckMixin implements ShulkerOpenIntent.Owner {
    @Unique private final ShulkerOpenIntent mmm$intent = new ShulkerOpenIntent();

    @Override public ShulkerOpenIntent mmm$shulkerIntent() { return mmm$intent; }

    @Inject(method = "handleOpenInventoryMenu", at = @At("RETURN"))
    private void mmm$opened(OpenInventoryMenuS2CPacket packet, CallbackInfo ci) {
        ShulkerAutoFill.opened(mmm$intent, packet);
    }

    @Inject(method = "handleInventoryMenuContent", at = @At("RETURN"))
    private void mmm$receivedContents(InventoryMenuContentS2CPacket packet, CallbackInfo ci) {
        mmm$intent.contents(packet.getMenuId(), packet.getItems().size());
    }

    @Inject(method = "handleCloseInventoryMenu", at = @At("RETURN"))
    private void mmm$closed(CallbackInfo ci) {
        mmm$intent.clear();
    }

    @Inject(method = "handleBlockUpdate", at = @At("TAIL"))
    private void mmm$block(BlockUpdateS2CPacket packet, CallbackInfo ci) {
        MmmBlockBreakDetector.acknowledged(packet.getPos(), packet.getBlockState());
    }

    @Inject(method = "handleBlocksUpdate", at = @At("TAIL"))
    private void mmm$blocks(BlocksUpdateS2CPacket packet, CallbackInfo ci) {
        for (BlocksUpdateS2CPacket.BlockUpdate update : packet.getUpdates())
            MmmBlockBreakDetector.acknowledged(update.getBlockPos(), update.getBlockState());
    }
}
