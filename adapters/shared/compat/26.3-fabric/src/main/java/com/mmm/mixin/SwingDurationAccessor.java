package com.mmm.mixin;

import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntity.class)
public interface SwingDurationAccessor {
    @Invoker("getModifiedSwingDuration")
    int mmm$swingDuration(net.minecraft.world.item.component.SwingAnimation animation);
}
