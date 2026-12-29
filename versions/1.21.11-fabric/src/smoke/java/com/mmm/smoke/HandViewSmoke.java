package com.mmm.smoke;

import com.mmm.config.Configs.Generic;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;

/** Visual regression captures in a disposable world only. */
final class HandViewSmoke {
    private int tick;

    void install() {
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            var player = client.player;
            if (player == null) return;
            if (++tick == 1) client.options.getMaxFps().setValue(45);
            if (tick < 40) return;
            int scene = (tick - 40) / 25;
            if (scene == 9) {
                client.scheduleStop();
                return;
            }
            if ((tick - 40) % 25 == 0) {
                player.setStackInHand(Hand.MAIN_HAND, scene >= 6 ? ItemStack.EMPTY : new ItemStack(Items.DIAMOND_PICKAXE));
                player.setStackInHand(Hand.OFF_HAND, new ItemStack(Items.GOLD_BLOCK));
                Generic.HAND_VIEW.setBooleanValue(scene != 4);
                Generic.SHOW_ARMS.setBooleanValue(scene != 8);
                Generic.MAIN_HAND_SIZE.setDoubleValue(switch (scene) {
                    case 1, 5, 7 -> 0.5;
                    case 2 -> 1.5;
                    case 3 -> 0;
                    default -> 1;
                });
                Generic.OFF_HAND_SIZE.setDoubleValue(switch (scene) {
                    case 1, 5 -> 1.25;
                    case 2 -> 0.5;
                    case 7 -> 0;
                    default -> 1;
                });
                client.options.getMainArm().setValue(scene == 5 ? Arm.LEFT : Arm.RIGHT);
                client.options.sendClientSettings();
            }
            if ((tick - 40) % 25 == 20) {
                if (player.getMainArm() != client.options.getMainArm().getValue()) throw new AssertionError("Handedness not applied");
                if (scene < 6 && !player.getMainHandStack().isOf(Items.DIAMOND_PICKAXE)) throw new AssertionError("Main hand lost");
                if (!player.getOffHandStack().isOf(Items.GOLD_BLOCK)) throw new AssertionError("Off hand lost");
                ScreenshotRecorder.takeScreenshot(client.getFramebuffer(), image -> {
                    try (image) { image.writeTo(Path.of("hands-" + scene + ".png")); }
                    catch (Exception ex) { throw new AssertionError(ex); }
                });
            }
        });
    }
}
