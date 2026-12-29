package com.mmm.smoke;

import com.mmm.flight.FlightRecorder;
import com.mmm.hud.SummaryScreen;
import com.mmm.tracker.MiningStats;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.util.math.BlockPos;
import java.nio.file.*;

public final class FlightSmoke {
    private int tick, phase;
    private static FlightSmoke playback;
    private static final boolean CAPTURE = Boolean.getBoolean("mmm.flightCapture");
    private int frame;
    private static final int FPS = 60;
    private int frames = 16*FPS;

    public static long replayTime() {
        return !CAPTURE || playback == null ? System.nanoTime() : playback.clockOrigin + playback.frame*1_000_000_000L/FPS;
    }

    private long clockOrigin;
    private final long[] frameTimes = new long[60*FPS*2];
    private long opened;
    public static void frameRendered() {
        FlightSmoke run = playback;
        if (run == null) return;
        if (!CAPTURE) {
            if (run.frame < run.frameTimes.length) run.frameTimes[run.frame] = System.nanoTime();
            run.frame++;
            return;
        }
        if (run.frame >= run.frames) return;
        try {
            run.shot(MinecraftClient.getInstance(), String.format(java.util.Locale.ROOT,"frame%03d",run.frame++));
        } catch (Exception ex) { throw new AssertionError(ex); }
    }
    private long start;
    private SummaryScreen screen;
    private com.mmm.ui.MmmSettingsScreen settings;
    private com.mmm.hud.SessionHistoryScreen historyScreen;
    void install() {
        ClientTickEvents.END_CLIENT_TICK.register(c -> {
            if (phase == 99) return;
            try {
                if (++tick > (CAPTURE ? 12000 : 1800)) throw new AssertionError("Timeout: " + phase);
                if (tick < 45 || c.world == null || c.player == null) return;
                long elapsed = System.currentTimeMillis() - start;
                if (CAPTURE && playback == this) elapsed = frame*1000L/FPS;
                if (phase == 0) {
                    c.options.pauseOnLostFocus = false;
                    c.options.getMaxFps().setValue(60);
                    org.lwjgl.glfw.GLFW.glfwSetWindowSize(c.getWindow().getHandle(), 1200, 720);
                    c.options.getGuiScale().setValue(2);
                    c.onResolutionChanged();
                    if (System.getProperty("mmm.flightRecording") != null) {
                        if ("stress-200k".equals(System.getProperty("mmm.flightRecording")))
                            com.mmm.flight.FlightStress.generate(c,Path.of("stress-200k"));
                        openRecording(c,Path.of(System.getProperty("mmm.flightRecording")));
                        return;
                    }
                    MiningStats.startNewSession();
                    BlockPos origin = c.player.getBlockPos();
                    var stone = Blocks.STONE.getDefaultState();
                    MiningStats.recordBlockMined(Blocks.STONE, origin.add(128,0,0), stone, false, true, true);
                    MiningStats.togglePauseSession();
                    MiningStats.recordBlockMined(Blocks.STONE, origin.add(256,0,0), stone, false, true, false);
                    MiningStats.togglePauseSession();
                    if (!FlightRecorder.preview(MiningStats.getCurrentSession()).empty())
                        throw new AssertionError("Excluded position recorded");
                    int count = 0;
                    // A spiral changes direction on every corner. A spatial wipe cannot mimic it.
                    int x=0,z=0,dx=0,dz=-1;
                    for (int step=0;step<23*23;step++) {
                        if (x==z || (x<0 && x==-z) || (x>0 && x==1-z)) {
                            int tmp=dx; dx=-dz; dz=tmp;
                        }
                        BlockPos actual = origin.add(x,step==0 ? -6 : -12,z);
                        x+=dx; z+=dz;
                        while (actual.getY() > origin.getY()-40 && !c.world.getBlockState(actual).isOpaque())
                            actual = actual.down();
                        var block = c.world.getBlockState(actual);
                        if (!com.mmm.util.BlockBreakdownCatalog.isValid(block.getBlock())) continue;
                        MiningStats.recordBlockMined(block.getBlock(),actual,block,false,true,false);
                        count++;
                    }
                    if (count < 100 || MiningStats.getCurrentSession().totalBlocks != count)
                        throw new AssertionError("Unexpected live mined count");
                    settings = new com.mmm.ui.MmmSettingsScreen(null);
                    c.setScreen(settings);
                    start = System.currentTimeMillis();
                    phase = 30;
                } else if (phase == 30 && elapsed > 550) {
                    press("Tools");
                    phase++;
                } else if (phase == 31 && elapsed > 1150) {
                    press("Summary");
                    screen = (SummaryScreen)c.currentScreen;
                    checkReport();
                    phase++;
                } else if (phase == 32 && elapsed > 1900) {
                    shot(c, "settings-details");
                    press("Back");
                    if (c.currentScreen != settings) throw new AssertionError("Summary did not return to Settings");
                    c.setScreen(null);
                    var session = MiningStats.finaliseSession();
                    int count = Math.toIntExact(session.totalBlocks);
                    session.endTimeMs = session.startTimeMs + 720000;
                    session.wallDurationMs = 798000;
                    session.bestStreakSeconds = 94;
                    var activities = com.mmm.tracker.SessionEfficiency.Activity.values();
                    session.efficiency = new com.mmm.tracker.SessionEfficiency();
                    int[] seconds = {412,101,96,66,30,15};
                    for (int i=0;i<seconds.length;i++)
                        for (int j=0;j<seconds[i]*4;j++) session.efficiency.add(activities[i],250);
                    session.miningRateBuckets.clear();
                    int assigned = 0;
                    for (int weight : new int[]{34,42,19,38,50,62,41,36,54,33,45}) {
                        int n = count * weight / 498;
                        session.miningRateBuckets.add(n);
                        assigned += n;
                    }
                    session.miningRateBuckets.add(count-assigned);
                    if (FlightRecorder.preview(session).chunkCount() < 2)
                        throw new AssertionError("Incorrect session: "+session.totalBlocks+" / "+count);
                    screen = new SummaryScreen(session,null,"Test quarry","Session Summary");
                    c.setScreen(screen);
                    beginPlayback();
                } else if (phase == 1 && elapsed > 900) {
                    if (CAPTURE || opened == 0) shot(c, "launch");
                    phase++;
                } else if (phase == 2 && elapsed > 3500) {
                    if (CAPTURE || opened == 0) shot(c, "scan");
                    phase++;
                } else if (phase == 3 && elapsed >= frames*1000L/FPS) {
                    playback = null;
                    if (!CAPTURE && opened != 0) {
                        var times = new StringBuilder("since_open_ns,since_play_ns\n");
                        for (int i=0;i<Math.min(frame,frameTimes.length);i++)
                            times.append(frameTimes[i]-opened).append(',').append(frameTimes[i]-clockOrigin).append('\n');
                        Files.writeString(Path.of("frame-times.csv"),times);
                    }
                    if (!CAPTURE) Files.writeString(Path.of("flight-fps.txt"),
                            frame + " frames in " + elapsed + " ms: " + frame*1000.0/elapsed + " FPS");
                    tick = 0;
                    shot(c, "overview"); press("Before"); phase++;
                    start = System.currentTimeMillis()-6200;
                } else if (phase == 4 && elapsed > 7000) {
                    shot(c, "before");
                    press("After");
                    if (System.getProperty("mmm.flightRecording") != null) {
                        phase=21;
                        return;
                    }
                    if (!tryPress("Cutaway")) press("Full terrain");
                    phase=16;
                } else if (phase==16 && elapsed>7600) {
                    shot(c,"terrain-switch");
                    if (!tryPress("Cutaway")) press("Full terrain");
                    start = System.currentTimeMillis()-6600;
                    phase=17;
                } else if (phase==17 && elapsed>7000) {
                    press("Replay");
                    press("Skip");
                    screen.mouseDragged(100,100,0,40,8);
                    screen.mouseScrolled(100,100,0,1);
                    c.options.getGuiScale().setValue(3);
                    c.onResolutionChanged();
                    phase=5;
                } else if (phase == 5 && elapsed > 8000) {
                    shot(c, "compact"); press("Full details"); phase++;
                } else if (phase == 6 && elapsed > 9200) {
                    shot(c, "details");
                    c.options.getGuiScale().setValue(2);
                    c.onResolutionChanged();
                    phase++;
                } else if (phase == 7 && elapsed > 10200) {
                    shot(c, "large-details");
                    screen.mouseScrolled(150,150,0,-30);
                    phase++;
                } else if (phase == 8 && elapsed > 10800) {
                    shot(c, "breakdown");
                    screen.close();
                    phase++;
                } else if (phase == 9 && elapsed > 11600) {
                    press("Done");
                    if (c.currentScreen != null) throw new AssertionError("Did not close");
                    // A separate qualifying history fixture exercises disk playback, not the in-memory last flight.
                    var history = new com.mmm.storage.SessionData(System.currentTimeMillis()-1200000L);
                    history.endTimeMs = history.startTimeMs + 900000;
                    history.totalBlocks = 10000;
                    history.blockBreakdown.put("minecraft:stone", 10000L);
                    FlightRecorder.INSTANCE.reset();
                    for (int x = -50; x < 50; x++) for (int z = -50; z < 50; z++)
                        FlightRecorder.INSTANCE.record("minecraft:overworld", c.player.getBlockPos().add(x,-6,z),
                                Blocks.STONE.getDefaultState());
                    FlightRecorder.INSTANCE.checkpoint(history);
                    if (!com.mmm.storage.AsyncPersistence.flush(java.time.Duration.ofSeconds(6)))
                        throw new AssertionError("Flight did not persist");
                    FlightRecorder.INSTANCE.reset();
                    if (!com.mmm.storage.SessionHistory.save(history)) throw new AssertionError("History save failed");
                    historyScreen = new com.mmm.hud.SessionHistoryScreen(null);
                    c.setScreen(historyScreen);
                    phase++;
                    start = System.currentTimeMillis();
                } else if (phase == 10 && elapsed > 1100) {
                    historyScreen.keyPressed(257, 0, 0);
                    screen = (SummaryScreen)c.currentScreen;
                    checkReport();
                    phase=33;
                } else if (phase == 33 && elapsed > 1900) {
                    shot(c, "history-details");
                    press("Back");
                    if (c.currentScreen != historyScreen) throw new AssertionError("Lost history parent");
                    var shortRun = FlightRecorder.latestShort();
                    if (shortRun == null || shortRun.session().totalBlocks < 100)
                        throw new AssertionError("Short replay was not persisted");
                    press("Short replay");
                    if (!(c.currentScreen instanceof SummaryScreen)) throw new AssertionError("Short replay did not open");
                    phase=18;
                    start=System.currentTimeMillis();
                } else if (phase==18 && elapsed>900) {
                    press("Skip");
                    phase=19;
                } else if (phase==19 && elapsed>1350) {
                    press("Before");
                    press("Done");
                    phase=20;
                } else if (phase==20 && elapsed>2000) {
                    press("Replay");
                    if (!(c.currentScreen instanceof SummaryScreen replay)) throw new AssertionError("No history replay");
                    screen = replay;
                    phase=11;
                    start = System.currentTimeMillis()-1100;
                } else if (phase == 11 && elapsed > 3500) {
                    press("Skip"); phase++;
                } else if (phase == 12 && elapsed > 4700) {
                    shot(c, "history");
                    press("Before");
                    press("Done");
                    if (!(c.currentScreen instanceof com.mmm.hud.SessionHistoryScreen))
                        throw new AssertionError("Did not return to History");
                    if (System.getProperty("mmm.flightSample")==null) { pass(c); return; }
                    var csv = Path.of(System.getProperty("mmm.flightSample"));
                    var sample = Files.readAllLines(csv).stream()
                            .filter(line -> line.matches("[0-9]+,.*"))
                            .map(com.mmm.storage.SessionData::deserialise)
                            .filter(java.util.Objects::nonNull)
                            .max(java.util.Comparator.comparingLong(s -> s.startTimeMs)).orElseThrow();
                    var activity = csv.getParent().getParent().getParent().resolve("session-efficiency")
                            .resolve(sample.startTimeMs+".json");
                    if (Files.isRegularFile(activity)) sample.efficiency = com.mmm.tracker.SessionEfficiency.fromJson(
                            com.google.gson.JsonParser.parseString(Files.readString(activity)).getAsJsonObject(),sample.getActiveDurationMs());
                    screen = new SummaryScreen(sample,null,System.getProperty("mmm.flightWorld","Saved session"),"Session Summary");
                    c.setScreen(screen);
                    start = System.currentTimeMillis();
                    phase++;
                } else if (phase == 13 && elapsed > 1200) {
                    shot(c,"session-overview");
                    press("Full details");
                    phase++;
                } else if (phase == 14 && elapsed > 2300) {
                    shot(c,"session-details");
                    phase++;
                } else if (phase == 21 && elapsed > 7750) {
                    shot(c,"after");
                    press("Full details");
                    phase++;
                } else if (phase == 22 && elapsed > 8660) {
                    shot(c,"session-details");
                    press("Back");
                    phase++;
                } else if (phase == 23 && elapsed > 9500) {
                    press("Replay");
                    press("Skip");
                    phase++;
                } else if (phase == 24 && elapsed > 10200) {
                    press("Done");
                    pass(c);
                } else if (phase == 15 && elapsed > 2900) {
                    pass(c);
                }
            } catch (Throwable error) {
                error.printStackTrace();
                playback=null;
                phase=99;
                try { Files.writeString(Path.of("flight-result.txt"),"FAIL: "+error); } catch (Exception ignored) {}
                c.scheduleStop();
            }
        });
    }
    // A supplied flight must be the actual playback source. Never fall back to the fixture.
    private void openRecording(MinecraftClient c, Path folder) throws Exception {
        var lines = Files.readAllLines(folder.resolve("latest-short.txt"));
        var session = com.mmm.storage.SessionData.deserialise(lines.get(1));
        if (session.totalBlocks >= 200000) frames = (CAPTURE ? 27 : 31)*FPS;
        var source = folder.resolve("latest-short.flight");
        var recording = com.mmm.flight.FlightLog.read(source,session.startTimeMs);
        if (recording.empty()) throw new AssertionError("Empty flight");
        var dest = com.mmm.storage.AccountSessionStorage.root().resolve("flights");
        Files.createDirectories(dest);
        Files.copy(source,dest.resolve(session.startTimeMs+".flight"));
        if (FlightRecorder.preview(session).chunkCount()!=recording.chunkCount())
            throw new AssertionError("Replay was not loaded");
        Files.writeString(Path.of("recording.txt"),lines.get(0)+" "+session.startTimeMs+" "+
                session.totalBlocks+" blocks, "+recording.chunkCount()+" chunks");
        opened = System.nanoTime();
        screen = new SummaryScreen(session,null,lines.get(0),"Session Summary");
        c.setScreen(screen);
        beginPlayback();
    }
    private void beginPlayback() {
        phase=1;
        start=System.currentTimeMillis();
        clockOrigin=System.nanoTime();
        playback=this;
    }
    private void pass(MinecraftClient c) throws Exception {
        Files.writeString(Path.of("flight-result.txt"),"PASS");
        phase=99;
        c.scheduleStop();
    }
    private void checkReport() {
        var search = screen.children().stream().filter(net.minecraft.client.gui.widget.TextFieldWidget.class::isInstance)
                .map(net.minecraft.client.gui.widget.TextFieldWidget.class::cast).findFirst().orElseThrow();
        search.setText("stone");
        search.setText("");
        for (String label : new String[]{"Replay", "Share", "Copy", "Back"}) {
            if (screen.children().stream().noneMatch(child -> child instanceof ButtonWidget button
                    && button.visible && button.getMessage().getString().equals(label))) {
                throw new AssertionError("Missing report action: "+label);
            }
        }
    }
    private void press(String label) {
        if (!tryPress(label)) throw new AssertionError("Missing "+label);
    }
    private boolean tryPress(String label) {
        for (var child : MinecraftClient.getInstance().currentScreen.children()) {
            if (child instanceof ButtonWidget b && b.visible && b.getMessage().getString().equals(label)) { b.onPress(new net.minecraft.client.input.KeyInput(257,0,0)); return true; }
        }
        return false;
    }
    private void shot(MinecraftClient c, String name) throws Exception {
        if (c.currentScreen != screen) throw new AssertionError("Screen replaced");
        ScreenshotRecorder.takeScreenshot(c.getFramebuffer(), image -> {
            try (image) { image.writeTo(Path.of(name+".png")); }
            catch (Exception e) { throw new RuntimeException(e); }
        });
    }
}
