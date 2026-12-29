package com.mmm.hud;

import com.mmm.MMM;
import com.mmm.flight.FlightLog;
import com.mmm.flight.FlightPlayback;
import com.mmm.storage.SessionData;
import com.mmm.ui.BoardItemIcon;
import com.mmm.ui.GameUi;
import com.mmm.ui.MmmUi;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Items;

final class FlightView implements AutoCloseable {
    private static final int WHITE = 0xfffaf7f4, MUTED = 0xffbbb9c6, GOLD = 0xffffb54d;
    private static final String[] LABELS = {"Blocks / hour", "Session IGT", "Elapsed time", "Most mined block"};
    private final Minecraft client = Minecraft.getInstance();
    private final Font font = client.font;
    private final String world, total, share;
    private final String[] values;
    private final BoardItemIcon[] icons;
    private final boolean partial;
    private final List<SimpleSoundInstance> sounds = new ArrayList<>();
    private FlightPlayback playback;
    private FlightPlatform texture;
    private int[] frame;
    private int viewport, frameWidth, frameHeight;
    private Button play, compare, terrain, dimension;
    private String error;

    FlightView(FlightLog log, SessionData session, String world, BoardItemIcon topIcon, String topName, String share) {
        this.world = world;
        this.share = share;
        total = String.format(Locale.US, "%,d", session.totalBlocks);
        icons = new BoardItemIcon[]{new BoardItemIcon(Items.DIAMOND_PICKAXE), new BoardItemIcon(Items.CLOCK),
                new BoardItemIcon(Items.COMPASS), topIcon};
        values = new String[]{String.format(Locale.US, "%,d", session.getAverageBlocksPerHour()),
                session.getDurationString(), session.getWallDurationString(), topName};
        partial = log.partial();
        if (log.empty()) error = session.totalBlocks == 0 ? "No blocks mined yet" : "No recording for this session";
        else playback = new FlightPlayback(log, this::pixels);
    }

    List<Button> buttons(int width, int height, Runnable details, Runnable done) {
        int panel = Math.clamp(width / 3, 132, 250);
        viewport = width - panel;
        int y = height - 29;
        int detailWidth = Math.max(70, (panel - 24) / 2);
        List<Button> buttons = new ArrayList<>();
        buttons.add(button("Full details", viewport + 10, y, detailWidth, details));
        buttons.add(button("Done", viewport + 14 + detailWidth, y, panel - 24 - detailWidth, done));
        if (playback == null) return buttons;

        boolean multi = playback.multipleDimensions();
        int size = Math.min(76, (viewport - 20 - (multi ? 8 : 4)) / (multi ? 3 : 2));
        play = button("Skip", 10, y, size, this::togglePlay);
        buttons.add(play);
        if (multi) {
            dimension = button(size < 65 ? "World" : "Dimension", 14 + size, y, size, () -> {
                stopSounds();
                playback.nextDimension();
                updateControls();
            });
            buttons.add(dimension);
        }
        compare = button("Before", 10 + (size + 4) * (multi ? 2 : 1), y, size, () -> {
            stopSounds();
            playback.toggleBefore();
            updateControls();
        });
        terrain = button("Cutaway", viewport - 91, viewport < 210 ? 21 : 8, 81, () -> {
            playback.toggleCutaway();
            updateControls();
        });
        buttons.add(compare);
        buttons.add(terrain);
        updateControls();
        return buttons;
    }

    private static Button button(String name, int x, int y, int width, Runnable action) {
        return Button.builder(Component.literal(name), b -> action.run()).bounds(x, y, width, 19).build();
    }

    private void updateControls() {
        boolean finished = playback != null && playback.finished();
        GameUi.show(play, playback != null);
        if (dimension != null) GameUi.show(dimension, playback != null);
        GameUi.show(compare, finished);
        GameUi.show(terrain, finished);
        play.setMessage(Component.literal(finished ? "Replay" : "Skip"));
        if (finished) {
            compare.setMessage(Component.literal(playback.before() ? "After" : "Before"));
            terrain.setMessage(Component.literal(playback.cutaway() ? "Full terrain" : "Cutaway"));
        }
    }

    private void togglePlay() {
        stopSounds();
        if (playback.finished()) playback.replay();
        else playback.skip();
        updateControls();
    }

    void finish() {
        stopSounds();
        if (playback != null) playback.skip();
    }

    boolean drag(double x, double dx, double dy) {
        if (playback == null || x >= viewport) return false;
        if (!playback.finished()) togglePlay();
        playback.drag(dx, dy);
        return true;
    }

    void zoom(double delta) {
        if (playback == null || delta == 0) return;
        if (!playback.finished()) togglePlay();
        playback.zoom(delta);
    }

    private void drawFrame(GuiGraphicsExtractor c, int height) {
        double scale = Math.min(480.0 / viewport, 270.0 / height);
        int w = Math.max(1, (int) Math.round(viewport * scale));
        int h = Math.max(1, (int) Math.round(height * scale));
        boolean resized = texture == null || w != frameWidth || h != frameHeight;
        if (resized) {
            if (texture != null) texture.close();
            texture = new FlightPlatform(w, h);
            frameWidth = w;
            frameHeight = h;
            frame = new int[w * h];
        }
        if (resized || playback.needsFrame()) {
            boolean finished = playback.finished();
            playback.draw(frame, w, h);
            NativeImage image = texture.pixels();
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) image.setPixel(x, y, frame[y * w + x]);
            }
            texture.upload();
            sound(playback.cue());
            if (finished != playback.finished()) updateControls();
        }
        texture.blit(c, 0, 0, viewport, height);
    }

    void render(GuiGraphicsExtractor c, int width, int height) {
        c.fillGradient(0, 0, width, height, 0xff0c0b11, 0xff21141a);
        if (playback != null) {
            try {
                drawFrame(c, height);
            } catch (RuntimeException failure) {
                MMM.LOGGER.warn("[MMM] Could not render session replay", failure);
                close();
                playback = null;
                error = "Replay unavailable";
                updateControls();
            }
        }
        c.fillGradient(0, 0, viewport, 55, 0xf5000000, 0);
        c.fillGradient(0, height - 74, viewport, height, 0, 0xf5000000);
        boolean cutawayButton = playback != null && playback.finished();
        int room = viewport - (cutawayButton ? 107 : 20);
        c.text(font, "MMM", 10, 10, 0xffff4848, true);
        int prefix = font.width("MMM");
        fit(c, " / Session summary", 10 + prefix, 10,
                (viewport < 210 ? viewport - 20 : room) - prefix, WHITE);
        fit(c, world, 10, 25, room, MUTED);
        if (playback == null) {
            fit(c, error, 10, height / 2, viewport - 20, MUTED);
        } else {
            String id = playback.dimension();
            String name = id.substring(id.indexOf(':') + 1).replace('_', ' ');
            String phase = !playback.finished() ? "Flyover" : playback.before() ? "Before" : "After";
            fit(c, name + " / " + phase + (playback.cutaway() ? " / Cutaway" : "") + (partial ? " (partial)" : ""),
                    10, height - 54, viewport - 20, WHITE);
            c.fill(10, height - 40, viewport - 10, height - 38, 0xff55474b);
            c.fill(10, height - 40, 10 + Math.round((viewport - 20) * playback.progress()), height - 38, GOLD);
        }
        drawStats(c, width, height);
    }

    private void fit(GuiGraphicsExtractor c, String value, int x, int y, int room, int color) {
        MmmUi.drawTextWithin(c, font, value, x, y, room, color, false);
    }

    private void drawStats(GuiGraphicsExtractor c, int width, int height) {
        c.fill(viewport, 0, width, height, 0xff100e13);
        int inset = width - viewport >= 180 ? 18 : 10;
        int left = viewport + inset, usable = width - left - inset;
        int row = Math.clamp((height - 100) / 4, 24, 42);
        int top = Math.max(6, (height - 95 - 4 * row) / 2);
        c.fill(left, top, left + 15, top + 2, 0xffe00000);
        c.text(font, "Blocks mined", left, top + 9, MUTED, false);
        float scale = Math.min(2.6f, (float) usable / font.width(total));
        c.pose().pushMatrix();
        c.pose().translate(left, top + 23);
        c.pose().scale(scale, scale);
        c.text(font, total, 0, 0, GOLD, false);
        c.pose().popMatrix();
        int visible = playback == null ? LABELS.length : playback.visibleStats();
        for (int i = 0; i < visible; i++) {
            int y = top + 51 + row * i;
            if (icons[i] != null) icons[i].draw(c, left, y + 2);
            fit(c, LABELS[i], left + 22, y, usable - 22, MUTED);
            fit(c, values[i], left + 22, y + 11, usable - 22, WHITE);
            if (i == 3) fit(c, share, left + 22, y + 22, usable - 22, GOLD);
        }
    }

    private static Identifier blockId(String state) {
        int properties = state.indexOf('[');
        return Identifier.tryParse(properties < 0 ? state : state.substring(0, properties));
    }

    // The block atlas may no longer have a world behind it after disconnect.
    private int[] pixels(String state) {
        Identifier id = blockId(state);
        if (id == null) return null;
        String path = id.getPath();
        String name = switch (path) {
            case "water", "lava" -> path + "_still";
            case "grass_block" -> "grass_block_top";
            case "snow_block" -> "snow";
            default -> path;
        };
        int tint = switch (path) {
            case "water" -> 0x3f76e4;
            case "grass_block" -> 0x91bd59;
            default -> path.endsWith("_leaves") ? 0x77ab2f : 0xffffff;
        };
        for (String suffix : new String[]{"", "_top", "_side"}) {
            var resource = Identifier.fromNamespaceAndPath(id.getNamespace(), "textures/block/" + name + suffix + ".png");
            var file = client.getResourceManager().getResource(resource);
            if (file.isEmpty()) continue;
            try (var stream = file.get().open(); NativeImage image = NativeImage.read(stream)) {
                int w = image.getWidth(), h = Math.min(image.getHeight(), w);
                int[] result = new int[256];
                for (int i = 0; i < result.length; i++) {
                    int color = image.getPixel((i & 15) * w / 16, (i >> 4) * h / 16);
                    int r = (color >> 16 & 255) * (tint >> 16) / 255;
                    int g = (color >> 8 & 255) * (tint >> 8 & 255) / 255;
                    int b = (color & 255) * (tint & 255) / 255;
                    result[i] = (color & 0xff000000) | r << 16 | g << 8 | b;
                }
                return result;
            } catch (IOException | RuntimeException invalidTexture) {
                return null;
            }
        }
        return null;
    }

    private void sound(int cue) {
        if (cue < 0) return;
        SoundEvent event;
        float pitch;
        if (cue == 5) {
            Identifier id = blockId(playback.material());
            var block = id == null ? null : BuiltInRegistries.BLOCK.getValue(id);
            if (block == null) return;
            event = FlightPlatform.impact(block.defaultBlockState());
            if (event == null) return;
            pitch = .96f;
        } else if (cue == 4) {
            event = SoundEvents.NOTE_BLOCK_CHIME.value();
            pitch = 1.28f;
        } else {
            event = SoundEvents.NOTE_BLOCK_PLING.value();
            pitch = .82f + cue * .12f;
        }
        var manager = client.getSoundManager();
        sounds.removeIf(instance -> !manager.isActive(instance));
        var instance = FlightPlatform.sound(event, pitch, cue == 5 ? .38f : .48f);
        manager.play(instance);
        sounds.add(instance);
    }

    private void stopSounds() {
        for (var instance : sounds) client.getSoundManager().stop(instance);
        sounds.clear();
    }

    @Override public void close() {
        stopSounds();
        if (texture != null) {
            texture.close();
            texture = null;
            frame = null;
        }
    }
}
