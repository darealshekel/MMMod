package com.mmm.tags;

import com.mmm.sync.SupporterRoles;
import net.minecraft.text.Style;

/** 1.12 flattens components before layout. Carry a sample in zero-width vanilla
 * formatting pairs so cached chat, width measurement and shadow passes agree. */
public final class LegacyNameColor extends Style {
    private static final String PREFIX = "\u00a7R\u00a7r\u00a7R";
    private final String marker;

    private LegacyNameColor(Style source, String marker) {
        this.marker = marker;
        setColor(source.getColor()); setBold(source.isBold()); setItalic(source.isItalic());
        setObfuscated(source.isObfuscated()); setStrikethrough(source.isStrikethrough());
        setUnderlined(source.isUnderlined()); setClickEvent(source.getClickEvent());
        setHoverEvent(source.getHoverEvent()); setInsertion(source.getInsertion());
    }

    static Style animated(Style style, SupporterRoles.Style role, int i, int length) {
        return new LegacyNameColor(style, PREFIX + pair(i) + pair(length - 1)
                + (role == SupporterRoles.Style.GOLD ? "\u00a76" : "\u00a7B"));
    }

    static Style solid(Style style, int rgb) {
        StringBuilder marker = new StringBuilder(PREFIX);
        for (int shift = 20; shift >= 0; shift -= 4) marker.append(pair((rgb >> shift) & 15));
        return new LegacyNameColor(style, marker + "\u00a7F");
    }

    private static String pair(int nibble) { return "\u00a7" + Character.forDigit(nibble, 16); }

    @Override public Style copy() { return new LegacyNameColor(this, marker); }
    @Override public Style deepCopy() { return copy(); }
    @Override public String asString() {
        return marker + (isBold() ? "\u00a7l" : "") + (isItalic() ? "\u00a7o" : "")
                + (isUnderlined() ? "\u00a7n" : "") + (isStrikethrough() ? "\u00a7m" : "")
                + (isObfuscated() ? "\u00a7k" : "");
    }

    /** Return -1 for ordinary server formatting, even if its RGB equals a role color. */
    public static int rgb(String line, int glyph, long millis) {
        int end = glyph;
        while (end >= 2 && line.charAt(end - 2) == '\u00a7' && "klmno".indexOf(line.charAt(end - 1)) >= 0) end -= 2;
        if (end < 12 || line.charAt(end - 2) != '\u00a7') return -1;
        char kind = line.charAt(end - 1);
        int digits = kind == 'F' ? 6 : kind == 'B' || kind == '6' ? 2 : 0;
        int start = end - 2 - digits * 2;
        if (digits == 0 || !line.startsWith(PREFIX, start - PREFIX.length())) return -1;
        int value = 0;
        for (int j = start; j < end - 2; j += 2) {
            int n = Character.digit(line.charAt(j + 1), 16);
            if (line.charAt(j) != '\u00a7' || n < 0) return -1;
            value = value * 16 + n;
        }
        if (digits == 6) return value;
        int index = value >> 4, last = value & 15;
        if (index > last) return -1;
        var role = kind == 'B' ? SupporterRoles.Style.CYAN : SupporterRoles.Style.GOLD;
        return role.animatedRgb((double)index / Math.max(1, last), millis);
    }
}
