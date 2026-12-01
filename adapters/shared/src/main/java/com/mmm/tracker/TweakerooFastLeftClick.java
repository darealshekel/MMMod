package com.mmm.tracker;

import java.lang.reflect.Method;
import java.util.function.BooleanSupplier;

/** Optional config access: cache the accessors, never the toggle values. */
public final class TweakerooFastLeftClick
{
    private static final BooleanSupplier OFF = () -> false;
    private static final Probe ABSENT = new Probe(OFF, OFF);
    private static volatile Probe cached;

    static final class Probe
    {
        final BooleanSupplier enabled, allowTools;
        Probe(BooleanSupplier enabled, BooleanSupplier allowTools)
        {
            this.enabled = enabled;
            this.allowTools = allowTools;
        }
    }

    private TweakerooFastLeftClick() {}

    private static BooleanSupplier setting(Class<?> owner, String field) throws ReflectiveOperationException
    {
        Object config = owner.getField(field).get(null);
        Method getter = config.getClass().getMethod("getBooleanValue");
        return () -> {
            try { return Boolean.TRUE.equals(getter.invoke(config)); }
            catch (ReflectiveOperationException | LinkageError | RuntimeException incompatible) { return false; }
        };
    }

    static Probe bind(Class<?> features, Class<?> generic) throws ReflectiveOperationException
    {
        BooleanSupplier toggle = setting(features, "TWEAK_FAST_LEFT_CLICK");
        // A missing option means every break is excluded while the raw toggle is on.
        if (generic == null) return new Probe(toggle, null);
        BooleanSupplier allowTools;
        try { allowTools = setting(generic, "FAST_LEFT_CLICK_ALLOW_TOOLS"); }
        catch (NoSuchFieldException missing) { return new Probe(toggle, null); }
        BooleanSupplier areaSelector;
        try { areaSelector = setting(features, "TWEAK_AREA_SELECTOR"); }
        catch (NoSuchFieldException olderRelease) { areaSelector = OFF; }
        final BooleanSupplier suppressesClicks = areaSelector;
        BooleanSupplier enabled = () -> toggle.getAsBoolean() && !suppressesClicks.getAsBoolean();
        return new Probe(enabled, allowTools);
    }

    static Probe probe()
    {
        Probe p = cached;
        if (p != null) return p;
        for (String prefix : new String[] { "fi.dy.masa.tweakeroo.config.", "tweakeroo.config." })
        {
            try
            {
                Class<?> features = Class.forName(prefix + "FeatureToggle");
                Class<?> generic;
                try { generic = Class.forName(prefix + "Configs$Generic"); }
                catch (ClassNotFoundException missing) { generic = null; }
                p = bind(features, generic);
                cached = p;
                return p;
            }
            catch (ReflectiveOperationException | LinkageError | RuntimeException incompatible)
            {
                // Absent or unsupported: do not disqualify ordinary mining.
            }
        }
        cached = ABSENT;
        return ABSENT;
    }

    public static boolean isActive() { return probe().enabled.getAsBoolean(); }
    public static boolean isAvailable() { return probe() != ABSENT; }

    static void setOverrideForTests(BooleanSupplier override) { cached = new Probe(override, OFF); }
    static void resetForTests() { cached = null; }
}
