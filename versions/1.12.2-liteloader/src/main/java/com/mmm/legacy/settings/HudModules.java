package com.mmm.legacy.settings;

import com.mmm.hud.HudModuleId;
import com.mmm.hud.HudPart;
import com.mmm.hud.MiningHudRenderer;
import com.mmm.legacy.LegacyDrawContext;
import com.mmm.timer.TimerHudRenderer;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;

public final class HudModules {
    public interface Module {
        String id();
        String label();
        /** Scaled GUI coordinates: left, top, right, bottom. No display-pixel coordinates. */
        int[] bounds(Minecraft client);
        void renderPreview(LegacyDrawContext context, Minecraft client);
        void move(Minecraft client, int x, int y);
        void scale(double delta);
        boolean visible();
        default boolean placed() { return true; }
        default String action() { return visible() ? "Hide" : "Show"; }
        default String status() { return visible() ? "Visible" : "Hidden"; }
        void toggle();
        /** Reset this module's position and scale, preserving content/visibility. */
        void reset();
        /** Called after drag and before leaving the editor. */
        default void save() {}
    }
    private static final Map<String, Supplier<List<Module>>> providers = new LinkedHashMap<>();
    private HudModules() {}
    public static void register(String id, Supplier<List<Module>> provider) { providers.put(id, Objects.requireNonNull(provider)); }
    public static List<Module> modules() {
        Map<String, Module> result = new LinkedHashMap<>();
        for (HudModuleId id : HudModuleId.values()) {
            Module module = new Builtin(id); result.put(module.id(), module);
        }
        for (HudPart part : HudPart.values()) {
            // Preserve newer clients' playtime placements, but expose only LiteLoader's rows.
            if (part == HudPart.MAIN || part == HudPart.WORLD_TIME || part == HudPart.MOD_TIME || part == HudPart.ALL_TIME) continue;
            Module module = new Row(part);
            result.put(module.id(), module);
        }
        for (Supplier<List<Module>> provider : providers.values()) for (Module module : provider.get()) result.putIfAbsent(module.id(), module);
        return List.copyOf(result.values());
    }
    private record Row(HudPart part) implements Module {
        public String id() { return "mmm:row:" + part.name(); }
        public String label() { return part.label; }
        public int[] bounds(Minecraft client) { return MiningHudRenderer.bounds(client, part); }
        public boolean placed() { return part.free(); }
        public boolean visible() { return placed(); }
        public String action() { return placed() ? "Join" : "Split"; }
        public String status() { return placed() ? Math.round(part.scale() * 100) + "%" : "Joined"; }
        public void renderPreview(LegacyDrawContext context, Minecraft client) {
            if (part == HudPart.HOTBAR) TimerHudRenderer.drawPlaytime(context, client);
            else if (part == HudPart.GRAPH && com.mmm.tracker.MiningSpeedTracker.hasSessionData())
                com.mmm.hud.SpeedGraphRenderer.render(context, client);
            else MiningHudRenderer.renderPreview(context, client, part);
        }
        public void move(Minecraft client, int x, int y) { part.move(client, x, y, bounds(client)); }
        public void scale(double delta) { part.resize(delta); }
        public void toggle() { part.toggle(); }
        public void reset() { if (placed()) part.toggle(); }
        public void save() { HudPart.save(); }
    }

    private record Builtin(HudModuleId module) implements Module {
        public String id() { return "mmm:" + module.name(); }
        public String label() { return module.label(); }
        public int[] bounds(Minecraft client) { return TimerHudRenderer.getBounds(client, module); }
        public void renderPreview(LegacyDrawContext context, Minecraft client) {
            if (module == HudModuleId.MAIN) MiningHudRenderer.renderPreview(context, client, HudPart.MAIN);
            else TimerHudRenderer.drawModule(context, client, module, true);
        }
        public void move(Minecraft client, int x, int y) { TimerHudRenderer.setModulePosition(client, module, x, y); }
        public void scale(double delta) { TimerHudRenderer.adjustScale(module, delta); }
        public boolean visible() { return TimerHudRenderer.isVisible(module); }
        public void toggle() { TimerHudRenderer.toggleVisible(module); }
        public void reset() { TimerHudRenderer.resetModuleLayout(module); }
        public void save() { com.mmm.config.Configs.saveToFile(); }
    }
}
