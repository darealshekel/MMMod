package com.mmm.tags;

import com.mmm.sync.SupporterRoles;
import java.util.IdentityHashMap;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;

public final class AnimatedNameColor {
    private record Sample(SupporterRoles.Style role, double x) {
        int rgb(long ms) {
            if (role == SupporterRoles.Style.GOLD) {
                double t = Math.floorMod(ms, 6400L) * (2 * Math.PI / 6400);
                return role.rgbAt(x / 2.2 + (1 - 1 / 2.2) * (1 - Math.cos(t)) / 2);
            }
            // The cyan stops at 0% and 75% coincide: wrap there without a visible cut.
            return role.rgbAt((x / 2.4 + Math.floorMod(ms, 4000L) * (.75 / 4000)) % .75);
        }
    }

    // Identity is intentional: an ordinary team color with the same RGB must never animate.
    private static final IdentityHashMap<TextColor, Sample> SAMPLES = new IdentityHashMap<>();
    private static final TextColor[][][] MARKERS = new TextColor[SupporterRoles.Style.values().length][17][];
    static {
        for (var role : new SupporterRoles.Style[]{SupporterRoles.Style.CYAN, SupporterRoles.Style.GOLD}) {
            for (int length = 1; length <= 16; length++) {
                TextColor[] row = MARKERS[role.ordinal()][length] = new TextColor[length];
                for (int i = 0; i < length; i++) {
                    double x = (double)i / Math.max(1, length - 1);
                    row[i] = TextColor.fromRgb(role.rgbAt(x));
                    SAMPLES.put(row[i], new Sample(role, x));
                }
            }
        }
    }
    private AnimatedNameColor() {}

    static TextColor marker(SupporterRoles.Style role, int index, int length) {
        return MARKERS[role.ordinal()][length][index];
    }

    public static Text username(String name) {
        var role = SupporterRoles.styleFor(name);
        if (role == SupporterRoles.Style.NONE || name.isEmpty() || name.length() > 16) return Text.literal(name);
        MutableText result = Text.empty();
        for (int i = 0; i < name.length(); i++) {
            var color = marker(role, i, name.length());
            result.append(Text.literal(name.substring(i,i+1)).styled(s -> s.withColor(color)));
        }
        return result;
    }

    public static int drawRgb(TextColor color, int vanillaRgb) {
        var sample = SAMPLES.get(color);
        return sample == null ? vanillaRgb : sample.rgb(System.nanoTime() / 1_000_000L);
    }

    public static int rgbAt(TextColor color, long millis) {
        var sample = SAMPLES.get(color);
        return sample == null ? color.getRgb() : sample.rgb(millis);
    }
}
