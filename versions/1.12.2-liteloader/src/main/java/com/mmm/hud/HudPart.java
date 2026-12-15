package com.mmm.hud;

import com.mmm.util.MmmLog;
import com.mmm.storage.SharedStoragePaths;
import com.mmm.sync.WebsiteLinkManager;
import java.io.IOException;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;

/** A row belongs to exactly one group until the player gives it its own position. */
public enum HudPart {
    MAIN("Main HUD"), HEADER("MMM Header"),
    TOTAL("Session Total"), SPEED("Mining Speed"),
    IGT("IGT"), TIME("Elapsed Time"), WORLD("World Total"), GLOBAL("Global Total"),
    DAILY("Today / Week"), RECORDS("Personal Records"), FASTEST("Fastest 100K"),
    HOUR("Hour / Best Hour"), TIMER("Timer Status"), PROJECT("Project"), RANK("Rank Estimate"),
    WORLD_TIME("World Playtime"), MOD_TIME("MMMod Playtime"), ALL_TIME("Worlds Playtime"),
    RESET("Daily Reset"), ETA("Goal ETA"), GOAL("Daily Goal Bar"), PIN("Pinned Collection"),
    GRAPH("Speed Graph"), HOTBAR("Hotbar Playtime");

    public final String label;
    HudPart(String label) { this.label = label; }

    private static final HudPositions positions = new HudPositions();

    public static void load(Minecraft client) {
        MiningHudRenderer.invalidate();
        Path account = SharedStoragePaths.miningCalendarFile(WebsiteLinkManager.accountUuid(client)).getFileName();
        try {
            positions.load(SharedStoragePaths.root(), account);
        } catch (IOException | RuntimeException ex) {
            MmmLog.LOGGER.warn("[MMM] Cannot read HUD layout; leaving saved file untouched", ex);
        }
    }

    public static void save() {
        try {
            positions.save();
        } catch (IOException | RuntimeException ex) {
            MmmLog.LOGGER.warn("[MMM] Cannot save HUD layout", ex);
        }
    }

    static void reset() { positions.reset(); }
    public boolean free() { return positions.free(name()); }
    HudPart group() { return free() ? this : MAIN; }
    public float scale() { return positions.scale(name()); }

    int[] bounds(Minecraft client, int width, int height) {
        var window = new net.minecraft.client.render.Window(client);
        return positions.bounds(name(), window.getWidth(), window.getHeight(), width, height);
    }

    public void move(Minecraft client, int x, int y, int[] bounds) {
        var window = new net.minecraft.client.render.Window(client);
        positions.move(name(), window.getWidth(), window.getHeight(), x, y, bounds);
    }

    public void resize(double delta) { positions.resize(name(), delta); }

    public void toggle() {
        positions.toggle(name());
        MiningHudRenderer.invalidate();
    }
}
