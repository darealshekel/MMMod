package com.mmm.mixin;

import com.mmm.inventory.YarnShulkerAutoFill;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(HandledScreen.class)
abstract class AutoFillInputMixin {
    // A manual action reveals the ordinary screen instead of clicking an invisible slot.
    @Inject(method = {"mouseClicked", "keyPressed"}, at = @At("HEAD"), cancellable = true)
    private void mmm$revealBeforeInput(CallbackInfoReturnable<Boolean> cir) {
        if (YarnShulkerAutoFill.waitingFor((Object) this)) {
            YarnShulkerAutoFill.clear();
            cir.setReturnValue(true);
        }
    }

    // Releasing the use button that opened the shulker is not a new interaction.
    @Inject(method = {"mouseReleased", "mouseDragged"}, at = @At("HEAD"), cancellable = true)
    private void mmm$ignorePendingRelease(CallbackInfoReturnable<Boolean> cir) {
        if (YarnShulkerAutoFill.waitingFor((Object) this)) cir.setReturnValue(true);
    }
}
