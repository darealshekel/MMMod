package com.mmm.mixin;

import com.mmm.inventory.ShulkerAutoFill;
import com.mmm.inventory.ShulkerOpenIntent;
import com.mmm.scoreboard.ScoreboardState;
import com.mmm.tracker.NativeWorldPlaytime;
import com.mmm.tracker.BlockBreakdownTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundAwardStatsPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPlayNetworkHandlerMixin implements ShulkerOpenIntent.Owner, NativeWorldPlaytime.Source {
    @org.spongepowered.asm.mixin.Unique private final NativeWorldPlaytime mmm$clock = new NativeWorldPlaytime();

    @Override public NativeWorldPlaytime mmm$worldPlaytime() { return mmm$clock; }

    @Unique private final ShulkerOpenIntent mmm$intent = new ShulkerOpenIntent();

    @Override public ShulkerOpenIntent mmm$shulkerIntent() { return mmm$intent; }

    @Inject(method = "handleOpenScreen", at = @At("RETURN"))
    private void mmm$opened(ClientboundOpenScreenPacket packet, CallbackInfo ci) {
        ShulkerAutoFill.opened(mmm$intent, packet);
    }

    @Inject(method = "handleContainerContent", at = @At("RETURN"))
    private void mmm$receivedContents(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
        mmm$intent.contents(packet.containerId(), packet.items().size());
    }

    @Inject(method = {"handleContainerClose", "handleMountScreenOpen"}, at = @At("RETURN"))
    private void mmm$invalidateShulker(CallbackInfo ci) {
        mmm$intent.clear();
    }

    @Inject(method = "handleAwardStats", at = @At("RETURN"))
    private void mmm$captureBlockBreakdown(ClientboundAwardStatsPacket packet, CallbackInfo ci)
    {
        var playTime = net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.PLAY_TIME);
        if (packet.stats().containsKey(playTime)) mmm$clock.observe(packet.stats().get(playTime), System.nanoTime());
        BlockBreakdownTracker.captureVanillaStats(Minecraft.getInstance(), System.currentTimeMillis());
    }

    @Inject(method = "handleAddObjective", at = @At("HEAD"))
    private void mmm$resetScoreboardPageOnObjective(ClientboundSetObjectivePacket packet, CallbackInfo ci)
    {
        ScoreboardState.resetPage();
    }

    @Inject(method = "handleSetDisplayObjective", at = @At("HEAD"))
    private void mmm$resetScoreboardPageOnDisplay(ClientboundSetDisplayObjectivePacket packet, CallbackInfo ci)
    {
        ScoreboardState.resetPage();
    }
}
