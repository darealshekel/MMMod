package com.mmm.legacy.mixin;

import com.mmm.tracker.NativeWorldPlaytime;
import com.mmm.tracker.BlockBreakdownTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.StatsS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class LegacyStatsMixin implements NativeWorldPlaytime.Source {
    @org.spongepowered.asm.mixin.Unique private final NativeWorldPlaytime mmm$clock = new NativeWorldPlaytime();

    @Override public NativeWorldPlaytime mmm$worldPlaytime() { return mmm$clock; }

    @Inject(method = "handleStats", at = @At("RETURN"))
    private void mmm$captureStats(StatsS2CPacket packet, CallbackInfo ci) {
        mmm$clock.observe(packet.getStats().get(net.minecraft.stat.Stats.MINUTES_PLAYED), System.nanoTime());
        Minecraft client = Minecraft.getInstance();
        if (client.getNetworkHandler() == (Object) this)
            BlockBreakdownTracker.onStatsReceived(client, packet.getStats(), System.currentTimeMillis());
    }
}
