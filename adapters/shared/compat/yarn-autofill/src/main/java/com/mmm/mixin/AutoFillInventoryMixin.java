package com.mmm.mixin;

import com.mmm.inventory.ShulkerOpenIntent;
import com.mmm.inventory.YarnAutoFillPlatform;
import com.mmm.inventory.YarnShulkerAutoFill;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import net.minecraft.network.packet.s2c.play.OpenScreenS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
abstract class AutoFillInventoryMixin implements ShulkerOpenIntent.Owner {
    @Unique private final ShulkerOpenIntent mmm$intent = new ShulkerOpenIntent();

    @Override public ShulkerOpenIntent mmm$shulkerIntent() { return mmm$intent; }

    @Inject(method = "onOpenScreen", at = @At("TAIL"))
    private void mmm$opened(OpenScreenS2CPacket packet, CallbackInfo ci) {
        YarnShulkerAutoFill.opened(mmm$intent, packet);
    }

    @Inject(method = "onCloseScreen", at = @At("TAIL"))
    private void mmm$closed(CallbackInfo ci) {
        mmm$intent.clear();
    }

    @Inject(method = "onInventory", at = @At("TAIL"))
    private void mmm$afterFullInventory(InventoryS2CPacket packet, CallbackInfo ci) {
        YarnAutoFillPlatform.contentsApplied(mmm$intent, packet);
    }
}
