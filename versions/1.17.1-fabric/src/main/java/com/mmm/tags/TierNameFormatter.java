package com.mmm.tags;

import com.mmm.sync.SupporterRoles;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.text.LiteralText;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import net.minecraft.text.TranslatableText;
import net.minecraft.client.font.TextVisitFactory;

final class TierNameFormatter
{
    private static final Pattern NAME_TOKEN = Pattern.compile("[A-Za-z0-9_]+");
    private static final Text DIVIDER = new LiteralText(" | ").styled(style -> style.withColor(0x777777));

    private TierNameFormatter() {}

    // Legacy chat has no Decoration.Parameter.SENDER hook. Use the translation's
    // sender slot, never a matching name from the message body or team label.
    static MutableText chatSender(Text original, Function<Text, MutableText> decorate)
    {
        if (!(original instanceof TranslatableText chat)) return null;
        int index = switch (chat.getKey()) {
            case "chat.type.text", "chat.type.announcement", "chat.type.emote", "commands.message.display.incoming" -> 0;
            case "chat.type.team.text", "chat.type.team.sent" -> 1;
            default -> -1;
        };
        Object[] args = chat.getArgs();
        if (index < 0 || args.length <= index + 1) return null;
        Text sender = args[index] instanceof Text text ? text
                : args[index] instanceof String s ? new LiteralText(s) : null;
        if (sender == null || !PlayerTagPayload.isMinecraftUsername(sender.getString())) return null;
        MutableText decorated = decorate.apply(sender);
        if (decorated == null) return null;
        Object[] replacement = args.clone();
        replacement[index] = decorated;
        MutableText result = new TranslatableText(chat.getKey(), replacement).setStyle(chat.getStyle());
        for (Text sibling : chat.getSiblings()) result.append(sibling);
        return result;
    }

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
        // own separator by its private color identity, not just its visible label.
        if (alreadyDecorated(original)) return null;
        boolean hasGradient = roleStyle != SupporterRoles.Style.NONE;
        if (tag == null && !hasGradient) return null;
        MutableText result = new LiteralText("");
        if (tag != null) result.append(new LiteralText(PlayerTagPayload.formatBlocks(tag.totalBlocks()))
                        .styled(style -> style.withColor(tag.colorRgb())))
                .append(DIVIDER.shallowCopy());

        return appendUsername(result, username, original, roleStyle);
    }

    private static MutableText appendUsername(MutableText result, String username, Text original,
                                      SupporterRoles.Style roleStyle)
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
                result.append(new LiteralText(Character.toString(cp)).setStyle(style));
            }
            return offset[0] < end;
        });
        return result;
    }

    private static boolean alreadyDecorated(Text text)
    {
        if (text.getStyle().getColor() == DIVIDER.getStyle().getColor() && " | ".equals(text.asString())) return true;
        for (Text child : text.getSiblings())
            if (alreadyDecorated(child)) return true;
        return false;
    }

}
