package com.mmm.tracker;

/** Optional Tweakeroo integration. Query live settings for each completed break, not at session start. */
public final class FastLeftClickGuard
{
    private FastLeftClickGuard() {}

    public static boolean blocksMining(boolean attackEligible, boolean creative, boolean nonEmptyHand, boolean toolRestricted)
    {
        return blocksMining(TweakerooFastLeftClick.probe(), attackEligible, creative, nonEmptyHand, toolRestricted);
    }

    static boolean blocksMining(TweakerooFastLeftClick.Probe probe, boolean attackEligible,
                                boolean creative, boolean nonEmptyHand, boolean toolRestricted)
    {
        if (!probe.enabled.getAsBoolean()) return false;
        if (probe.allowTools == null) return true;
        return FastLeftClickPolicy.skipsBreak(attackEligible, creative, nonEmptyHand, toolRestricted,
                probe.allowTools.getAsBoolean());
    }
}
