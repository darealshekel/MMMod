package com.mmm.flight;

import com.mmm.storage.SessionData;
import com.mmm.ui.MmmUi;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import static java.lang.Math.*;

public final class SessionFlight implements AutoCloseable {
    private static final int WHITE = 0xfffaf7f4, MUTED = 0xffbbb9c6, GOLD = 0xffffb54d;
    private FlightTimeline timeline;
    private final FlightLog log;
    private final List<String> dimensions;
    private final String world;
    private final SessionData session;
    private final TextRenderer font = MinecraftClient.getInstance().textRenderer;
    private final ItemStack[] icons;
    private final String[] labels = {"Blocks / hour", "Session IGT", "Elapsed time", "Most mined block"};
    private final String share;
    private final String[] values;
    private FlightMesh mesh;
    private int index, cue = -1;
    private final List<PositionedSoundInstance> activeSounds = new ArrayList<>();
    private FlightTimeline.Frame lastShot;
    private float nextBreak;
    private int soundedStep;
    private int viewport;
    private float yaw, pitch, zoom;
    private long start;
    private boolean skip, before, failed;
    private ButtonWidget play, compare, terrain;
    private boolean cutaway;

    public SessionFlight(FlightLog log, SessionData session, String world,
                         ItemStack topIcon, String topName, String share) {
        this.log = log;
        this.world = world;
        this.session = session;
        this.share = share;
        icons = new ItemStack[]{new ItemStack(Items.DIAMOND_PICKAXE), new ItemStack(Items.CLOCK),
                new ItemStack(Items.COMPASS), topIcon};
        dimensions = new ArrayList<>(log.regions.keySet());
        index = dimensions.indexOf(log.lastDimension);
        values = new String[]{number(session.getAverageBlocksPerHour()), clock(session.getActiveDurationMs()),
                clock(session.getWallDurationMs()), topName};
        replay();
    }

    public List<ButtonWidget> buttons(int width, int height, Runnable details, Runnable done) {
        int panel = clamp(width / 3, 132, 250);
        viewport = width - panel;
        int right = viewport + 10, y = height - 29;
        int size = (panel - 24) / 2;
        List<ButtonWidget> controls = new ArrayList<>();
        int detailWidth = max(69, size);
        controls.add(button("Full details", right, y, detailWidth, details));
        controls.add(button("Done", right + detailWidth + 4, y, 2*size-detailWidth, done));
        play = button("Skip", 10, y, 56, () -> { if (finished()) replay(); else finish(); });
        controls.add(play);
        compare = button(before ? "After" : "Before", 70, y, 74, () -> {
            finish();
            before = !before;
            compare.setMessage(Text.literal(before ? "After" : "Before"));
        });
        controls.add(compare);
        terrain = button("Cutaway", viewport-91, viewport<210 ? 21 : 8, 81, () -> {
            if (mesh == null) return;
            cutaway = !mesh.cutaway;
            close();
        });
        terrain.visible = false;
        controls.add(terrain);
        if (dimensions.size() > 1) {
            boolean compact = viewport < 234;
            controls.add(button(compact ? "World" : "Dimension", compact ? 54 : 70, y, compact ? 47 : 76, () -> {
                close();
                index = (index + 1) % dimensions.size();
                cutaway = false;
                replay();
            }));
            if (compact) play.setWidth(40);
            compare.setX(compact ? 105 : 150);
        }
        return controls;
    }

    private static ButtonWidget button(String text, int x, int y, int w, Runnable action) {
        return ButtonWidget.builder(Text.literal(text), b -> action.run()).dimensions(x,y,w,19).build();
    }

    private void replay() {
        stopSounds();
        lastShot = null;
        soundedStep = -1;
        nextBreak = 0;
        int steps = log.empty() ? 0 : log.regions.get(dimensions.get(index)).steps;
        timeline = new FlightTimeline(steps);
        failed = false;
        start = 0;
        cue = -1;
        skip = false;
        before = false;
        if (play != null) play.setMessage(Text.literal("Skip"));
        if (compare != null) compare.setMessage(Text.literal("Before"));
        yaw = -.34f;
        pitch = .15f;
        zoom = 1;
    }

    private float seconds() { return skip ? timeline.end : start == 0 ? 0 : min(timeline.end,(System.nanoTime() - start) * 1e-9f); }
    private boolean finished() { return seconds() >= timeline.end; }
    public void finish() {
        stopSounds();
        skip = true;
        cue = 6;
    }

    public boolean drag(double x, double dx, double dy) {
        if (x >= viewport) return false;
        finish();
        yaw += (float)dx * .012f;
        pitch = clamp(pitch + (float)dy * .01f, -.76f, .65f);
        return true;
    }

    public void zoom(double delta) {
        finish();
        zoom = clamp(zoom * (float)pow(1.18, delta), .65f, 12f);
    }

    private static float ease(float amount) {
        float t = clamp(amount, 0f, 1f);
        return t*t*(3f-2f*t);
    }

    private static String number(long n) { return String.format(Locale.US, "%,d", n); }
    private static String clock(long ms) {
        long s = ms/1000;
        return String.format(Locale.ROOT, "%02d:%02d:%02d", s/3600, s/60%60, s%60);
    }

    private void sound(SoundEvent event, float pitch, float volume) {
        var manager = MinecraftClient.getInstance().getSoundManager();
        activeSounds.removeIf(instance -> !manager.isPlaying(instance));
        var instance = PositionedSoundInstance.ui(event, pitch, volume);
        manager.play(instance);
        activeSounds.add(instance);
    }

    private void stopSounds() {
        if (activeSounds.isEmpty()) return;
        var manager = MinecraftClient.getInstance().getSoundManager();
        for (var instance : activeSounds) manager.stop(instance);
        activeSounds.clear();
    }

    // Sample the break at the playhead. Never queue missed sounds after a slow frame.
    private void flightSounds(float t, FlightTimeline.Frame shot, FlightLog.Region region) {
        if (skip || mesh == null || region.steps == 0 || t >= timeline.end) return;
        if (shot.wide() && (lastShot == null || !lastShot.wide())) {
            soundedStep = -1;
            nextBreak = 0;
        } else if (shot.wide() && lastShot.progress() < 1 && shot.progress() == 1) {
            sound(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.18f, .62f);
        }
        lastShot = shot;
        if (shot.elapsed() < 0 || t < nextBreak) return;
        int step = (int)((region.steps-1)*shot.progress());
        if (step == soundedStep) return;
        soundedStep = step;
        var event = mesh.world.breakSound(step);
        if (event != null) {
            float variation = (step*37 % 19)/100f;
            sound(event, .96f+variation-.18f*shot.dive(), shot.wide() ? .32f : .48f);
        }
        nextBreak = t + (shot.wide() ? .36f : .19f + .11f*shot.dive()) + (step % 7)*.014f;
    }

    private void sounds(float t) {
        if (t < 2.58f) return;
        int beat = min(6, 2 + (int)((t - 2.58f) / .55f));
        if (beat <= cue) return;
        cue = beat;
        if (beat == 2) {
            sound(SoundEvents.BLOCK_DEEPSLATE_BREAK, .85f, .55f);
            sound(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, .84f, .5f);
        } else {
            sound(SoundEvents.BLOCK_STONE_BUTTON_CLICK_ON, 1.06f, .34f);
            sound(SoundEvents.BLOCK_AMETHYST_BLOCK_HIT, .82f + beat*.12f, .48f);
            if (beat == 6) sound(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, .85f, .35f);
        }
    }

    public void render(DrawContext c, int width, int height) {
        String id = log.empty() ? "" : dimensions.get(index);
        FlightLog.Region region = log.regions.get(id);
        if (mesh == null && region != null && !failed) {
            try { mesh = new FlightMesh(log, region, cutaway); }
            catch (RuntimeException error) {
                failed = true;
                com.mmm.MMM.LOGGER.warn("[MMM] Could not build flight mesh", error);
            }
        }
        if (mesh == null) finish();
        if (start == 0) start = System.nanoTime();
        float t = seconds();
        sounds(t);
        if (finished() != play.getMessage().getString().equals("Replay"))
            play.setMessage(Text.literal(finished() ? "Replay" : "Skip"));
        var frame = timeline.frame(t,before);
        flightSounds(t,frame,region);
        c.fillGradient(0,0,width,height,0xff0c0b11,0xff21141a);
        int edge = width - (int)((width-viewport) * ease((t-1.4f)/.96f));
        c.enableScissor(0,0,edge,height);
        try {
            if (mesh != null) mesh.render(c, edge, viewport, height, frame, yaw, pitch, zoom);
            else c.drawCenteredTextWithShadow(font, Text.literal(failed ? "Replay unavailable" : session.totalBlocks == 0
                    ? "No blocks mined yet" : "No recording for this session"), viewport/2, height/2, MUTED);
            c.fillGradient(0,0,edge,55,0xf5000000,0);
            c.fillGradient(0,height-74,edge,height,0,0xf5000000);
            c.drawText(font, "MMM", 11, 11, 0xffff4848, true);
            c.drawText(font, " / Session summary", 11+font.getWidth("MMM"), 11, WHITE, true);
            c.drawText(font, MmmUi.truncate(font, world, viewport-107), 11, 25, MUTED, true);
            if (mesh != null && t >= FlightTimeline.REVEAL) {
                String dim = id.substring(id.indexOf(':')+1).replace('_',' ');
                String caption = dim.substring(0,1).toUpperCase(Locale.ROOT)+dim.substring(1);
                if (finished()) caption += before ? " / Before" : " / After";
                else if (frame.wide()) caption += frame.elapsed() < 0 ? " / Before" : " / Timelapse";
                else if (frame.duration() > 0) caption += " / Flyover";
                if (mesh.cutaway) caption += " / Cutaway";
                if (log.partial()) caption += " (partial)";
                c.drawText(font, MmmUi.truncate(font, caption, viewport-22), 11,height-57,MUTED,true);
                boolean playing = !finished() && frame.progress() < 1;
                int shown = !playing ? region.count : frame.elapsed() < 0 ? 0
                        : 1+(int)((region.steps-1)*frame.progress());
                String label = playing ? number(shown)+" / "+number(region.steps)+" mined"
                        : number(shown)+(shown==1 ? " mined position" : " mined positions");
                if (frame.wide()) {
                    int bar = edge-22;
                    c.fill(11,height-65,11+bar,height-63,0x99281e18);
                    c.fill(11,height-65,11+round(frame.progress()*bar),height-63,GOLD);
                    if (frame.wipe() < 1) {
                        int boundary = round(edge*frame.wipe());
                        c.fill(boundary,35,boundary+1,height-70,0xbfffdb8b);
                    }
                }
                c.fill(11,height-44,17,height-38,playing ? 0xffffedbd : before ? MUTED : GOLD);
                c.drawText(font, MmmUi.truncate(font,label,viewport-26),22,height-45,WHITE,true);
            }
        } finally { c.disableScissor(); }
        play.visible = mesh != null;
        terrain.visible = mesh != null && finished();
        if (terrain.visible) {
            String action = mesh.cutaway ? "Full terrain" : "Cutaway";
            if (!terrain.getMessage().getString().equals(action)) terrain.setMessage(Text.literal(action));
        }
        compare.visible = mesh != null && finished() && compare.getX()+compare.getWidth() < viewport;
        if (edge > viewport) return;
        c.fill(viewport,0,width,height,0xff100e13);
        int panel = width - viewport, inset = panel >= 180 ? 18 : 10;
        int left = viewport + inset, usable = panel - 2 * inset;
        int row = clamp((height-102)/4, 24, 42);
        int top = max(11,(height-39-4*row-51)/2);
        c.fill(left,top,left+15,top+2,0xffe00000);
        c.drawText(font,"Blocks mined",left,top+9,MUTED,false);
        float reveal = ease((t-2.58f)/.54f);
        if (reveal > 0) {
            String total = number(session.totalBlocks);
            float scale = min(2.6f, (float)usable/font.getWidth(total));
            drawValue(c, reveal == 1 ? total : number(round(session.totalBlocks*(double)reveal)), left,
                    top+23+(int)(6*(1-reveal)), scale, GOLD);
        }
        for (int i=0; i<labels.length; i++) {
            float phase = ease((t-3.13f-.55f*i)/.33f);
            if (phase == 0) continue;
            int y = top+51+row*i;
            int x = left+(int)(14*(1-phase));
            c.enableScissor(viewport,y,width,y+round(phase*row));
            try {
                c.drawItem(icons[i], x,y+2);
                c.drawText(font,labels[i],x+22,y,MUTED,false);
                String value = values[i];
                int available = usable-22;
                if (i == labels.length-1 && !share.isEmpty()) {
                    int gap = font.getWidth("  ");
                    float size = min(row>=30 ? 1.5f : 1f, max(1f,
                            (float)available/(font.getWidth(value)+gap+font.getWidth(share))));
                    int nameWidth = (int)(available/size)-gap-font.getWidth(share);
                    value = MmmUi.truncate(font,value,nameWidth);
                    drawValue(c,value,x+22,y+12,size,WHITE);
                    drawValue(c,share,x+22+round((font.getWidth(value)+gap)*size),y+12,size,GOLD);
                } else {
                    drawValue(c,value,x+22,y+12,min(row>=30 ? 1.5f : 1f, (float)available/font.getWidth(value)),WHITE);
                }
            } finally { c.disableScissor(); }
        }
    }

    private void drawValue(DrawContext c, String value, int x, int y, float scale, int color) {
        c.getMatrices().pushMatrix();
        c.getMatrices().translate(x,y);
        c.getMatrices().scale(scale,scale);
        c.drawText(font,value,0,0,color,false);
        c.getMatrices().popMatrix();
    }

    @Override public void close() {
        stopSounds();
        if (mesh != null) mesh.close();
        mesh = null;
    }
}
