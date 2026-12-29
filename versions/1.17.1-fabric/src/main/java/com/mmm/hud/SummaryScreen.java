package com.mmm.hud;

import com.mmm.storage.SessionData;
import com.mmm.ui.BoardChrome;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.client.gui.screen.Screen;
import com.mmm.compat.ButtonWidget;
import net.minecraft.util.registry.Registry;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

public class SummaryScreen extends SummaryReport implements BoardChrome.Page {
    public SummaryScreen(SessionData session, Screen parent) {
        this(session, parent, resolveWorldName());
    }

    public SummaryScreen(SessionData session, Screen parent, String worldName) {
        super(session, parent, worldName, "Session Summary", true);
    }

    public SummaryScreen(SessionData session, Screen parent, String worldName, String heading) {
        super(session, parent, worldName, heading, false);
    }

    public static SummaryScreen worldExit(SessionData session, Screen parent, String worldName) {
        return new SummaryScreen(session, parent, worldName, "Session Summary");
    }

    static Text literal(String value) {
        return new net.minecraft.text.LiteralText(value);
    }

    static ButtonWidget button(String label, int x, int y, int w, int h, Runnable action) {
        return ButtonWidget.builder(literal(label), b -> action.run()).dimensions(x, y, w, h).build();
    }

    static Block resolveBlock(String id) {
        Identifier key = Identifier.tryParse(id);
        Block block = key == null ? null : Registry.BLOCK.get(key);
        return block == null || block == Blocks.AIR ? Blocks.STONE : block;
    }
}
