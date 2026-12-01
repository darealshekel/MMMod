package com.mmm.legacy.mixin;

import java.util.Map;
import java.util.UUID;
import net.minecraft.client.gui.overlay.BossEventOverlay;
import net.minecraft.client.world.ClientBossEvent;
import net.minecraft.world.BossEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(BossEventOverlay.class)
public interface BossOverlayAccessor {
    @Accessor("bossEvents") Map<UUID, ClientBossEvent> mmm$events();
    @Invoker("drawBossBar") void mmm$drawBar(int x, int y, BossEvent bar);
}
