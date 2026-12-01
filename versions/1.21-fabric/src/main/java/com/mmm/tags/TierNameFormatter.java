package com.mmm.tags;

import com.mmm.sync.SupporterRoles;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import net.minecraft.text.TextVisitFactory;

final class TierNameFormatter
{
    private static final Pattern NAME_TOKEN = Pattern.compile("[A-Za-z0-9_]+");
    private static final Text DIVIDER = Text.literal(" | ").styled(style -> style.withColor(0x777777));

    private TierNameFormatter() {}

    static String findDisplayedUsername(Text original, Map<String, String> names)
    {
        String found = "";
        Matcher tokens = NAME_TOKEN.matcher(TextVisitFactory.removeFormattingCodes(original));
        while (tokens.find())
        {
            String candidate = names.get(PlayerTagPayload.normalize(tokens.group()));
            if (candidate == null) continue;
            if (!found.isEmpty()) return "";
            found = candidate;
        }
        return found;
    }

    static MutableText format(PlayerTagData tag, String username, Text original)
    {
        return format(tag, username, original, SupporterRoles.styleFor(username));
    }

    static MutableText format(PlayerTagData tag, String username, Text original, SupporterRoles.Style roleStyle)
    {
        // Team, tab and chat hooks can see the same name in succession. Identify our
        // own separator by content identity (also survives Text.copy), not by its label.
        if (alreadyDecorated(original)) return null;
        boolean hasGradient = roleStyle != SupporterRoles.Style.NONE;
        if (tag == null && !hasGradient) return null;
        MutableText result = Text.empty();
        if (tag != null) result.append(Text.literal(PlayerTagPayload.formatBlocks(tag.totalBlocks()))
                        .styled(style -> style.withColor(tag.colorRgb())))
                .append(DIVIDER.copy());

        return appendUsername(result, username, original, roleStyle, false);
    }

    static MutableText appendUsername(MutableText result, String username, Text original,
                                      SupporterRoles.Style roleStyle, boolean keepAffixes)
    {
        Matcher tokens = NAME_TOKEN.matcher(TextVisitFactory.removeFormattingCodes(original));
        int start = -1;
        while (tokens.find())
        {
            if (!tokens.group().equalsIgnoreCase(username)) continue;
            if (start != -1) return null;
            start = tokens.start();
        }
        if (start == -1) return null;
        final int begin = start, end = begin + username.length();
        int[] offset = {0};
        TextVisitFactory.visitFormatted(original, Style.EMPTY, (ignored, style, cp) -> {
            int i = offset[0];
            offset[0] += Character.charCount(cp);
            if (i >= begin && i < end) {
                if (roleStyle != SupporterRoles.Style.NONE) {
                    TextColor marker = AnimatedNameColor.marker(roleStyle, i - begin, username.length());
                    // Style.withColor reuses the original Style for equal RGB values.
                    if (marker.equals(style.getColor()) && marker != style.getColor()) style = style.withColor((TextColor)null);
                    style = style.withColor(marker);
                }
                result.append(Text.literal(Character.toString(cp)).setStyle(style));
            } else if (keepAffixes) {
                result.append(Text.literal(Character.toString(cp)).setStyle(style));
            }
            return keepAffixes || offset[0] < end;
        });
        return result;
    }

    private static boolean alreadyDecorated(Text text)
    {
        if (text.getContent() == DIVIDER.getContent()) return true;
        for (Text child : text.getSiblings())
            if (alreadyDecorated(child)) return true;
        return false;
    }

}
