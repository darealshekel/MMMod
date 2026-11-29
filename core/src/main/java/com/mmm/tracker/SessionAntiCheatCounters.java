package com.mmm.tracker;

import com.google.gson.JsonObject;

/**
 * Per-session anti-cheat counters sent to the website as {@code session.anti_cheat}.
 *
 * <ul>
 *   <li>Fast left click: blocks broken while Tweakeroo's Fast Left Click toggle is on. The website
 *       removes them from manual totals; leaving FLC on for 30+ minutes flags the session.</li>
 *   <li>No-click: blocks broken while the attack key is not held and FLC is off. An abnormal share
 *       flags the session for admin review.</li>
 * </ul>
 *
 * The website derives the flags from these counters, so the client sends counts only.
 * Not thread-safe: call from the client thread.
 */
public final class SessionAntiCheatCounters
{
    /** Gaps longer than this between FLC samples are not counted as FLC time (game paused, tabbed out). */
    static final long MAX_SAMPLE_GAP_MS = 5_000L;

    private long fastLeftClickBlocks;
    private long noClickBlocks;
    private long fastLeftClickActiveMs;
    private long lastSampleMs = -1L;
    private boolean lastSampleActive;

    /** Records one broken block. */
    public void recordBreak(boolean attackKeyHeld, boolean fastLeftClickActive)
    {
        if (fastLeftClickActive)
        {
            fastLeftClickBlocks++;
        }
        else if (attackKeyHeld == false)
        {
            noClickBlocks++;
        }
    }

    /** Samples the FLC toggle (e.g. every client tick) to measure how long it stays on. */
    public void sampleFastLeftClick(boolean fastLeftClickActive, long nowMs)
    {
        if (lastSampleMs >= 0L && lastSampleActive)
        {
            long elapsed = nowMs - lastSampleMs;
            if (elapsed > 0L && elapsed <= MAX_SAMPLE_GAP_MS)
            {
                fastLeftClickActiveMs += elapsed;
            }
        }
        lastSampleMs = nowMs;
        lastSampleActive = fastLeftClickActive;
    }

    public void reset()
    {
        fastLeftClickBlocks = 0L;
        noClickBlocks = 0L;
        fastLeftClickActiveMs = 0L;
        lastSampleMs = -1L;
        lastSampleActive = false;
    }

    public long fastLeftClickBlocks()
    {
        return fastLeftClickBlocks;
    }

    public long noClickBlocks()
    {
        return noClickBlocks;
    }

    public long fastLeftClickActiveSeconds()
    {
        return fastLeftClickActiveMs / 1000L;
    }

    /** The {@code session.anti_cheat} object for the sync payload. */
    public JsonObject toJson()
    {
        JsonObject json = new JsonObject();
        json.addProperty("fast_left_click_blocks", fastLeftClickBlocks);
        json.addProperty("no_click_blocks", noClickBlocks);
        json.addProperty("fast_left_click_active_seconds", fastLeftClickActiveSeconds());
        return json;
    }
}
