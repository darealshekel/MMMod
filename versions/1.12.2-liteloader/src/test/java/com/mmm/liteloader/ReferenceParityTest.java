package com.mmm.liteloader;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ReferenceParityTest {
    @Test void sharedRulesMatchSelectedReference() throws Exception {
        Path root = Path.of("../..");
        JsonObject legacy = new JsonParser().parse(Files.readString(Path.of("source-set.json"))).getAsJsonObject().getAsJsonObject("main");
        JsonObject modern = new JsonParser().parse(Files.readString(root.resolve("versions/1.21-fabric/source-set.json"))).getAsJsonObject().getAsJsonObject("main");
        // LiteLoader HTTP compatibility differs; ApiClientTest and WebsiteAccessFailureTest cover it.
        for (String file : new String[] {
                "config/Configs.java", "config/Hotkeys.java", "config/FeatureToggle.java",
                "storage/SessionData.java", "tracker/SessionEfficiency.java",
                "tracker/CollectionProgress.java", "tracker/CollectionLiveProgress.java",
                "tracker/GoalMilestonePolicy.java", "tracker/SourceTotalPolicy.java",
                "tracker/RollingMiningMetrics.java", "sync/RankLocalProgress.java",
                "sync/RankOvertakeEstimate.java", "sync/SyncSchedule.java",
                "util/DailyProgressPolicy.java", "util/WeeklyProgressPolicy.java"
        }) {
            String logical = "com/mmm/" + file;
            String owner = legacy.get(logical).getAsString();
            // Shared owners evolve together; compatibility variants keep their original parity baseline.
            Path reference = owner.equals(modern.get(logical).getAsString())
                    ? root.resolve(owner)
                    : Path.of("reference-1.21/src/main/java/com/mmm", file);
            String baseline = Files.readString(reference);
            if (file.equals("config/Configs.java")) {
                baseline = baseline.replace("    public static final int MIN_DAILY_GOAL",
                        "    public static boolean hasDailyGoal() { return Generic.DAILY_GOAL.getIntegerValue() > 0; }\n\n    public static final int MIN_DAILY_GOAL")
                        .replace("MIN_DAILY_GOAL, MIN_DAILY_GOAL, 1_000_000, \"Daily goal target.\"",
                                "MIN_DAILY_GOAL, 0, 1_000_000, \"Daily goal target; 0 for no goal.\"")
                        .replace("if (Generic.DAILY_GOAL.getIntegerValue() < MIN_DAILY_GOAL)", "if (hasDailyGoal() && Generic.DAILY_GOAL.getIntegerValue() < MIN_DAILY_GOAL)")
                        .replace("return (int) Math.max(MIN_DAILY_GOAL, Math.min(1_000_000L, value));", "return com.mmm.util.DailyProgressPolicy.clampTarget(value, MIN_DAILY_GOAL);");
                // Adopt the shipped collection preferences and the event visibility setting.
                String latest = Files.readString(root.resolve(modern.get(logical).getAsString()));
                String event = latest.lines().filter(line -> line.contains("ConfigBoolean SHOW_UNEARTHED_BOSS_BAR =")).findFirst().orElseThrow();
                baseline = baseline.replace("        public static final ConfigBoolean SHOW_ACTIVE_DIGGERS",
                        event + "\n        public static final ConfigBoolean SHOW_ACTIVE_DIGGERS")
                        .replace("                SHOW_ACTIVE_DIGGERS,", "                SHOW_UNEARTHED_BOSS_BAR,\n                SHOW_ACTIVE_DIGGERS,");
                // Compare to the opt-in HUD, not the 1.21 variant that shares the tab indicator setting.
                String sharedConfig = Files.readString(root.resolve("adapters/shared/src/main/java/com/mmm/config/Configs.java"));
                var hands = sharedConfig.lines().filter(line -> line.matches(".*public static final Config(Boolean|Double) (HAND_VIEW|SHOW_ARMS|MAIN_HAND_SIZE|OFF_HAND_SIZE) =.*")).toList();
                assertEquals(4, hands.size());
                baseline = baseline.replace("        public static final ConfigBoolean NO_SWINGING_ANIMATION",
                        String.join("\n", hands) + "\n        public static final ConfigBoolean NO_SWINGING_ANIMATION")
                        .replace("                SMALL_DIG_ITEM_SCALE,",
                                "                SMALL_DIG_ITEM_SCALE,\n                HAND_VIEW,\n                SHOW_ARMS,\n                MAIN_HAND_SIZE,\n                OFF_HAND_SIZE,");
                String swing = sharedConfig.lines().filter(line -> line.contains("public static final ConfigInteger MINING_SWING_SPEED =")).findFirst().orElseThrow();
                baseline = baseline.replace("        public static final ConfigBoolean BREAKING_INDICATORS",
                        swing + "\n        public static final ConfigBoolean BREAKING_INDICATORS")
                        .replace("                NO_SWINGING_ANIMATION,", "                NO_SWINGING_ANIMATION,\n                MINING_SWING_SPEED,");
                var diggers = sharedConfig.lines().filter(line -> line.matches(".*public static final Config(Boolean|Integer|Double) ACTIVE_DIGGERS_(HUD|X|Y|SCALE) =.*")).toList();
                assertEquals(4, diggers.size());
                baseline = baseline.replace("        public static final ConfigBoolean SHOW_ACTIVE_DIGGERS",
                        String.join("\n", diggers) + "\n        public static final ConfigBoolean SHOW_ACTIVE_DIGGERS")
                        .replace("                SHOW_ACTIVE_DIGGERS,",
                                "                ACTIVE_DIGGERS_HUD, ACTIVE_DIGGERS_X, ACTIVE_DIGGERS_Y, ACTIVE_DIGGERS_SCALE,\n                SHOW_ACTIVE_DIGGERS,");
                var playtime = latest.lines().filter(line -> line.matches(".*public static final (ConfigBoolean WORLD_PLAYTIME_ABOVE_HOTBAR|ConfigOptionList PLAYTIME_FORMAT) =.*")).toList();
                assertEquals(2, playtime.size());
                baseline = baseline.replace("        public static final ConfigBoolean HUD_DAILY_RESET_VISIBLE",
                        String.join("\n", playtime) + "\n        public static final ConfigBoolean HUD_DAILY_RESET_VISIBLE")
                        .replace("                HUD_SESSION_TIME_VISIBLE,",
                                "                HUD_SESSION_TIME_VISIBLE,\n                WORLD_PLAYTIME_ABOVE_HOTBAR,\n                PLAYTIME_FORMAT,");
                var additions = latest.lines().filter(line -> line.matches(".*public static final Config(Integer|Boolean) COLLECTION_(FILTER|SORT|CATEGORY|GLOBAL) =.*")).toList();
                assertEquals(4, additions.size());
                baseline = baseline.replace("        public static final ConfigBoolean SHARE_COLLECTION_MILESTONES",
                        String.join("\n", additions) + "\n        public static final ConfigBoolean SHARE_COLLECTION_MILESTONES");
                var overlay = latest.lines().filter(line -> line.matches(".*public static final Config(Boolean|Integer|Double) MINED_BLOCK_OVERLAY(_X|_Y|_SCALE)? =.*")).toList();
                assertEquals(4, overlay.size());
                baseline = baseline.replace("        public static final ConfigBoolean TIMER_NOTIFICATIONS",
                        String.join("\n", overlay) + "\n        public static final ConfigBoolean TIMER_NOTIFICATIONS")
                        .replace("                TIMER_NOTIFICATION_SCALE,",
                                "                TIMER_NOTIFICATION_SCALE,\n                MINED_BLOCK_OVERLAY, MINED_BLOCK_OVERLAY_X, MINED_BLOCK_OVERLAY_Y, MINED_BLOCK_OVERLAY_SCALE,");
                int persisted = baseline.indexOf("PERSISTED_OPTIONS = ImmutableList.of(");
                baseline = baseline.substring(0, persisted) + baseline.substring(persisted).replace("                SHARE_COLLECTION_MILESTONES,",
                        "                SHARE_COLLECTION_MILESTONES,\n                COLLECTION_FILTER, COLLECTION_SORT, COLLECTION_CATEGORY, COLLECTION_GLOBAL,");
            }
            if (file.equals("config/FeatureToggle.java")) {
                baseline = baseline.replaceAll("(?m)^    MMM_(MINING_TRACKER|DAILY_GOAL|CARRY_GOAL_PROGRESS|HUD_TOTAL_MINED)\\([^\\n]*\\n", "");
                baseline = baseline.replace("MMM_HUD_SPEED_GRAPH(\"mmmMiningHudSpeedGraph\", true",
                        "MMM_HUD_SPEED_GRAPH(\"mmmMiningHudSpeedGraphEnabled\", false");
            }
            assertEquals(fingerprint(baseline),
                    fingerprint(Files.readString(Path.of(System.getProperty("mmm.sources", "src/main/java"), "com/mmm", file))), "Reference behavior drift: " + file);
        }
    }

    private static String fingerprint(String input) throws Exception {
        String source = input
                .replace("\r", "")
                .replace("import com.mmm.MMM;", "import com.mmm.util.MmmLog;")
                .replace("MMM.LOGGER", "MmmLog.LOGGER")
                .replace("import net.fabricmc.loader.api.FabricLoader;", "import com.mmm.liteloader.LiteLoaderEnvironment;")
                .replace("FabricLoader.getInstance().getConfigDir()", "LiteLoaderEnvironment.configDirectory()")
                .replace("net.minecraft.client.MinecraftClient", "net.minecraft.client.Minecraft")
                .replace("isOnThread()", "isOnSameThread()")
                .replace("client.execute(", "client.executeTask(")
                .trim();
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(source.getBytes(StandardCharsets.UTF_8)));
    }
}
