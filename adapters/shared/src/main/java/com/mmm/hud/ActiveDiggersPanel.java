package com.mmm.hud;

import com.mmm.config.Configs;
import java.util.List;

/** The native panel layout, shared across the different GUI text and item APIs. */
public final class ActiveDiggersPanel {
    public static final int WIDTH = 144;
    private ActiveDiggersPanel() {}

    public interface Background { void fill(int height, int color); }
    public interface Line { void draw(String value, int y, int color); }

    static int capacity(int height, int line, double scale) {
        return Math.max(1, Math.min(8, (int) ((height / scale - 12) / line) - 2));
    }

    public static int height(int count, int height, int line, double scale) {
        int rows = Math.max(1, Math.min(capacity(height, line, scale), count));
        return 8 + (1 + rows + (count > rows ? 1 : 0)) * line;
    }

    public static void draw(List<String> names, int height, int line, double scale, boolean preview,
                            Background background, Line text, Line username) {
        if (names.isEmpty() && !preview) return;
        int rows = capacity(height, line, scale);
        int pages = Math.max(1, (names.size() + rows - 1) / rows);
        int page = preview ? 0 : (int) ((System.currentTimeMillis() / 5000L) % pages);
        if (Configs.Generic.HUD_TEXT_BACKGROUND.getBooleanValue())
            background.fill(height(names.size(), height, line, scale), Configs.getHudBackgroundColor());
        text.draw("Active Diggers", 4, Configs.getHudTitleColor());
        int y = 4 + line;
        int color = Configs.getHudTextColor();
        if (names.isEmpty()) text.draw("No active diggers", y, color);
        for (int i = page * rows; i < Math.min(names.size(), (page + 1) * rows); i++) {
            username.draw(names.get(i), y, color);
            y += line;
        }
        if (pages > 1) text.draw((page + 1) + "/" + pages, y, color);
    }
}
