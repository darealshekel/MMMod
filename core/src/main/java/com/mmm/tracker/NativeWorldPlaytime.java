package com.mmm.tracker;

import com.mmm.config.PlaytimeFormat;

/** A server connection owns its native baseline; reconnects never inherit another world's clock. */
public final class NativeWorldPlaytime {
    public interface Source {
        NativeWorldPlaytime mmm$worldPlaytime();
    }

    private PlaytimeState clock;

    public void observe(Integer ticks, long nowNanos) {
        if (ticks == null || ticks < 0) return; // Partial stat packets need not include playtime.
        if (clock == null) {
            clock = new PlaytimeState();
            clock.enter("current", nowNanos);
        }
        clock.observeVanilla(ticks);
    }

    public static void tick(Object connection, boolean playing, long nowNanos) {
        if (connection instanceof Source source) {
            PlaytimeState state = source.mmm$worldPlaytime().clock;
            if (state != null) state.tick(nowNanos, playing);
        }
    }

    public static String label(Object connection, PlaytimeFormat format) {
        PlaytimeState state = connection instanceof Source source ? source.mmm$worldPlaytime().clock : null;
        return "World Playtime: " + (state == null ? "Unavailable" : format.format(state.worldMillis()));
    }
}
