package com.mmm.mixin;

import com.mmm.config.Configs;
import com.mmm.event.UnearthedEvent;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.BossHealthOverlay;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.world.BossEvent;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BossHealthOverlay.class)
public abstract class UnearthedBossBarHudMixin
{
    @Shadow @Final private Minecraft minecraft;
    @Shadow @Final private Map<UUID, LerpingBossEvent> events;
    @Shadow protected abstract void extractBar(GuiGraphicsExtractor context, int x, int y, BossEvent bar);

    @Unique private LerpingBossEvent mmm$unearthedBar;
    @Unique private long mmm$lastProgress;
    @Unique private long mmm$lastGoal;

    // RETURN includes vanilla's early return when there are no server bars.
    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void mmm$drawUnearthed(GuiGraphicsExtractor context, CallbackInfo ci)
    {
        if (!Configs.Generic.SHOW_UNEARTHED_BOSS_BAR.getBooleanValue() || minecraft.player == null
                || minecraft.level == null) return;
        int y = 12 + events.size() * (minecraft.font.lineHeight + 10);
        if (y >= context.guiHeight() / 3) return;

        var snapshot = UnearthedEvent.current().orElse(null);
        if (snapshot == null || snapshot.goal() <= 0) return;
        long goal = snapshot.goal(), progress = Math.clamp(snapshot.progress(), 0L, goal);
        if (mmm$unearthedBar == null || progress != mmm$lastProgress || goal != mmm$lastGoal)
        {
            float fraction = (float) ((double) progress / goal);
            Component title = Component.literal(String.format(Locale.US, "Unearthed: %,d / %,d", progress, goal));
            if (mmm$unearthedBar == null)
            {
                mmm$unearthedBar = new LerpingBossEvent(UUID.randomUUID(), title, fraction, BossEvent.BossBarColor.RED,
                        BossEvent.BossBarOverlay.PROGRESS, false, false, false);
            }
            else
            {
                mmm$unearthedBar.setName(title);
                mmm$unearthedBar.setProgress(fraction);
            }
            mmm$lastProgress = progress;
            mmm$lastGoal = goal;
        }
        int center = context.guiWidth() / 2;
        if (events.isEmpty()) context.nextStratum();
        extractBar(context, center - 91, y, mmm$unearthedBar);
        context.centeredText(minecraft.font, mmm$unearthedBar.getName(), center,
                y - minecraft.font.lineHeight, 0xFFFFFFFF);
    }
}
