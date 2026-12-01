package com.mmm.tags;

import com.mmm.sync.SupporterRoles;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.text.Formatting;
import net.minecraft.text.LiteralText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;

public final class LegacyNameFormatter {
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_]+");
    private static final String DIVIDER = new String(" | ");
    private LegacyNameFormatter() {}

    static String displayedName(Text original, Map<String, String> known) {
        String found = "";
        var tokens = TOKEN.matcher(Formatting.strip(original.getString()));
        while (tokens.find()) {
            String name = known.get(PlayerTagPayload.normalize(tokens.group()));
            if (name == null) continue;
            if (!found.isEmpty()) return "";
            found = name;
        }
        return found;
    }

    public static Text active(String username, Text original) {
        var result = format(username, original, null, SupporterRoles.styleFor(username), true);
        return result == null ? original : result;
    }

    static Text format(String username, Text original, PlayerTagData tag, SupporterRoles.Style role, boolean keepAffixes) {
        if (username == null || username.length() > 16 || (tag == null && role == SupporterRoles.Style.NONE)) return null;
        var tokens = TOKEN.matcher(Formatting.strip(original.getString()));
        int start = -1;
        while (tokens.find()) {
            if (!tokens.group().equalsIgnoreCase(username)) continue;
            if (start >= 0) return null;
            start = tokens.start();
        }
        if (start < 0) return null;
        Text result = new LiteralText("");
        if (tag != null) {
            result.append(new LiteralText(PlayerTagPayload.formatBlocks(tag.totalBlocks()))
                    .setStyle(LegacyNameColor.solid(new Style(), tag.colorRgb())));
            result.append(new LiteralText(DIVIDER).setStyle(LegacyNameColor.solid(new Style(), 0x777777)));
        }
        int offset = 0;
        for (Text part : original) {
            String content = part.getContent();
            if (content == DIVIDER) return null; // LiteralText.copy retains our divider identity.
            Style base = part.getStyle().deepCopy(), style = base;
            for (int j = 0; j < content.length(); j++) {
                char ch = content.charAt(j);
                if (ch == '\u00a7' && j + 1 < content.length()) {
                    char code = Character.toLowerCase(content.charAt(j + 1));
                    if ("0123456789abcdefklmnor".indexOf(code) >= 0) {
                        style = inline(style, base, code); j++; continue;
                    }
                }
                int i = offset++ - start;
                boolean name = i >= 0 && i < username.length();
                if (name || keepAffixes) result.append(new LiteralText(String.valueOf(ch)).setStyle(
                        name && role != SupporterRoles.Style.NONE ? LegacyNameColor.animated(style, role, i, username.length()) : style.deepCopy()));
            }
        }
        return result;
    }

    private static Style inline(Style current, Style base, char code) {
        int color = Character.digit(code, 16);
        if (color >= 0 || code == 'r') return base.deepCopy().setColor(color < 0 ? null : Formatting.byId(color))
                .setBold(false).setItalic(false).setUnderlined(false).setStrikethrough(false).setObfuscated(false);
        Style next = current.copy();
        return switch (code) {
            case 'l' -> next.setBold(true);
            case 'o' -> next.setItalic(true);
            case 'n' -> next.setUnderlined(true);
            case 'm' -> next.setStrikethrough(true);
            default -> next.setObfuscated(true);
        };
    }
}
