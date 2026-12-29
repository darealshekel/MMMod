package com.mmm.flight;

import static java.lang.Math.*;

/** Both shots use one break clock. Only the flyover changes the camera. */
final class FlightTimeline {
    static final float REVEAL = .08f;
    private static final float SETTLE = .32f, PULLBACK = 1.85f, WIPE = .62f, HOLD = .36f;
    final float duration, wideStart, wideDuration, end;

    FlightTimeline(int steps) {
        // Short digs retain their original timing. Scale to a 14s flight at 200k.
        float extra = (float)min(8,6*log1p(max(0,steps-1600)/19840.0)/log(11));
        duration = steps < 2 ? 0 : (float)min(8, max(steps / 200.0, .72 + .48*log1p(steps))) + extra;
        wideStart = REVEAL + duration + SETTLE + PULLBACK;
        wideDuration = duration == 0 ? 0 : clamp(duration*.54f,1.2f,3.6f+1.4f*extra/6);
        end = max(5.4f, wideStart + WIPE + HOLD + wideDuration + SETTLE);
    }

    static final class Frame {
        private final float elapsed, duration, pull, dive, wipe;
        private final boolean wide;
        Frame(float elapsed, float duration, float pull, float dive, float wipe, boolean wide) {
            this.elapsed = elapsed;
            this.duration = duration;
            this.pull = pull;
            this.dive = dive;
            this.wipe = wipe;
            this.wide = wide;
        }
        float elapsed() { return elapsed; }
        float duration() { return duration; }
        float pull() { return pull; }
        float dive() { return dive; }
        float wipe() { return wipe; }
        boolean wide() { return wide; }
        float progress() { return duration == 0 ? 1 : clamp(elapsed/duration,0,1); }
    }

    private static float clamp(float n, float low, float high) { return max(low,min(high,n)); }

    Frame frame(float time, boolean before) {
        if (time >= end) return new Frame(before ? -1 : duration+1, duration, 1, 0, 1, false);
        if (wideDuration > 0 && time >= wideStart) {
            float wide = time - wideStart;
            return new Frame(wide-WIPE-HOLD, wideDuration, 1, 0, ease(wide/WIPE), true);
        }
        float elapsed = time - REVEAL;
        float pull = ease((elapsed-duration-SETTLE)/PULLBACK);
        float dive = 0;
        if (elapsed > 0 && elapsed < duration) {
            float fraction = elapsed/duration;
            float ramp = min(.12f,.18f/duration), u = min(fraction,1-fraction);
            float distance = (u < ramp ? u*u/(2*ramp) : u - ramp*.5f)/(1-ramp);
            float track = fraction < .5f ? distance : 1-distance;
            // Slow through the mid-run dive, recovering the time on either side.
            dive = ease((.225f-abs(track-.5f))/.185f) * ease((duration-2)/2);
            float delay = ease((track-.34f)/.32f);
            elapsed = duration * (track + .17f * (track-delay) * ease((duration-2)/2));
        }
        return new Frame(elapsed,duration,pull,dive,1,false);
    }

    private static float ease(float t) {
        t = clamp(t,0,1);
        return t*t*(3f-2f*t);
    }
}
