package com.mmm.mixin;

import com.mmm.inventory.YarnShulkerAutoFill;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ShulkerBoxScreen.class)
abstract class AutoFillScreenMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void mmm$waitForInitialInventory(CallbackInfo ci) {
        if (YarnShulkerAutoFill.waitingFor(this)) ci.cancel();
    }
}
