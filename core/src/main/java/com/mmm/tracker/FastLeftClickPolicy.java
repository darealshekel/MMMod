package com.mmm.tracker;

/** The runtime adapter supplies the same main-hand tool classification as Tweakeroo. */
public final class FastLeftClickPolicy
{
    private FastLeftClickPolicy() {}

    public static boolean skipsBreak(boolean enabled, boolean creative, boolean nonEmptyHand,
                                     boolean restrictedTool, boolean allowTools)
    {
        return enabled && (creative || !nonEmptyHand || !restrictedTool || allowTools);
    }
}
