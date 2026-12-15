package com.mmm.legacy.visual.mixin;

import net.minecraft.entity.living.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntity.class)
public interface SwingDurationAccessor {
    @Invoker("getArmSwingDuration")
    int mmm$swingDuration();
}
