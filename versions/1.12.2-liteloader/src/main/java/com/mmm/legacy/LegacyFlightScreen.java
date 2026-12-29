package com.mmm.legacy;

import com.mmm.flight.FlightLog;
import com.mmm.flight.FlightPlayback;
import com.mmm.flight.FlightRecorder;
import com.mmm.storage.SessionData;
import com.mmm.storage.WorldSessionContext;
import com.mmm.tracker.MiningStats;
import com.mmm.util.MmmLog;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.render.platform.GlStateManager;
import net.minecraft.client.render.texture.DynamicTexture;
import net.minecraft.client.render.texture.TextureAtlasSprite;
import net.minecraft.client.sound.instance.SimpleSoundInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import static com.mmm.ui.BoardEditorStyle.*;

public final class LegacyFlightScreen extends LegacyScreen {
    private static final int GOLD = 0xffffb54d;
    private static final String[] LABELS = {"Blocks / hour", "Session IGT", "Elapsed time", "Most mined block"};
    private final SessionData session;
    private final String world;
    private final List<SimpleSoundInstance> sounds = new ArrayList<>();
    private final LegacyDrawContext context = new LegacyDrawContext();
    private final String total, share;
    private final String[] values;
    private final ItemStack[] icons;
    private FlightPlayback flight;
    private DynamicTexture texture;
    private ButtonWidget play, compare, terrain;
    private int viewport, frameWidth, frameHeight, lastX, lastY;
    private boolean dragging, partial;
    private String error;

    public LegacyFlightScreen(Screen parent, SessionData session) {
        this(parent, session, WorldSessionContext.getCurrentWorldName());
    }

    public LegacyFlightScreen(Screen parent, SessionData session, String world) {
        super(parent, "Session Summary");
        this.session = session;
        this.world = world == null ? "World" : world;
        var top = MiningStats.getSortedBreakdown(session).entrySet().stream().findFirst().orElse(null);
        boolean known = top != null && top.getValue() > 0 && session.totalBlocks > 0;
        total = String.format(Locale.US, "%,d", session.totalBlocks);
        share = known ? String.format(Locale.ROOT, "%.1f%%", top.getValue() * 100.0 / session.totalBlocks) : "";
        values = new String[]{String.format(Locale.US, "%,d", session.getAverageBlocksPerHour()),
                session.getDurationString(), session.getWallDurationString(),
                known ? LegacyBlockItems.name(top.getKey()) : "Not recorded"};
        icons = new ItemStack[]{new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.CLOCK),
                new ItemStack(Items.COMPASS), known ? LegacyBlockItems.icon(top.getKey()) : ItemStack.EMPTY};
    }

    @Override public void init() {
        super.init();
        buttons.clear();
        dragging = false;
        int panel = Math.min(250, Math.max(136, width / 3));
        viewport = width - panel;
        int bottom = height - 28;
        button(1, viewport + 8, bottom, panel - 64, "Full details");
        button(900, width - 52, bottom, 44, "Done");
        if (error != null) return;
        try {
            initPlayback(bottom);
        } catch (RuntimeException failure) {
            replayFailed(failure);
        }
    }

    private void initPlayback(int bottom) {
        if (flight == null) {
            FlightLog log = FlightRecorder.preview(session);
            if (log.empty()) {
                error = session.totalBlocks == 0 ? "No blocks mined yet" : "No recording for this session";
                return;
            }
            partial = log.partial();
            flight = new FlightPlayback(log, this::pixels);
        }
        double scale = Math.min(480.0 / viewport, 270.0 / height);
        int w = Math.max(1, (int) Math.round(viewport * scale));
        int h = Math.max(1, (int) Math.round(height * scale));
        if (texture == null || w != frameWidth || h != frameHeight) {
            if (texture != null) texture.clearGlId();
            frameWidth = w;
            frameHeight = h;
            texture = new DynamicTexture(w, h);
            if (flight.finished()) flight.skip();
        }
        play = button(2, 8, bottom, 48, "Skip");
        compare = button(3, 60, bottom, 48, "Before");
        terrain = button(4, 112, bottom, Math.min(80, viewport - 120), "Cutaway");
        if (flight.multipleDimensions()) button(5, viewport - 74, 8, 66, "Dimension");
        controls();
    }

    private void replayFailed(RuntimeException failure) {
        MmmLog.LOGGER.warn("[MMM] Could not render session replay", failure);
        stopSounds();
        flight = null;
        error = "Replay unavailable";
        buttons.removeIf(b -> b.id >= 2 && b.id <= 5);
    }

    private void controls() {
        play.message = flight.finished() ? "Replay" : "Skip";
        compare.visible = terrain.visible = flight.finished();
        compare.message = flight.before() ? "After" : "Before";
        terrain.message = flight.cutaway() ? "Full terrain" : "Cutaway";
    }

    @Override public void render(int x, int y, float delta) {
        fill(0, 0, width, height, 0xff100e13);
        if (flight != null) {
            try {
                if (flight.needsFrame()) {
                    flight.draw(texture.getPixels(), frameWidth, frameHeight);
                    texture.upload();
                    sound(flight.cue());
                    controls();
                }
                GlStateManager.color4f(1, 1, 1, 1);
                GlStateManager.bindTexture(texture.getGlId());
                drawTexture(0, 0, 0f, 0f, frameWidth, frameHeight, viewport, height, frameWidth, frameHeight);
            } catch (RuntimeException failure) {
                replayFailed(failure);
            }
        }
        fill(0, 0, viewport, 36, 0xb0100e13);
        fill(0, height - 52, viewport, height, 0xc0100e13);
        int room = viewport - (flight != null && flight.multipleDimensions() ? 82 : 16);
        fit("MMM / " + title, 8, 8, room, TEXT);
        fit(world, 8, 20, room, MUTED);
        if (flight == null) fit(error, 8, height / 2, viewport - 16, MUTED);
        else {
            String id = flight.dimension();
            String dimension = id.substring(id.indexOf(':') + 1).replace('_', ' ');
            String phase = !flight.finished() ? "Flyover" : flight.before() ? "Before" : "After";
            fit(dimension + " / " + phase + (flight.cutaway() ? " / Cutaway" : "") + (partial ? " (partial)" : ""),
                    8, height - 46, viewport - 16, TEXT);
            fill(8, height - 35, viewport - 8, height - 33, LINE);
            fill(8, height - 35, 8 + Math.round((viewport - 16) * flight.progress()), height - 33, GOLD);
        }
        stats(flight == null ? 4 : flight.visibleStats());
        super.render(x, y, delta);
    }

    private void stats(int visible) {
        int row = Math.min(42, (height - 96) / 4);
        int x = viewport + 10, y = (height - 4 * row - 90) / 2, room = width - x - 10;
        fill(x, y, x + 16, y + 2, ROSE);
        text("Blocks mined", x, y + 8, MUTED);
        float scale = Math.min(2.5f, (float) room / textRenderer.getWidth(total));
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translatef(x, y + 21, 0);
            GlStateManager.scalef(scale, scale, 1);
            text(total, 0, 0, GOLD);
        } finally { GlStateManager.popMatrix(); }
        for (int i = 0; i < visible; i++) {
            int top = y + 51 + i * row;
            if (!icons[i].isEmpty()) context.drawItem(icons[i], x, top + 2);
            fit(LABELS[i], x + 21, top, room - 21, MUTED);
            fit(values[i], x + 21, top + 11, room - 21, TEXT);
            if (i == 3 && !share.isEmpty()) text(share, x + 21, top + 22, GOLD);
        }
    }

    private static String blockId(String state) {
        int bracket = state.indexOf('[');
        return bracket < 0 ? state : state.substring(0, bracket);
    }

    // Use the stitched resource-pack sprite, including the correct metadata variant.
    private int[] pixels(String material) {
        String id = blockId(material);
        BlockState state = LegacyBlockItems.state(id);
        if (state == null) return null;
        var atlas = minecraft.getBlocksAtlas();
        TextureAtlasSprite sprite = switch (id) {
            case "minecraft:grass_block" -> atlas.getSprite("minecraft:blocks/grass_top");
            case "minecraft:water", "minecraft:flowing_water" -> atlas.getSprite("minecraft:blocks/water_still");
            case "minecraft:lava", "minecraft:flowing_lava" -> atlas.getSprite("minecraft:blocks/lava_still");
            default -> minecraft.getBlockRenderDispatcher().getModel(state).getParticleIcon();
        };
        if (sprite == null || sprite == atlas.getMissingSprite() || sprite.getFrameCount() == 0) return null;
        int[][] frame = sprite.getFrame(0);
        int w = sprite.getWidth(), h = sprite.getHeight();
        if (frame == null || frame.length == 0 || frame[0] == null || w < 1 || h < 1 || frame[0].length < w * h)
            return null;
        int tint = id.equals("minecraft:grass_block") || id.endsWith("_leaves")
                ? minecraft.getBlockColors().get(state, null, null, 0) : -1;
        int[] pixels = new int[256];
        for (int i = 0; i < pixels.length; i++) {
            int pixel = frame[0][((i >> 4) * h / 16) * w + (i & 15) * w / 16];
            if (tint != -1) {
                int red = (pixel >> 16 & 255) * (tint >> 16 & 255) / 255;
                int green = (pixel >> 8 & 255) * (tint >> 8 & 255) / 255;
                int blue = (pixel & 255) * (tint & 255) / 255;
                pixel = (pixel & 0xff000000) | red << 16 | green << 8 | blue;
            }
            pixels[i] = pixel;
        }
        return pixels;
    }

    private void sound(int cue) {
        if (cue < 0) return;
        SoundEvent event;
        float pitch;
        if (cue == 5) {
            BlockState state = LegacyBlockItems.state(blockId(flight.material()));
            event = state == null ? SoundEvents.BLOCK_STONE_BREAK : state.getBlock().getSounds().getBreakSound();
            pitch = .96f;
        } else if (cue == 4) {
            event = SoundEvents.BLOCK_NOTE_CHIME;
            pitch = 1.28f;
        } else {
            event = SoundEvents.BLOCK_NOTE_PLING;
            pitch = .82f + cue * .12f;
        }
        var manager = minecraft.getSoundManager();
        sounds.removeIf(instance -> !manager.isPlaying(instance));
        var instance = SimpleSoundInstance.of(event, pitch, cue == 5 ? .38f : .48f);
        manager.play(instance);
        sounds.add(instance);
    }

    private void stopSounds() {
        for (var instance : sounds) minecraft.getSoundManager().stop(instance);
        sounds.clear();
    }

    @Override protected void buttonClicked(ButtonWidget button) {
        stopSounds();
        if (button.id == 1) {
            boolean live = MiningStats.isSessionActive() && session == MiningStats.getCurrentSession();
            minecraft.openScreen(new LegacySessionScreen(parent, live ? null : session, world));
        } else if (button.id == 2) {
            if (flight.finished()) flight.replay();
            else flight.skip();
        } else if (button.id == 3) flight.toggleBefore();
        else if (button.id == 4) flight.toggleCutaway();
        else if (button.id == 5) flight.nextDimension();
        else super.buttonClicked(button);
    }

    @Override protected void mouseClicked(int x, int y, int button) {
        dragging = flight != null && button == 0 && x < viewport && y >= 36 && y < height - 52;
        lastX = x;
        lastY = y;
        super.mouseClicked(x, y, button);
    }

    @Override protected void mouseDragged(int x, int y, int button, long elapsed) {
        if (!dragging || flight == null || button != 0) return;
        if (!flight.finished()) { stopSounds(); flight.skip(); }
        flight.drag(x - lastX, y - lastY);
        lastX = x;
        lastY = y;
    }

    @Override protected void mouseReleased(int x, int y, int button) {
        dragging = false;
        super.mouseReleased(x, y, button);
    }

    @Override public void handleMouse() {
        super.handleMouse();
        int wheel = Mouse.getEventDWheel();
        if (flight != null && wheel != 0) {
            if (!flight.finished()) { stopSounds(); flight.skip(); }
            flight.zoom(Integer.signum(wheel));
        }
    }

    @Override protected void keyPressed(char character, int key) {
        if (key == Keyboard.KEY_SPACE && flight != null && !Keyboard.isRepeatEvent()) buttonClicked(play);
        else super.keyPressed(character, key);
    }

    @Override public void removed() {
        stopSounds();
        if (texture != null) {
            texture.clearGlId();
            texture = null;
        }
        super.removed();
    }
}
