package com.mmm.inventory;

import java.util.List;
import java.util.function.Supplier;

/** Layout and actions shared by the native Fabric and LiteLoader widgets. */
public final class AutoFillItemsEditor {
    public interface Widgets {
        Supplier<String> input(int x, int y, int width, String draft);
        String heldItemId();
        void button(int x, int y, int width, String label, boolean active, Runnable click);
        void refresh();
        void done();
        default boolean hasUndyedBox() { return true; }
    }

    private Supplier<String> draft = () -> "";
    private int page;
    private int colorPage;
    private boolean colors;
    private String error = "";

    public void build(Widgets view, int width, int height) {
        int w = Math.min(360, width - 12), x = (width - w) / 2;
        int firstRow = 104, footer = height - 24;
        int rows = Math.max(1, (footer - firstRow) / 22);
        List<String> items = AutoFillItems.items();
        int last = Math.max(0, (items.size() - 1) / rows);
        page = Math.min(page, last);

        view.button(x, 34, w, "Auto Fill Items: " + (AutoFillItems.enabled() ? "ON" : "OFF")
                + (error.isEmpty() ? " (" + items.size() + " listed)" : " | " + error), true, () -> {
            boolean wasEnabled = AutoFillItems.enabled();
            error = AutoFillItems.toggle() == wasEnabled ? "Could not save" : "";
            view.refresh();
        });
        int third = (w - 8) / 3;
        if (colors) {
            buildColors(view, x, w, footer, third);
            return;
        }
        draft = view.input(x, 58, w, draft.get());
        view.button(x, 80, third, "Add ID", true, () -> {
            if (add(draft.get())) draft = () -> "";
            view.refresh();
        });
        view.button(x + third + 4, 80, third, "Add held item", view.heldItemId() != null, () -> {
            add(view.heldItemId());
            view.refresh();
        });
        view.button(x + 2 * (third + 4), 80, w - 2 * (third + 4),
                "Skip colors (" + AutoFillItems.skippedColors().size() + ")", true, () -> {
            String saved = draft.get();
            draft = () -> saved;
            colors = true;
            error = "";
            view.refresh();
        });
        for (int i = page * rows; i < items.size() && i < (page + 1) * rows; i++) {
            String id = items.get(i);
            view.button(x, firstRow + (i % rows) * 22, w, "Remove: " + id, true, () -> {
                error = AutoFillItems.remove(id) ? "" : "Could not remove item";
                view.refresh();
            });
        }
        view.button(x, footer, third, "Previous", page > 0, () -> { page--; view.refresh(); });
        view.button(x + third + 4, footer, third, "Next", page < last, () -> { page++; view.refresh(); });
        view.button(x + 2 * (third + 4), footer, w - 2 * (third + 4), "Done", true, view::done);
    }

    private void buildColors(Widgets view, int x, int w, int footer, int third) {
        int size = AutoFillItems.COLORS.size() - (view.hasUndyedBox() ? 0 : 1);
        int perPage = 2 * Math.max(1, (footer - 80) / 22);
        int last = (size - 1) / perPage;
        colorPage = Math.min(colorPage, last);
        int half = (w - 4) / 2;
        view.button(x, 58, w, "Skipped shulkers open normally", false, () -> {});
        for (int i = 0; i < perPage && colorPage * perPage + i < size; i++) {
            String color = AutoFillItems.COLORS.get(colorPage * perPage + i);
            String name = Character.toUpperCase(color.charAt(0)) + color.substring(1).replace('_', ' ');
            String mode = AutoFillItems.skippedColors().contains(color) ? "Skip" : "Fill";
            view.button(x + i % 2 * (half + 4), 80 + i / 2 * 22, half, name + ": " + mode, true, () -> {
                error = AutoFillItems.toggleColor(color) ? "" : "Could not save";
                view.refresh();
            });
        }
        view.button(x, footer, third, "Previous", colorPage > 0, () -> { colorPage--; view.refresh(); });
        view.button(x + third + 4, footer, third, "Next", colorPage < last, () -> { colorPage++; view.refresh(); });
        view.button(x + 2 * (third + 4), footer, w - 2 * (third + 4), "Back to items", true, () -> {
            colors = false;
            error = "";
            view.refresh();
        });
    }

    private boolean add(String id) {
        boolean added = AutoFillItems.add(id);
        if (added) page = Integer.MAX_VALUE;
        error = added ? "" : "ID invalid, already listed, or not saved";
        return added;
    }
}
