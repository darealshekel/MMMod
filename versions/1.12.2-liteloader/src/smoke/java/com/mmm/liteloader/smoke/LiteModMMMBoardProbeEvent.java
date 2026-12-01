package com.mmm.liteloader.smoke;

import com.mmm.config.Configs;
import com.mmm.event.UnearthedEvent;
import com.mmm.legacy.settings.HudEditorScreen;
import com.mmm.sync.SupporterRoles;
import com.mmm.tags.LegacyNameFormatter;
import java.awt.image.BufferedImage;
import java.lang.reflect.Field;
import java.time.Instant;
import java.util.Collections;
import java.util.function.LongSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.render.Window;
import net.minecraft.text.Formatting;
import net.minecraft.text.LiteralText;

/** Lives only in the separate test driver. Exercise the installed artifact's real HUD and font. */
final class LiteModMMMBoardProbeEvent extends Screen {
    private static final long END = Instant.parse("2027-01-01T00:00:00Z").toEpochMilli();
    private static long now = END - 1;
    private static int phase;
    private static String line;
    private static int firstCyan;

    static boolean step(Minecraft mc) throws Exception {
        switch (phase++) {
            case 0:
                Object poller = field(UnearthedEvent.class, "POLLER").get(null);
                field(poller.getClass(), "clock").set(poller, (LongSupplier) () -> now);
                field(poller.getClass(), "nextAttempt").setLong(poller, Long.MAX_VALUE);
                field(poller.getClass(), "cachedAt").setLong(poller, now);
                field(poller.getClass(), "cached").set(poller, new UnearthedEvent.Snapshot(500, 1000, 500, 1, Instant.ofEpochMilli(now)));
                Field snapshot = field(SupporterRoles.class, "snapshot");
                var ctor = snapshot.getType().getDeclaredConstructors()[0];
                ctor.setAccessible(true);
                snapshot.set(null, ctor.newInstance(Collections.singletonMap("sample", SupporterRoles.Role.SUPPORTER), System.nanoTime()));
                var original = new LiteralText("[G] Sample !");
                original.getStyle().setColor(Formatting.BLUE);
                line = LegacyNameFormatter.active("Sample", original).getFormattedString();
                check(mc.textRenderer.getWidth(line) == mc.textRenderer.getWidth("[G] Sample !"), "Gradient changed width");
                mc.openScreen(new LiteModMMMBoardProbeEvent());
                return false;
            case 1:
                firstCyan = inspect(mc, true);
                mc.openScreen(new HudEditorScreen(null));
                LiteModMMMBoardProbe.click(mc.screen, "Unearthed Boss Bar: ON");
                reload(false);
                mc.openScreen(new LiteModMMMBoardProbeEvent());
                return false;
            case 2:
                int secondCyan = inspect(mc, false);
                check(firstCyan != secondCyan, "Cached string did not animate");
                mc.openScreen(new HudEditorScreen(null));
                LiteModMMMBoardProbe.click(mc.screen, "Unearthed Boss Bar: OFF");
                reload(true);
                mc.openScreen(new LiteModMMMBoardProbeEvent());
                return false;
            case 3:
                inspect(mc, true);
                now = END;
                return false;
            default:
                inspect(mc, false);
                return true;
        }
    }

    static void reload(boolean expected) {
        var setting = Configs.Generic.SHOW_UNEARTHED_BOSS_BAR;
        check(setting.getBooleanValue() == expected, "HUD click missed");
        check(com.mmm.storage.AsyncPersistence.flush(java.time.Duration.ofSeconds(5)), "Timed out saving visibility");
        setting.setBooleanValue(!expected);
        Configs.loadFromFile();
        check(setting.getBooleanValue() == expected, "Visibility did not survive reload");
    }

    @Override public void render(int x, int y, float delta) {
        fill(18, 38, 150, 54, 0xff000000);
        minecraft.textRenderer.draw(line, 20, 40, 0xffffff);
    }

    private static int inspect(Minecraft mc, boolean barVisible) {
        BufferedImage frame = Screenshot.take(mc.width, mc.height, mc.getRenderTarget());
        try {
            Window window = new Window(mc);
            int scale = window.getScale(), red = 0, cyan = 0, blue = 0, signature = 1;
            for (int x = window.getWidth()/2 - 89; x < window.getWidth()/2 - 4; x++)
                for (int y = 12; y < 17; y++) {
                    int c = frame.getRGB(x * scale, y * scale);
                    if (((c >> 16) & 255) > 100 && ((c >> 8) & 255) < 65 && (c & 255) < 65) red++;
                }
            for (int x = 20; x < 120; x++) for (int y = 40; y < 50; y++) {
                int c = frame.getRGB(x * scale, y * scale) & 0xffffff;
                if (c == 0x5555ff) blue++;
                if ((c & 255) > 180 && ((c >> 8) & 255) > 135 && (c >> 16) < 200) {
                    cyan++;
                    signature = 31 * signature + c;
                }
            }
            System.out.println("MMM_EVENT_COLOR_PIXELS visible=" + barVisible + " red=" + red + " blue=" + blue + " cyan=" + cyan);
            check(barVisible ? red > 100 : red < 40, "Unexpected event pixels: snapshot=" + UnearthedEvent.current()
                    + ", center=" + Integer.toHexString(frame.getRGB((window.getWidth()/2 - 40)*scale, 14*scale)));
            check(blue > 10 && cyan > 15, "Missing team or supporter glyphs");
            return signature;
        } finally { frame.flush(); }
    }

    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
    private static void check(boolean ok, String message) { if (!ok) throw new AssertionError(message); }
}
