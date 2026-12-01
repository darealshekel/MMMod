package com.mmm.tags;

import com.mmm.sync.SupporterRoles;
import net.minecraft.text.MutableText;
import net.minecraft.text.Text;

/** The active-only tab path has a server-styled name, not the plain username used by the HUD. */
public final class ActiveDiggerTabName
{
    private ActiveDiggerTabName() {}

    public static Text colorUsername(String username, Text displayed)
    {
        var role = SupporterRoles.styleFor(username);
        if (role == SupporterRoles.Style.NONE || username.length() > 16) return displayed;
        MutableText result = TierNameFormatter.appendUsername(Text.empty(), username, displayed, role, true);
        return result == null ? displayed : result;
    }
}
