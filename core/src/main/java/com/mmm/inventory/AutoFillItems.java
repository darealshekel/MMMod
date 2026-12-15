package com.mmm.inventory;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/** Shared opt-in policy. Adapters own container identity, readiness and vanilla click dispatch. */
public final class AutoFillItems {
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Logger LOG = Logger.getLogger(AutoFillItems.class.getName());
    private static volatile Set<String> allowed = Collections.emptySet();
    static final List<String> COLORS = Collections.unmodifiableList(Arrays.asList(
            "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray",
            "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black", "undyed"));
    private static volatile Set<String> skipped = Collections.emptySet();
    private static volatile boolean active;
    private static Path config;

    private AutoFillItems() {}

    public interface Container {
        boolean current();
        int slotCount();
        String playerItemId(int slot);
        void quickMove(int slot);
        void close();
    }

    public static synchronized void configure(File file) {
        Path path = file.toPath().toAbsolutePath().normalize();
        if (path.equals(config)) return;
        config = path;
        active = false;
        allowed = Collections.emptySet();
        skipped = Collections.emptySet();
        if (!Files.isRegularFile(path)) return;
        Properties props = new Properties();
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            props.load(reader);
            Set<String> loaded = new LinkedHashSet<>();
            for (String raw : props.getProperty("items", "").split(",")) {
                String id = normalize(raw);
                if (id != null) loaded.add(id);
            }
            allowed = Collections.unmodifiableSet(loaded);
            Set<String> colors = new LinkedHashSet<>(Arrays.asList(props.getProperty("skipColors", "").split(",")));
            colors.retainAll(COLORS);
            skipped = Collections.unmodifiableSet(colors);
            active = Boolean.parseBoolean(props.getProperty("enabled"));
        } catch (IOException | IllegalArgumentException e) {
            LOG.log(Level.WARNING, "Could not read shulker autofill settings; autofill is disabled", e);
        }
    }

    public static boolean enabled() { return active; }
    public static boolean hasItems() { return !allowed.isEmpty(); }
    public static boolean accepts(String fullItemId) { return fullItemId != null && allowed.contains(fullItemId); }
    public static List<String> items() { return Collections.unmodifiableList(new ArrayList<>(allowed)); }

    static Set<String> skippedColors() { return skipped; }

    public static synchronized boolean toggleColor(String color) {
        if (!COLORS.contains(color)) return false;
        Set<String> next = new LinkedHashSet<>(skipped);
        if (!next.remove(color)) next.add(color);
        return save(active, allowed, next);
    }

    static boolean skipsBox(String blockId) {
        if (skipped.isEmpty()) return false;
        if ("minecraft:shulker_box".equals(blockId)) return skipped.contains("undyed");
        if ("minecraft:silver_shulker_box".equals(blockId)) return skipped.contains("light_gray"); // 1.12
        for (String color : skipped) {
            if (("minecraft:" + color + "_shulker_box").equals(blockId)) return true;
        }
        return false;
    }

    public static synchronized boolean toggle() {
        save(!active, allowed);
        return active;
    }

    public static synchronized boolean add(String raw) {
        String id = normalize(raw);
        if (id == null || allowed.contains(id)) return false;
        Set<String> next = new LinkedHashSet<>(allowed);
        next.add(id);
        return save(active, next);
    }

    public static synchronized boolean remove(String raw) {
        Set<String> next = new LinkedHashSet<>(allowed);
        return next.remove(normalize(raw)) && save(active, next);
    }

    public static synchronized boolean replace(Collection<String> entries) {
        Set<String> next = new LinkedHashSet<>();
        for (String raw : entries) {
            String id = normalize(raw);
            if (id == null) return false;
            next.add(id);
        }
        return save(active, next);
    }

    private static String normalize(String input) {
        if (input == null) return null;
        String id = input.trim().toLowerCase(Locale.ROOT);
        if (id.indexOf(':') < 0) id = "minecraft:" + id;
        return ID.matcher(id).matches() && !id.equals("minecraft:air") ? id : null;
    }

    private static boolean save(boolean enabled, Set<String> ids) {
        return save(enabled, ids, skipped);
    }

    private static boolean save(boolean enabled, Set<String> ids, Set<String> colors) {
        if (config == null) return false;
        Properties props = new Properties();
        props.setProperty("enabled", Boolean.toString(enabled));
        props.setProperty("items", String.join(",", ids));
        props.setProperty("skipColors", String.join(",", colors));
        try {
            Files.createDirectories(config.getParent());
            Path tmp = Files.createTempFile(config.getParent(), "mmm-autofill-", ".tmp");
            try {
                try (Writer out = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                    props.store(out, "MMMod shulker autofill");
                }
                try {
                    Files.move(tmp, config, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, config, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
        } catch (IOException e) {
            LOG.log(Level.WARNING, "Could not save shulker autofill settings", e);
            return false;
        }
        if (ids != allowed) allowed = Collections.unmodifiableSet(ids);
        if (colors != skipped) skipped = Collections.unmodifiableSet(colors);
        active = enabled;
        return true;
    }

    public static boolean transferAndClose(Container box) {
        if (!active || !hasItems() || !box.current()) return false;
        int size = box.slotCount();
        for (int slot = 0; slot < size; slot++) {
            if (!active || !box.current()) return false;
            if (accepts(box.playerItemId(slot))) box.quickMove(slot);
        }
        if (!active || !box.current()) return false;
        box.close();
        return true;
    }
}
