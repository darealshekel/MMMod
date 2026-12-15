package com.mmm.hud;

import com.mmm.config.Configs;
import com.mmm.config.FeatureToggle;
import com.mmm.tracker.MiningStats;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.util.math.BlockPos;

public final class HudLayoutSmoke {
    private int phase, ticks;

    public void install() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (phase < 0 || ++ticks % 12 != 0) return;
            try {
                switch (phase++) {
                    case 0 -> {
                        org.lwjgl.glfw.GLFW.glfwSetWindowSize(client.getWindow().getHandle(), 1280, 720);
                        client.options.getGuiScale().setValue(2);
                        client.onResolutionChanged();
                        Configs.Generic.HUD_Y.setIntegerValue(0);
                        Configs.Generic.HUD_X.setIntegerValue(0);
                        Configs.Generic.HUD_SCALE.setDoubleValue(1.0);
                        Configs.Generic.HUD_TITLE_VISIBLE.setBooleanValue(true);
                        Configs.Generic.HUD_SESSION_TOTAL_VISIBLE.setBooleanValue(true);
                        Configs.Generic.HUD_SESSION_TIME_VISIBLE.setBooleanValue(true);
                        FeatureToggle.MMM_HUD.setBooleanValue(true);
                        FeatureToggle.MMM_HUD_BLOCKS_PER_HOUR.setBooleanValue(true);
                        Configs.Generic.BLOCK_STATS_VISIBLE.setBooleanValue(true);
                        HudPart.reset();
                        MiningStats.startNewSession();
                        for (int i = 0; i < 4; i++) {
                            var pos = new BlockPos(100+i,64,200);
                            MiningStats.recordBlockMined(Blocks.STONE, pos, Blocks.STONE.getDefaultState(), false, true, true);
                            var block = i < 2 ? Blocks.STONE : i == 2 ? Blocks.DIAMOND_ORE : Blocks.DEEPSLATE;
                            MiningStats.recordBlockMined(block, pos, block.getDefaultState(), false);
                        }
                        check(MiningStats.getSessionBlocksMined() == 4, "FLC blocks counted");
                    }
                    case 1 -> {
                        shot(client, "game");
                        checkGroups(client);
                        client.setScreen(new InventoryScreen(client.player));
                    }
                    case 2 -> {
                        shot(client, "inventory");
                        client.setScreen(new HudMoveScreen(null));
                    }
                    case 3 -> {
                        var editor = (HudMoveScreen)client.currentScreen;
                        int col = editor.width - 36;
                        editor.mouseClicked(col, 33 + 3 * 19 + 4, 0);
                        check(!Configs.Generic.BLOCK_STATS_VISIBLE.getBooleanValue(), "block stats not toggled");
                        editor.mouseClicked(col, 33 + 3 * 19 + 4, 0);
                        check(Configs.Generic.BLOCK_STATS_VISIBLE.getBooleanValue(), "block stats not restored");
                        editor.mouseClicked(col, 33 + 8 * 19 + 4, 0);
                        check(HudPart.IGT.free(), "split IGT");
                        editor.mouseReleased(col, 189, 0);
                        HudPart.reset();
                        HudPart.load(client);
                        check(HudPart.IGT.free(), "saved IGT position");
                        checkGroups(client);
                    }
                    case 4 -> {
                        shot(client, "move");
                        var editor = (HudMoveScreen)client.currentScreen;
                        editor.mouseClicked(editor.width - 36, 33 + 8 * 19 + 4, 0);
                        check(!HudPart.IGT.free(), "join IGT");
                        checkGroups(client);
                        editor.close();
                    }
                    case 5 -> {
                        var player = client.player;
                        var pos = player.getBlockPos().down();
                        client.world.setBlockState(pos, Blocks.STONE.getDefaultState());
                        player.setStackInHand(net.minecraft.util.Hand.MAIN_HAND,
                                net.minecraft.item.Items.DIAMOND_PICKAXE.getDefaultStack());
                        Configs.Generic.NO_SWINGING_ANIMATION.setBooleanValue(false);
                        Configs.Generic.MINING_SWING_SPEED.setIntegerValue(-15);
                        client.crosshairTarget = new net.minecraft.util.hit.BlockHitResult(
                                pos.toCenterPos(), net.minecraft.util.math.Direction.UP, pos, false);
                        var attack = MinecraftClient.class.getDeclaredMethod("doAttack");
                        attack.setAccessible(true);
                        attack.invoke(client);
                        check(com.mmm.feature.MiningSwing.LOCAL.progress(player.getId(),
                                player.getMainHandStack().getItem(), player.age, 0.5f, -1, -15) > 0, "no swing on attack");
                    }
                    case 6 -> {
                        shot(client, "slow-swing");
                        var player = client.player;
                        var clock = com.mmm.feature.MiningSwing.LOCAL;
                        var item = player.getMainHandStack().getItem();
                        float before = clock.progress(player.getId(), item, player.age, 0, -1, -15);
                        check(before > 0.3f && before < 0.7f, "expected a half-finished swing");
                        var pos = player.getBlockPos().down();
                        client.crosshairTarget = new net.minecraft.util.hit.BlockHitResult(
                                pos.toCenterPos(), net.minecraft.util.math.Direction.UP, pos, false);
                        var attack = MinecraftClient.class.getDeclaredMethod("doAttack");
                        attack.setAccessible(true);
                        attack.invoke(client);
                        check(clock.progress(player.getId(), item, player.age, 0, -1, -15) == before,
                                "second mining input restarted the slow swing");
                        Configs.Generic.MINING_SWING_SPEED.setIntegerValue(0);
                        Files.writeString(Path.of("hud-layout-ok.txt"), "PASS");
                        System.out.println("HUD LAYOUT SMOKE PASSED");
                        phase = -1;
                        client.scheduleStop();
                    }
                }
            } catch (Throwable err) {
                err.printStackTrace();
                phase = -1;
                client.scheduleStop();
            }
        });
    }

    private void checkGroups(MinecraftClient client) throws Exception {
        var frames = MiningHudRenderer.class.getDeclaredMethod("frames", MinecraftClient.class);
        frames.setAccessible(true);
        var grouped = (java.util.Map<?,?>)frames.invoke(null, client);
        var seen = java.util.EnumSet.noneOf(HudPart.class);
        for (var entry : grouped.entrySet()) {
            var lines = entry.getValue().getClass().getDeclaredMethod("lines");
            lines.setAccessible(true);
            for (Object line : (java.util.List<?>) lines.invoke(entry.getValue())) {
                var part = line.getClass().getDeclaredMethod("part");
                part.setAccessible(true);
                HudPart row = (HudPart) part.invoke(line);
                check(row.group() == entry.getKey(), "wrong group " + row);
                if (row != HudPart.RANK) check(seen.add(row), "duplicate " + row);
            }
        }
        check(seen.containsAll(java.util.List.of(HudPart.TOTAL, HudPart.SPEED, HudPart.IGT, HudPart.TIME)), "missing session rows");
    }

    private void shot(MinecraftClient client, String name) {
        ScreenshotRecorder.takeScreenshot(client.getFramebuffer(), image -> {
            try (image) { image.writeTo(Path.of(name + ".png")); }
            catch (Exception e) { throw new AssertionError(e); }
        });
    }

    private void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
}
