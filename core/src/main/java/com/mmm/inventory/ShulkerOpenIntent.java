package com.mmm.inventory;

import java.util.function.LongSupplier;

/** One client-thread transaction per play connection. Open packets do not carry a block position. */
public final class ShulkerOpenIntent {
    public interface Owner {
        ShulkerOpenIntent mmm$shulkerIntent();
    }

    private static final long TIMEOUT_NANOS = 2_000_000_000L;
    private final LongSupplier nanoTime;
    private Object clickedPlayer;
    private Object clickedWorld;
    private String clickedBlock;
    private long startedAt;
    private int menuId;
    private AutoFillItems.Container box;

    public ShulkerOpenIntent() { this(System::nanoTime); }

    ShulkerOpenIntent(LongSupplier nanoTime) { this.nanoTime = nanoTime; }

    public void clear() {
        clickedPlayer = null;
        clickedWorld = null;
        clickedBlock = null;
        box = null;
    }

    public void click(Object player, Object world, String blockId) {
        clear();
        if (AutoFillItems.skipsBox(blockId)) return;
        clickedBlock = blockId;
        clickedPlayer = player;
        clickedWorld = world;
        startedAt = nanoTime.getAsLong();
    }

    public boolean consumeClick(Object player, Object world) {
        boolean matched = player != null && player == clickedPlayer && world == clickedWorld
                && nanoTime.getAsLong() - startedAt < TIMEOUT_NANOS && !AutoFillItems.skipsBox(clickedBlock);
        clear();
        return matched && AutoFillItems.enabled() && AutoFillItems.hasItems();
    }

    public void awaitContents(int id, AutoFillItems.Container container) {
        menuId = id;
        box = container;
        startedAt = nanoTime.getAsLong();
    }

    public boolean awaitingContents(int id) {
        if (box == null) return false;
        if (nanoTime.getAsLong() - startedAt >= TIMEOUT_NANOS
                || !AutoFillItems.enabled() || !AutoFillItems.hasItems() || !box.current()) {
            clear();
            return false;
        }
        return id == menuId;
    }

    public void contents(int id, int count) {
        if (!awaitingContents(id)) return;
        AutoFillItems.Container first = box;
        clear();
        if (count == first.slotCount()) AutoFillItems.transferAndClose(first);
    }
}
