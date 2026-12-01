package com.mmm.timer;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Predicate;

/** Client-thread ledger of completed predictions awaiting vanilla reconciliation. */
final class ConfirmedBreaks<K, V> {
    private final Map<K, Entry<V>> pending = new LinkedHashMap<>();
    private final Predicate<V> tracked;
    private int trackedCount;
    private long nextExpiry = Long.MAX_VALUE;
    private Object world;

    ConfirmedBreaks() { this(null); }
    ConfirmedBreaks(Predicate<V> tracked) { this.tracked = tracked; }

    void completed(Object world, K position, V value, long now) {
        expire(world, now);
        forget(pending.remove(position));
        boolean marked = tracked != null && tracked.test(value);
        if (marked) trackedCount++;
        pending.put(position, new Entry<>(value, now, marked));
        nextExpiry = Math.min(nextExpiry, now + 30001L);
        if (pending.size() > 2048) forget(pending.remove(pending.keySet().iterator().next()));
    }

    V confirm(Object world, K position, boolean accepted, long now) {
        expire(world, now);
        Entry<V> entry = pending.remove(position);
        forget(entry);
        return accepted && entry != null ? entry.value() : null;
    }

    void expire(Object currentWorld, long now) {
        if (world != currentWorld) {
            clear();
            world = currentWorld;
        }
        if (now < nextExpiry) return;
        nextExpiry = Long.MAX_VALUE;
        var it = pending.values().iterator();
        while (it.hasNext()) {
            Entry<V> entry = it.next();
            if (now - entry.completedAt() > 30000L) {
                forget(entry);
                it.remove();
            } else {
                nextExpiry = Math.min(nextExpiry, entry.completedAt() + 30001L);
            }
        }
    }

    private void forget(Entry<V> entry) { if (entry != null && entry.marked()) trackedCount--; }
    void clear() { pending.clear(); world = null; trackedCount = 0; nextExpiry = Long.MAX_VALUE; }
    boolean hasTracked() { return trackedCount != 0; }
    int size() { return pending.size(); }
    private record Entry<V>(V value, long completedAt, boolean marked) {}
}
