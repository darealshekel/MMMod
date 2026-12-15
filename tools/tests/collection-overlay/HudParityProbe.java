import com.google.gson.JsonParser;
import com.mmm.config.Configs;
import com.mmm.config.FeatureToggle;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class HudParityProbe {
    public static void main(String[] args) throws Exception {
        check(!FeatureToggle.MMM_HUD_SPEED_GRAPH.getBooleanValue(), "graph must be opt-in");
        if (args[0].equals("none")) return;
        Class<?> manager = Class.forName("com.mmm.advancement.MmmAdvancementManager");
        Class<?> definitions = Class.forName("com.mmm.advancement.MmmAdvancementDefinition");
        var field = manager.getDeclaredField("UNLOCKED");
        field.setAccessible(true);
        var unlocked = (Set<?>) field.get(null);
        var hours = manager.getDeclaredField("totalSessionMs");
        hours.setAccessible(true);
        hours.setLong(null, 100L * 60 * 60 * 1000);
        var backfill = manager.getDeclaredMethod("unlockReachedSilently");
        backfill.setAccessible(true);
        backfill.invoke(null);
        check(!unlocked.contains(definitions.getField("FIRST_TIME").get(null)), "first-use announcement consumed");
        check(unlocked.contains(definitions.getField("ENTRY_LEVEL").get(null)), "history no longer backfilled");
        if (args[0].equals("native")) return;

        var cfg = Class.forName("com.mmm.config.Configs$Generic");
        var flag = cfg.getField("ACTIVE_DIGGERS_HUD").get(null);
        check(!((com.mmm.config.value.IConfigBoolean) flag).getBooleanValue(), "digger HUD unexpectedly on");
        Class<?> diggers = Class.forName("com.mmm.social.ActiveDiggerManager");
        diggers.getMethod("applySocialState", com.google.gson.JsonObject.class).invoke(null,
                new JsonParser().parse("{\"activeDiggers\":[\"Zulu\",\"Alpha\"],\"friends\":[\"Alpha\"]}").getAsJsonObject());
        ((com.mmm.config.value.IConfigBoolean) cfg.getField("SHOW_ACTIVE_DIGGERS").get(null)).setBooleanValue(false);
        ((com.mmm.config.value.IConfigBoolean) cfg.getField("ACTIVE_DIGGERS_FRIENDS_ONLY").get(null)).setBooleanValue(true);
        check(diggers.getMethod("hudDiggers").invoke(null).equals(List.of("Alpha")), "HUD privacy or tab independence");
        check(diggers.getMethod("visibleRemoteDiggers", java.util.Collection.class).invoke(null, List.of()).equals(List.of()),
                "hidden tab markers still active");

        var panel = Class.forName("com.mmm.hud.ActiveDiggersPanel");
        var line = Class.forName(panel.getName() + "$Line");
        var bg = Class.forName(panel.getName() + "$Background");
        var labels = new ArrayList<String>();
        Object sink = Proxy.newProxyInstance(line.getClassLoader(), new Class<?>[]{line},
                (o, m, a) -> { labels.add((String)a[0]); return null; });
        Object background = Proxy.newProxyInstance(bg.getClassLoader(), new Class<?>[]{bg}, (o,m,a) -> null);
        var draw = panel.getMethod("draw", List.class, int.class, int.class, double.class, boolean.class, bg, line, line);
        draw.invoke(null, List.of("Alpha", "Zulu"), 48, 12, 1.0, true, background, sink, sink);
        check(labels.equals(List.of("Active Diggers", "Alpha", "1/2")), "paged preview: " + labels);
        labels.clear();
        draw.invoke(null, List.of(), 48, 12, 1.0, false, background, sink, sink);
        check(labels.isEmpty(), "empty live panel drew content");
    }
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
