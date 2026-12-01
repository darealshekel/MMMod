package com.mmm.tags;

import com.mmm.sync.SupporterRoles;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.TextColor;
import net.minecraft.util.StringDecomposer;

final class TierNameFormatter
{
    private static final Pattern NAME_TOKEN = Pattern.compile("[A-Za-z0-9_]+");
    private static final Component DIVIDER = Component.literal(" | ").withStyle(style -> style.withColor(0x777777));

    private TierNameFormatter() {}

    static String findDisplayedUsername(Component original, Map<String, String> names)
    {
        String found = "";
        Matcher tokens = NAME_TOKEN.matcher(StringDecomposer.getPlainText(original));
        while (tokens.find())
        {
            String candidate = names.get(PlayerTagPayload.normalize(tokens.group()));
            if (candidate == null) continue;
            if (!found.isEmpty()) return "";
            found = candidate;
        }
        return found;
    }

    static MutableComponent format(PlayerTagData tag, String username, Component original)
    {
        return format(tag, username, original, SupporterRoles.styleFor(username));
    }

    static MutableComponent format(PlayerTagData tag, String username, Component original, SupporterRoles.Style roleStyle)
    {
        // Team, tab and chat hooks can see the same name in succession. Identify our
        // own separator by content identity (also survives Component.copy), not by its label.
        if (alreadyDecorated(original)) return null;
        boolean hasGradient = roleStyle != SupporterRoles.Style.NONE;
        if (tag == null && !hasGradient) return null;
        MutableComponent result = Component.empty();
        if (tag != null) result.append(Component.literal(PlayerTagPayload.formatBlocks(tag.totalBlocks()))
                        .withStyle(style -> style.withColor(tag.colorRgb())))
                .append(DIVIDER.copy());

        return appendUsername(result, username, original, roleStyle, false);
    }

    static MutableComponent appendUsername(MutableComponent result, String username, Component original,
                                      SupporterRoles.Style roleStyle, boolean keepAffixes)
    {
        Matcher tokens = NAME_TOKEN.matcher(StringDecomposer.getPlainText(original));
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
        StringDecomposer.iterateFormatted(original, Style.EMPTY, (ignored, style, cp) -> {
            int i = offset[0];
            offset[0] += Character.charCount(cp);
            if (i >= begin && i < end) {
                if (roleStyle != SupporterRoles.Style.NONE) {
                    TextColor marker = AnimatedNameColor.marker(roleStyle, i - begin, username.length());
                    // Style.withColor reuses the original Style for equal RGB values.
                    if (marker.equals(style.getColor()) && marker != style.getColor()) style = style.withColor((TextColor)null);
                    style = style.withColor(marker);
                }
                result.append(Component.literal(Character.toString(cp)).setStyle(style));
            } else if (keepAffixes) {
                result.append(Component.literal(Character.toString(cp)).setStyle(style));
            }
            return keepAffixes || offset[0] < end;
        });
        return result;
    }

    private static boolean alreadyDecorated(Component text)
    {
        if (text.getContents() == DIVIDER.getContents()) return true;
        for (Component child : text.getSiblings())
            if (alreadyDecorated(child)) return true;
        return false;
    }

}
