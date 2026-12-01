package com.mmm.mixin;

import com.mmm.config.Configs;
import com.mmm.event.UnearthedEvent;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.MinecraftClient;
import com.mmm.compat.DrawContext;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.gui.hud.BossBarHud;
import net.minecraft.client.gui.hud.ClientBossBar;
import net.minecraft.entity.boss.BossBar;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BossBarHud.class)
public abstract class UnearthedBossBarHudMixin
{
    @Shadow @Final private MinecraftClient client;
    @Shadow @Final private Map<UUID, ClientBossBar> bossBars;
    @Shadow protected abstract void renderBossBar(MatrixStack matrices, int x, int y, BossBar bar);

    @Unique private ClientBossBar mmm$unearthedBar;
    @Unique private long mmm$lastProgress;
    @Unique private long mmm$lastGoal;

    // RETURN includes vanilla's early return when there are no server bars.
    @Inject(method = "render", at = @At("RETURN"))
    private void mmm$drawUnearthed(MatrixStack matrices, CallbackInfo ci)
    {
        if (!Configs.Generic.SHOW_UNEARTHED_BOSS_BAR.getBooleanValue() || client.player == null
                || client.world == null || client.options.hudHidden) return;
        DrawContext context = new DrawContext(client, matrices);
        int y = 12 + bossBars.size() * (client.textRenderer.fontHeight + 10);
        if (y >= context.getScaledWindowHeight() / 3) return;

        var snapshot = UnearthedEvent.current().orElse(null);
        if (snapshot == null || snapshot.goal() <= 0) return;
        long goal = snapshot.goal(), progress = Math.min(goal, Math.max(0L, snapshot.progress()));
        if (mmm$unearthedBar == null || progress != mmm$lastProgress || goal != mmm$lastGoal)
        {
            float fraction = (float) ((double) progress / goal);
            Text title = Text.of(String.format(Locale.US, "Unearthed: %,d / %,d", progress, goal));
            if (mmm$unearthedBar == null)
            {
                mmm$unearthedBar = new ClientBossBar(UUID.randomUUID(), title, fraction, BossBar.Color.RED,
                        BossBar.Style.PROGRESS, false, false, false);
            }
            else
            {
                mmm$unearthedBar.setName(title);
                mmm$unearthedBar.setPercent(fraction);
            }
            mmm$lastProgress = progress;
            mmm$lastGoal = goal;
        }
        int center = context.getScaledWindowWidth() / 2;
        renderBossBar(matrices, center - 91, y, mmm$unearthedBar);
        context.drawCenteredTextWithShadow(client.textRenderer, mmm$unearthedBar.getName(), center,
                y - client.textRenderer.fontHeight, 0xFFFFFF);
    }
}
