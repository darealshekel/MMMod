package com.mmm.liteloader.probe;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

/** Headless check of the actual remapped LiteMod against the official 1.12.2 client. */
public final class Java8StatsProbe {
    public static void main(String[] args) throws Exception {
        if (!"1.8".equals(System.getProperty("java.specification.version"))) throw new AssertionError("Expected Java 8");
        Class.forName("com.mmm.liteloader.LiteLoaderEnvironment")
                .getMethod("initialize", Path.class).invoke(null, Paths.get(args[0]));
        Class<?> tracker = Class.forName("com.mmm.tracker.BlockBreakdownTracker");
        if (!tracker.getProtectionDomain().getCodeSource().getLocation().getPath().endsWith(".litemod"))
            throw new AssertionError("Not running the distribution");

        // Official names: Bootstrap.init, Block.byId, Stats.blockMined, PlayerStats.set.
        Class.forName("ni").getMethod("c").invoke(null);
        Class<?> block = Class.forName("aow"), stats = Class.forName("qt");
        Method byId = block.getMethod("c", int.class);
        Method mined = Class.forName("qs").getMethod("a", block);
        Method set = stats.getMethod("a", Class.forName("aed"), Class.forName("qo"), int.class);
        Object playerStats = stats.getConstructor().newInstance();
        Method scan = tracker.getDeclaredMethod("readMinedBlocks", stats);
        scan.setAccessible(true);
        for (int id : new int[] { 1, 2, 3, 17, 20, 73, 74, 159 }) {
            Object counter = mined.invoke(null, byId.invoke(null, id));
            set.invoke(playerStats, null, counter, id);
        }
        Map<String, Long> expected = new HashMap<>();
        expected.put("minecraft:stone", 1L);
        expected.put("minecraft:dirt", 3L);
        expected.put("minecraft:oak_log", 17L);
        expected.put("minecraft:redstone_ore", 74L);
        expected.put("minecraft:white_terracotta", 159L);
        Object actual = scan.invoke(null, playerStats);
        if (!expected.equals(actual)) throw new AssertionError("Unexpected filtered counters: " + actual);
        System.out.println("JAVA8_STATS_OK " + actual);
    }
}
