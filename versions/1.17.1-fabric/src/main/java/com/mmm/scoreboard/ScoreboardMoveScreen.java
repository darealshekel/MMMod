package com.mmm.scoreboard;

import java.util.Optional;

import com.mmm.config.Configs;
import com.mmm.ui.MmmUi;

import net.minecraft.client.MinecraftClient;
import com.mmm.compat.DrawContext;
import com.mmm.compat.MmmScreen;
import net.minecraft.client.gui.screen.Screen;
import com.mmm.compat.ButtonWidget;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.text.Text;

public final class ScoreboardMoveScreen extends MmmScreen
{
    private final Screen parent;
    private boolean dragging;
    private int dragOffsetX;
    private int dragOffsetY;

    public ScoreboardMoveScreen(Screen parent)
    {
        super(new net.minecraft.text.LiteralText("Move Scoreboard"));
        this.parent = parent;
    }

    @Override
    protected void init()
    {
        MmmUi.ensureCursorVisible();
        ControlLayout layout = this.controlLayout();
        this.addDrawableChild(ButtonWidget.builder(new net.minecraft.text.LiteralText("-"), ignored -> this.adjustScale(-0.05D))
                .dimensions(layout.x() + 12, layout.y() + layout.height() - 28, 22, 20).build());
        this.addDrawableChild(ButtonWidget.builder(new net.minecraft.text.LiteralText("+"), ignored -> this.adjustScale(0.05D))
                .dimensions(layout.x() + 38, layout.y() + layout.height() - 28, 22, 20).build());
        this.addDrawableChild(ButtonWidget.builder(new net.minecraft.text.LiteralText("Reset"), ignored -> this.resetLayout())
                .dimensions(layout.x() + layout.width() - 150, layout.y() + layout.height() - 28, 64, 20).build());
        this.addDrawableChild(ButtonWidget.builder(new net.minecraft.text.LiteralText("Done"), ignored -> this.close())
                .dimensions(layout.x() + layout.width() - 80, layout.y() + layout.height() - 28, 64, 20).build());
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta)
    {
        MmmUi.ensureCursorVisible();
        context.fill(0, 0, this.width, this.height, 0x22050505);

        MinecraftClient client = MinecraftClient.getInstance();
        Optional<ScoreboardObjective> objective = ScoreboardService.getSidebarObjective(client);
        if (objective.isPresent() || com.mmm.leaderboard.WebsiteSidebar.replaces(client.world))
        {
            ScoreboardHudRenderer.Bounds bounds = ScoreboardHudRenderer.render(context, client, com.mmm.leaderboard.WebsiteSidebar.replaces(client.world) ? null : objective.orElse(null));
            context.drawBorder(bounds.left() - 2, bounds.top() - 2,
                    bounds.width() + 4, bounds.height() + 4, MmmUi.accent());
        }
        else
        {
            int messageWidth = this.textRenderer.getWidth("No sidebar scoreboard is visible.");
            context.drawText(this.textRenderer, new net.minecraft.text.LiteralText("No sidebar scoreboard is visible."),
                    Math.max(8, (this.width - messageWidth) / 2), Math.max(96, this.height / 2), MmmUi.MUTED, false);
        }

        this.drawControls(context);
        super.render(context, mouseX, mouseY, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button)
    {
        if (super.mouseClicked(mouseX, mouseY, button))
        {
            return true;
        }
        if (button != 0)
        {
            return false;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        Optional<ScoreboardObjective> objective = ScoreboardService.getSidebarObjective(client);
        if (objective.isEmpty() && !com.mmm.leaderboard.WebsiteSidebar.replaces(client.world))
        {
            return false;
        }
        ScoreboardHudRenderer.Bounds bounds = ScoreboardHudRenderer.getBounds(client, com.mmm.leaderboard.WebsiteSidebar.replaces(client.world) ? null : objective.orElse(null));
        if (!bounds.contains(mouseX, mouseY))
        {
            return false;
        }
        this.dragging = true;
        this.dragOffsetX = (int) mouseX - bounds.left();
        this.dragOffsetY = (int) mouseY - bounds.top();
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY)
    {
        if (this.dragging)
        {
            MinecraftClient client = MinecraftClient.getInstance();
            if (com.mmm.leaderboard.WebsiteSidebar.replaces(client.world))
                ScoreboardHudRenderer.setPosition(client, null, (int) mouseX - this.dragOffsetX, (int) mouseY - this.dragOffsetY);
            else ScoreboardService.getSidebarObjective(client).ifPresent(objective -> ScoreboardHudRenderer.setPosition(
                    client, objective, (int) mouseX - this.dragOffsetX, (int) mouseY - this.dragOffsetY));
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button)
    {
        if (button == 0 && this.dragging)
        {
            this.dragging = false;
            Configs.saveToFile();
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double verticalAmount)
    {
        this.adjustScale(verticalAmount > 0.0D ? 0.05D : -0.05D);
        return true;
    }

    @Override
    public void close()
    {
        Configs.saveToFile();
        MinecraftClient.getInstance().setScreen(this.parent);
    }

    @Override
    public boolean shouldPause()
    {
        return MmmUi.shouldPauseGame();
    }

    @Override
    public void renderBackground(DrawContext context)
    {
    }

    private void drawControls(DrawContext context)
    {
        ControlLayout layout = this.controlLayout();
        MmmUi.card(context, layout.x(), layout.y(), layout.width(), layout.height(), MmmUi.PANEL, MmmUi.BORDER);
        MmmUi.drawSectionHeading(context, this.textRenderer, "MOVE SCOREBOARD",
                layout.x() + 12, layout.y() + 12, layout.width() - 24);
        MmmUi.drawTextWithin(context, this.textRenderer, "Drag the live sidebar. Scroll or +/- to resize it.",
                layout.x() + 12, layout.y() + 28, layout.width() - 24, MmmUi.MUTED, false);
        String size = "Size: " + Math.round(Configs.Generic.SCOREBOARD_SCALE.getDoubleValue() * 100.0D) + "%";
        MmmUi.drawTextWithin(context, this.textRenderer, size, layout.x() + 70,
                layout.y() + layout.height() - 22, 90, MmmUi.accent(), false);
    }

    private void adjustScale(double delta)
    {
        double scale = Math.max(0.5D, Math.min(2.0D,
                Configs.Generic.SCOREBOARD_SCALE.getDoubleValue() + delta));
        Configs.Generic.SCOREBOARD_SCALE.setDoubleValue(Math.round(scale * 100.0D) / 100.0D);
        Configs.saveToFile();
    }

    private void resetLayout()
    {
        ScoreboardHudRenderer.resetPosition();
        Configs.Generic.SCOREBOARD_SCALE.resetToDefault();
        Configs.saveToFile();
    }

    private ControlLayout controlLayout()
    {
        int panelWidth = 294;
        int panelHeight = 80;
        return new ControlLayout(12, 12, panelWidth, panelHeight);
    }

    private record ControlLayout(int x, int y, int width, int height)
    {
    }
}
