package com.mmm.hud;

import java.util.List;
import java.util.function.Function;
import com.mmm.config.Configs;
import com.mmm.social.ActiveDiggerManager;
import com.mmm.timer.TimerHudRenderer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

public final class ActiveDiggersHudRenderer
{
    public static final int WIDTH = ActiveDiggersPanel.WIDTH;

    private ActiveDiggersHudRenderer() { }

    public static void render(DrawContext context, MinecraftClient client)
    {
        if (client == null || client.player == null || client.world == null || client.options.hudHidden
                || client.currentScreen instanceof HudMoveScreen
                || !Configs.Generic.SHOW_ACTIVE_DIGGERS.getBooleanValue()) return;
        TimerHudRenderer.drawModule(context, client, HudModuleId.ACTIVE_DIGGERS, false);
    }

    public static int height(MinecraftClient client)
    {
        return ActiveDiggersPanel.height(ActiveDiggerManager.visibleRemoteDiggers(List.of()).size(),
                client.getWindow().getScaledHeight(), client.textRenderer.fontHeight + 3,
                Configs.Generic.ACTIVE_DIGGERS_SCALE.getDoubleValue());
    }

    public static void draw(DrawContext context, MinecraftClient client, boolean preview)
    {
        draw(context, client, preview, Text::literal);
    }

    public static void draw(DrawContext context, MinecraftClient client, boolean preview, Function<String, Text> usernameText)
    {
        ActiveDiggersPanel.draw(ActiveDiggerManager.visibleRemoteDiggers(List.of()), client.getWindow().getScaledHeight(),
                client.textRenderer.fontHeight + 3, Configs.Generic.ACTIVE_DIGGERS_SCALE.getDoubleValue(), preview,
                (height, color) -> context.fill(0, 0, WIDTH, height, color),
                (label, y, color) -> context.drawText(client.textRenderer, label, 4, y, color, Configs.useHudTextShadow()),
                (name, y, color) -> context.drawText(client.textRenderer,
                        Text.empty().append(Text.literal("\u26CF ").styled(style -> style.withColor(0xE00000)))
                                .append(usernameText.apply(name)), 4, y, color, Configs.useHudTextShadow()));
    }
}
