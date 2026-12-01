package com.mmm.legacy;

import com.mmm.config.Configs;
import com.mmm.event.UnearthedEvent;
import com.mmm.legacy.mixin.BossOverlayAccessor;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.Window;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.resource.Identifier;
import net.minecraft.text.LiteralText;
import net.minecraft.world.BossEvent;

public final class LegacyEventBar extends BossEvent {
    private static final Identifier TEXTURE = new Identifier("textures/gui/bars.png");
    private static final LegacyEventBar BAR = new LegacyEventBar();
    private long lastProgress, lastGoal;

    private LegacyEventBar() {
        super(UUID.randomUUID(), new LiteralText(""), BossBarColor.RED, BossBarOverlay.PROGRESS);
    }

    public static void draw(Minecraft client) {
        if (!Configs.Generic.SHOW_UNEARTHED_BOSS_BAR.getBooleanValue()) return;
        var snapshot = UnearthedEvent.current().orElse(null);
        if (snapshot == null || snapshot.goal() <= 0) return;
        Window window = new Window(client);
        int width = window.getWidth(), height = window.getHeight();
        var overlay = (BossOverlayAccessor) client.gui.getBossEventOverlay();
        int y = 12 + overlay.mmm$events().size() * (client.textRenderer.fontHeight + 10);
        if (y >= height / 3) return;
        long goal = snapshot.goal(), progress = Math.max(0, Math.min(goal, snapshot.progress()));
        if (goal != BAR.lastGoal || progress != BAR.lastProgress) {
            BAR.setName(new LiteralText(String.format(Locale.US, "Unearthed: %,d / %,d", progress, goal)));
            BAR.setProgress((float)((double)progress / goal));
            BAR.lastGoal = goal;
            BAR.lastProgress = progress;
        }
        GlStateManager.color4f(1, 1, 1, 1);
        client.getTextureManager().bind(TEXTURE);
        overlay.mmm$drawBar(width / 2 - 91, y, BAR);
        String title = BAR.getName().getContent();
        client.textRenderer.drawWithShadow(title, width / 2 - client.textRenderer.getWidth(title) / 2,
                y - client.textRenderer.fontHeight, 0xffffff);
    }
}
