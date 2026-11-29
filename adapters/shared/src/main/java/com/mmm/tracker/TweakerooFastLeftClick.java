package com.mmm.tracker;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.BooleanSupplier;

/**
 * Reads Tweakeroo's "Fast Left Click" toggle through reflection, so MMM needs no compile-time
 * dependency on Tweakeroo. Returns false when Tweakeroo is absent, when its config API changed,
 * or after the first reflection failure (the probe then stays disabled for the session).
 */
public final class TweakerooFastLeftClick
{
    static final String FEATURE_TOGGLE_CLASS = "fi.dy.masa.tweakeroo.config.FeatureToggle";
    static final String FAST_LEFT_CLICK_FIELD = "TWEAK_FAST_LEFT_CLICK";

    private static volatile BooleanSupplier testOverride;
    private static volatile boolean disabled;
    private static volatile Object toggle;
    private static volatile Method getBooleanValue;

    private TweakerooFastLeftClick()
    {
    }

    /** True while Tweakeroo's Fast Left Click toggle is on. */
    public static boolean isActive()
    {
        BooleanSupplier override = testOverride;
        if (override != null)
        {
            return override.getAsBoolean();
        }
        if (disabled)
        {
            return false;
        }
        try
        {
            if (getBooleanValue == null)
            {
                Class<?> featureToggle = Class.forName(FEATURE_TOGGLE_CLASS);
                Field field = featureToggle.getField(FAST_LEFT_CLICK_FIELD);
                Object value = field.get(null);
                Method method = value.getClass().getMethod("getBooleanValue");
                toggle = value;
                getBooleanValue = method;
            }
            return Boolean.TRUE.equals(getBooleanValue.invoke(toggle));
        }
        catch (ReflectiveOperationException | LinkageError | RuntimeException error)
        {
            // Not installed (ClassNotFoundException) or an incompatible Tweakeroo version.
            disabled = true;
            return false;
        }
    }

    /** True when the reflection probe found Tweakeroo's toggle. */
    public static boolean isAvailable()
    {
        if (testOverride != null)
        {
            return true;
        }
        isActive();
        return disabled == false && getBooleanValue != null;
    }

    static void setOverrideForTests(BooleanSupplier override)
    {
        testOverride = override;
    }

    static void resetForTests()
    {
        testOverride = null;
        disabled = false;
        toggle = null;
        getBooleanValue = null;
    }
}
