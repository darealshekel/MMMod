package com.mmm.mixin;

import java.util.Locale;
import java.util.ArrayList;
import java.util.List;

import com.mmm.config.Configs;
import com.mmm.config.FeatureToggle;
import com.mmm.social.ActiveDiggerManager;
import com.mmm.tracker.MiningStats;
import com.mmm.tags.TierTagManager;
import com.mmm.tags.ActiveDiggerTabName;
import com.mmm.util.UiFormat;

import com.mmm.compat.DrawContext;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerListHud.class)
public abstract class PlayerListHudMixin
{
    @Shadow private Text footer;

    @Unique private Text mmm$originalFooter;
    @Unique private boolean mmm$footerDecorated;

    @ModifyArg(method = {"render", "renderScoreboardObjective"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/font/TextRenderer;getWidth(Ljava/lang/String;)I"), index = 0)
    private String mmm$measureTabScore(String value)
    {
        return com.mmm.compat.ScoreboardCompat.formatTabScore(value, Configs.Generic.SCOREBOARD_TAB_LIST_COMMAS.getBooleanValue());
    }

    @ModifyArg(method = "renderScoreboardObjective", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/font/TextRenderer;drawWithShadow(Lnet/minecraft/client/util/math/MatrixStack;Ljava/lang/String;FFI)I"), index = 1)
    private String mmm$drawTabScore(String value)
    {
        return com.mmm.compat.ScoreboardCompat.formatTabScore(value, Configs.Generic.SCOREBOARD_TAB_LIST_COMMAS.getBooleanValue());
    }

    @Inject(method = "getPlayerName", at = @At("RETURN"), cancellable = true)
    private void mmm$applyTierNameTag(PlayerListEntry entry, CallbackInfoReturnable<Text> cir)
    {
        Text original = cir.getReturnValue();
        MutableText tierDecorated = TierTagManager.decorateName(entry.getProfile().getName(), original);
        Text displayed = tierDecorated == null ? original : tierDecorated;
        MutableText activeDecorated = ActiveDiggerManager.decorateName(entry.getProfile().getName(), displayed);
        if (activeDecorated != null)
        {
            cir.setReturnValue(Configs.Generic.TIER_NAME_TAGS.getBooleanValue() ? activeDecorated
                    : ActiveDiggerTabName.colorUsername(entry.getProfile().getName(), activeDecorated));
        }
        else if (tierDecorated != null)
        {
            cir.setReturnValue(tierDecorated);
        }
    }

    @Redirect(
            method = "render",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/gui/hud/PlayerListHud;fill(Lnet/minecraft/client/util/math/MatrixStack;IIIII)V"))
    private void mmm$renderTransparentTabBackground(net.minecraft.client.util.math.MatrixStack matrices, int x1, int y1, int x2, int y2, int color)
    {
        if (!Configs.Generic.TRANSPARENT_TAB.getBooleanValue())
        {
            net.minecraft.client.gui.DrawableHelper.fill(matrices, x1, y1, x2, y2, color);
        }
    }
    @Inject(method = "render", at = @At("HEAD"))
    private void mmm$addDailyGoalToPlayerList(net.minecraft.client.util.math.MatrixStack matrices, int scaledWindowWidth, Scoreboard scoreboard, ScoreboardObjective objective, CallbackInfo ci)
    {
        DrawContext context = new DrawContext(net.minecraft.client.MinecraftClient.getInstance(), matrices);
        MutableText extraFooter = Text.empty();
        boolean hasExtraFooter = false;
        List<String> localPlayerNames = new ArrayList<>();
        if (MinecraftClient.getInstance().getNetworkHandler() != null)
        {
            for (PlayerListEntry entry : MinecraftClient.getInstance().getNetworkHandler().getPlayerList())
            {
                localPlayerNames.add(entry.getProfile().getName());
            }
        }
        List<String> remoteDiggers = ActiveDiggerManager.visibleRemoteDiggers(localPlayerNames);
        if (!remoteDiggers.isEmpty())
        {
            extraFooter.append(Text.literal("Active Diggers").formatted(Formatting.GRAY));
            for (int index = 0; index < remoteDiggers.size(); index++)
            {
                if (index % 4 == 0)
                {
                    extraFooter.append(Text.literal("\n"));
                }
                else
                {
                    extraFooter.append(Text.literal("   "));
                }
                extraFooter.append(Text.literal("\u26CF").styled(style -> style.withColor(0xE00000)))
                        .append(Text.literal(" " + remoteDiggers.get(index)).formatted(Formatting.WHITE));
            }
            hasExtraFooter = true;
        }

        if (FeatureToggle.MMM_MINING_TRACKER.getBooleanValue()
                && FeatureToggle.MMM_DAILY_GOAL.getBooleanValue())
        {
            MiningStats.GoalProgress progress = MiningStats.getDailyGoalProgress();
            if (progress.enabled())
            {
                String value = String.format(Locale.US, "%,d/%,d", Math.max(0L, progress.current()), Math.max(0L, progress.target()));
                int goalColor = UiFormat.getGoalProgressColor(progress) & 0x00FFFFFF;
                MutableText goalLine = Text.literal("Daily Goal: ").formatted(Formatting.GRAY)
                        .append(Text.literal(value).formatted(Formatting.WHITE))
                        .append(Text.literal("  " + UiFormat.formatGoalPercent(progress))
                                .styled(style -> style.withColor(goalColor)));
                if (hasExtraFooter)
                {
                    extraFooter.append(Text.literal("\n"));
                }
                extraFooter.append(goalLine);
                hasExtraFooter = true;
            }
        }

        if (!hasExtraFooter)
        {
            return;
        }

        this.mmm$originalFooter = this.footer;
        this.footer = this.mmm$originalFooter == null
                ? extraFooter
                : Text.empty().append(this.mmm$originalFooter).append(Text.literal("\n")).append(extraFooter);
        this.mmm$footerDecorated = true;
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void mmm$restorePlayerListHeader(net.minecraft.client.util.math.MatrixStack matrices, int scaledWindowWidth, Scoreboard scoreboard, ScoreboardObjective objective, CallbackInfo ci)
    {
        DrawContext context = new DrawContext(net.minecraft.client.MinecraftClient.getInstance(), matrices);
        if (this.mmm$footerDecorated)
        {
            this.footer = this.mmm$originalFooter;
            this.mmm$originalFooter = null;
            this.mmm$footerDecorated = false;
        }
    }
}
