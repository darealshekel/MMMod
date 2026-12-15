package com.mmm.mixin;

import com.mmm.tags.PlayerTagPayload;
import com.mmm.tags.TierTagManager;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.ChatTypeDecoration;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatTypeDecoration.Parameter.class)
public abstract class DecorationParameterMixin
{
    @Inject(method = "select", at = @At("RETURN"), cancellable = true)
    private void mmm$decorateChatSender(Component content, ChatType.Bound parameters, CallbackInfoReturnable<Component> cir)
    {
        if ((Object) this != ChatTypeDecoration.Parameter.SENDER)
        {
            return;
        }
        Component sender = cir.getReturnValue();
        if (sender == null || !PlayerTagPayload.isMinecraftUsername(sender.getString())) return;
        MutableComponent decorated = TierTagManager.decorateDisplayedName(sender);
        if (decorated != null)
        {
            cir.setReturnValue(decorated);
        }
    }
}
