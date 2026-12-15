package com.mmm.feature;

/** Client animation clock. Never changes the player's actual hand swing or mining state. */
public final class MiningSwing {
    public static final MiningSwing LOCAL = new MiningSwing();
    private int playerId, start, last, duration, speed;
    private Object item;

    public void stop() {
        item = null;
    }

    public void mine(int playerId, Object item, int tick, int duration, int speed) {
        if (speed == 0 || duration <= 0) {
            stop();
            return;
        }
        if (this.playerId != playerId || this.item != item || this.speed != speed
                || this.duration != duration || tick < last
                || (tick > last + 1 && finished(tick, 0))) {
            start = tick;
        }
        this.playerId = playerId;
        this.item = item;
        this.duration = duration;
        this.speed = speed;
        last = tick;
    }

    // A missed block can leave a tick with no swing input. Keep the current stroke
    // until the cycle containing the last mining tick ends, not just until the next tick.
    private boolean finished(int tick, float delta) {
        int rate = 20 + speed;
        long cycle = 20L * duration;
        long elapsed = (last - start + 1L) * rate;
        long end = ((elapsed + cycle - 1) / cycle) * cycle;
        return (tick - start + (double) delta) * rate >= end;
    }

    public float progress(int playerId, Object item, int tick, float delta, float vanilla, int speed) {
        if (this.item == null) return vanilla;
        if (this.playerId != playerId || this.item != item || this.speed != speed || tick < last) {
            stop();
            return vanilla;
        }
        // Finish the last visual stroke after release, without replaying the vanilla tail.
        if (tick > last && finished(tick, delta)) {
            if (tick - last > duration) {
                stop();
                return vanilla;
            }
            return 0;
        }
        double phase = (tick - start + (double) delta) * (20 + speed) / (20.0 * duration);
        return (float) (phase - Math.floor(phase));
    }
}
