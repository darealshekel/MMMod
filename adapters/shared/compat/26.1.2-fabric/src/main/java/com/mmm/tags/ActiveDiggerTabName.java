package com.mmm.tags;

import com.mmm.sync.SupporterRoles;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Component;

/** The active-only tab path has a server-styled name, not the plain username used by the HUD. */
public final class ActiveDiggerTabName
{
    private ActiveDiggerTabName() {}

    public static Component colorUsername(String username, Component displayed)
    {
        var role = SupporterRoles.styleFor(username);
        if (role == SupporterRoles.Style.NONE || username.length() > 16) return displayed;
        MutableComponent result = TierNameFormatter.appendUsername(Component.empty(), username, displayed, role, true);
        return result == null ? displayed : result;
    }
}
