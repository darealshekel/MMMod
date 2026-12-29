package com.mmm.hud;

import com.mmm.flight.FlightLog;
import com.mmm.flight.FlightPlayback;
import com.mmm.storage.SessionData;
import com.mmm.ui.MmmUi;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.Identifier;

final class FlightView implements AutoCloseable {
    private static final Identifier FRAME = Identifier.tryParse("mmm:session_flight");
    private static final int GOLD = 0xffffb54d, WHITE = 0xfffaf7f4, MUTED = 0xffb4aebc;
    private static final String[] LABELS = {"Blocks / hour", "Session IGT", "Elapsed time", "Most mined block"};
    private final MinecraftClient client = MinecraftClient.getInstance();
    private final SummaryReport screen;
    private final String world, total, share;
    private final String[] values;
    private final ItemStack[] icons;
    private final boolean partial;
    private final List<PositionedSoundInstance> sounds = new ArrayList<>();
    private FlightPlayback player;
    private NativeImageBackedTexture texture;
    private int[] pixels;
    private int viewport, frameWidth, frameHeight;
    private String error;
    private ButtonWidget play, compare, terrain, dimension;

    FlightView(SummaryReport screen, FlightLog log, SessionData session, String world,
               ItemStack icon, String name, String share) {
        this.screen = screen;
        this.world = world;
        this.share = share;
        total = String.format(Locale.US, "%,d", session.totalBlocks);
        values = new String[]{String.format(Locale.US, "%,d", session.getAverageBlocksPerHour()),
                session.getDurationString(), session.getWallDurationString(), name};
        icons = new ItemStack[]{new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.CLOCK),
                new ItemStack(Items.COMPASS), icon};
        partial = log.partial();
        if (log.empty()) {
            error = session.totalBlocks == 0 ? "No blocks mined yet" : "No recording for this session";
        } else {
            player = new FlightPlayback(log, FlightView::blockPixels);
        }
    }

    List<ButtonWidget> buttons(int width, int height, Runnable details, Runnable done) {
        int panel = Math.min(250, Math.max(136, width / 3));
        viewport = width - panel;
        int bottom = height - 28;
        List<ButtonWidget> buttons = new ArrayList<>();
        buttons.add(SummaryScreen.button("Full details", viewport + 7, bottom, panel - 62, 20, details));
        buttons.add(SummaryScreen.button("Done", width - 51, bottom, 44, 20, done));
        if (player == null) return buttons;
        play = SummaryScreen.button("Skip", 6, bottom, 46, 20, () -> {
            if (player.finished()) replay(); else finish();
        });
        compare = SummaryScreen.button("Before", 55, bottom, 46, 20, player::toggleBefore);
        terrain = SummaryScreen.button("Cutaway", 104, bottom, Math.min(80, viewport - 110), 20, player::toggleCutaway);
        buttons.add(play);
        buttons.add(compare);
        buttons.add(terrain);
        if (player.multipleDimensions()) {
            dimension = SummaryScreen.button("Dimension", viewport - 74, 7, 68, 20, () -> {
                stopSounds();
                player.nextDimension();
            });
            buttons.add(dimension);
        }
        controls();
        return buttons;
    }

    private void controls() {
        boolean finished = player.finished();
        play.setMessage(SummaryScreen.literal(finished ? "Replay" : "Skip"));
        compare.visible = terrain.visible = finished;
        compare.setMessage(SummaryScreen.literal(player.before() ? "After" : "Before"));
        terrain.setMessage(SummaryScreen.literal(player.cutaway() ? "Full terrain" : "Cutaway"));
    }

    void finish() {
        stopSounds();
        if (player != null) player.skip();
    }

    void replay() {
        stopSounds();
        if (player != null) player.replay();
    }

    boolean drag(double x, double dx, double dy) {
        if (x >= viewport || player == null) return false;
        if (!player.finished()) finish();
        player.drag(dx, dy);
        return true;
    }

    void zoom(double amount) {
        if (player == null || amount == 0) return;
        if (!player.finished()) finish();
        player.zoom(amount);
    }

    void render(int width, int height) {
        var c = screen.context;
        c.fill(0, 0, width, height, 0xff100e13);
        if (player != null) {
            try {
                drawFrame(height);
            } catch (RuntimeException failure) {
                Logger.getLogger("MMM").log(Level.WARNING, "Could not render session replay", failure);
                close();
                player = null;
                play.visible = compare.visible = terrain.visible = false;
                if (dimension != null) dimension.visible = false;
                error = "Replay unavailable";
            }
        }
        screen.gradient(0, 0, viewport, 55, 0xf5000000, 0);
        screen.gradient(0, height - 74, viewport, height, 0, 0xf5000000);
        int room = viewport - (player != null && player.multipleDimensions() ? 88 : 22);
        fit("MMM / Session summary", 11, 10, room, WHITE);
        fit(world, 11, 24, room, MUTED);
        if (player == null) {
            fit(error, 11, height / 2, viewport - 22, MUTED);
        } else {
            String id = player.dimension();
            String label = id.substring(id.indexOf(':') + 1).replace('_', ' ');
            String phase = !player.finished() ? "Flyover" : player.before() ? "Before" : "After";
            fit(label + " / " + phase + (player.cutaway() ? " / Cutaway" : "") + (partial ? " (partial)" : ""),
                    10, height - 50, viewport - 20, WHITE);
            c.fill(10, height - 37, viewport - 10, height - 35, 0xff302930);
            c.fill(10, height - 37, 10 + Math.round((viewport - 20) * player.progress()), height - 35, GOLD);
        }
        int panel = width - viewport;
        int inset = panel >= 180 ? 18 : 9;
        int left = viewport + inset, usable = panel - 2 * inset;
        int row = Math.min(42, Math.max(24, (height - 102) / 4));
        int top = Math.max(8, (height - 90 - 4 * row) / 2);
        c.fill(left, top, left + 15, top + 2, 0xffe00000);
        fit("Blocks mined", left, top + 9, usable, MUTED);
        value(total, left, top + 22, usable, 2.6f, GOLD);
        int visible = player == null ? 4 : player.visibleStats();
        for (int i = 0; i < visible; i++) {
            int y = top + 51 + i * row;
            c.drawItem(icons[i], left, y + 2);
            fit(LABELS[i], left + 21, y, usable - 21, MUTED);
            if (i == 3 && !share.isEmpty()) {
                int end = width - inset - client.textRenderer.getWidth(share);
                fit(values[i], left + 21, y + 12, end - left - 25, WHITE);
                c.drawText(client.textRenderer, share, end, y + 12, GOLD, false);
            } else {
                value(values[i], left + 21, y + 12, usable - 21, row >= 30 ? 1.5f : 1f, WHITE);
            }
        }
    }

    private void fit(String text, int x, int y, int room, int color) {
        MmmUi.drawTextWithin(screen.context, client.textRenderer, text, x, y, room, color, false);
    }

    private void value(String text, int x, int y, int room, float max, int color) {
        float scale = Math.min(max, room / (float)Math.max(1, client.textRenderer.getWidth(text)));
        FlightTexture.scaled(screen.context, text, x, y, scale, color);
    }

    private void drawFrame(int height) {
        double scale = Math.min(480.0 / viewport, 270.0 / height);
        int w = Math.max(1, (int)Math.round(viewport * scale));
        int h = Math.max(1, (int)Math.round(height * scale));
        boolean resize = texture == null || frameWidth != w || frameHeight != h;
        if (resize) {
            releaseFrame();
            frameWidth = w;
            frameHeight = h;
            pixels = new int[w * h];
            texture = FlightTexture.create(w, h);
            client.getTextureManager().registerTexture(FRAME, texture);
        }
        if (resize || player.needsFrame()) {
            player.draw(pixels, w, h);
            NativeImage image = texture.getImage();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) FlightTexture.write(image, x, y, pixels[y * w + x]);
            }
            texture.upload();
            sound(player.cue());
            controls();
        }
        FlightTexture.draw(screen.context, FRAME, 0, 0, viewport, height);
    }

    private static String blockId(String state) {
        int bracket = state.indexOf('[');
        return bracket < 0 ? state : state.substring(0, bracket);
    }

    private static int[] blockPixels(String state) {
        Identifier block = Identifier.tryParse(blockId(state));
        if (block == null) return null;
        String path = switch (block.getPath()) {
            case "grass_block" -> "grass_block_top";
            case "water", "lava" -> block.getPath() + "_still";
            default -> block.getPath();
        };
        Identifier file = Identifier.tryParse(block.getNamespace() + ":textures/block/" + path + ".png");
        try (var input = FlightTexture.open(file); var image = NativeImage.read(input)) {
            int[] result = new int[256];
            int size = Math.min(image.getWidth(), image.getHeight());
            int tint = path.equals("grass_block_top") ? 0x91bd59 : path.endsWith("_leaves") ? 0x77ab2f
                    : path.equals("water_still") ? 0x3f76e4 : 0xffffff;
            for (int i = 0; i < result.length; i++) {
                int pixel = FlightTexture.read(image, (i & 15) * size / 16, (i >> 4) * size / 16);
                int r = (pixel >> 16 & 255) * (tint >> 16) / 255;
                int g = (pixel >> 8 & 255) * (tint >> 8 & 255) / 255;
                int b = (pixel & 255) * (tint & 255) / 255;
                result[i] = (pixel & 0xff000000) | r << 16 | g << 8 | b;
            }
            return result;
        } catch (IOException | RuntimeException missing) {
            return null;
        }
    }

    private void sound(int cue) {
        if (cue < 0) return;
        var event = cue == 5 ? SummaryScreen.resolveBlock(blockId(player.material())).getDefaultState().getSoundGroup().getBreakSound()
                : cue == 4 ? SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME : SoundEvents.BLOCK_AMETHYST_BLOCK_HIT;
        var manager = client.getSoundManager();
        sounds.removeIf(instance -> !manager.isPlaying(instance));
        var instance = PositionedSoundInstance.master(event, cue == 5 ? .96f : .82f + cue * .12f, .42f);
        manager.play(instance);
        sounds.add(instance);
    }

    private void stopSounds() {
        for (var instance : sounds) client.getSoundManager().stop(instance);
        sounds.clear();
    }

    private void releaseFrame() {
        if (texture != null) {
            FlightTexture.release(FRAME, texture);
            texture = null;
            pixels = null;
        }
    }

    @Override public void close() {
        stopSounds();
        releaseFrame();
    }
}
