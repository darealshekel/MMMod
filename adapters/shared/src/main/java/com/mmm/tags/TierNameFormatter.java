package com.mmm.tags;

import java.util.Map;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;

final class TierNameFormatter
{
    private TierNameFormatter() {}

    static String findDisplayedUsername(Text original, Map<String, String> names)
    {
        return PlayerTagPayload.findKnownUsername(original.getString(), names.values());
    }

    static MutableText format(PlayerTagData tag, String username, Text original)
    {
        if (tag == null) return null;
        return Text.empty().setStyle(original.getStyle())
                .append(Text.literal(PlayerTagPayload.formatBlocks(tag.totalBlocks()))
                        .styled(style -> style.withColor(tag.colorRgb())))
                .append(Text.literal(" | ").styled(style -> style.withColor(0x777777)))
                .append(Text.literal(username).setStyle(original.getStyle().withColor(0xFFFFFF)));
    }
}
