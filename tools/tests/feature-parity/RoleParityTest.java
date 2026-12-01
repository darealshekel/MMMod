package com.mmm.sync;

import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RoleParityTest {
    @Test void normalizedRolesOptOutAndExpiry() throws Exception {
        var roles = SupporterRoles.parseRoles("""
                {"roles":{" MinEr7 ":"supporter","Plus":"supporter_plus","Boss":"owner",
                "Staff":"admin","5HEKEL":"owner","other":"unknown","bad":42}}
                """);
        assertEquals(5, roles.size());
        assertThrows(RuntimeException.class, () -> SupporterRoles.parseRoles("{\"roles\":[]}"));
        // Seed only the cache boundary in this disposable JVM. No refresh or website requests.
        var cache = SupporterRoles.class.getDeclaredField("snapshot");
        cache.setAccessible(true);
        var ctor = cache.getType().getDeclaredConstructor(Map.class, long.class);
        ctor.setAccessible(true);
        cache.set(null, ctor.newInstance(roles, System.nanoTime()));
        assertEquals(SupporterRoles.Style.CYAN, SupporterRoles.styleFor(" MINER7 "));
        assertEquals(SupporterRoles.Style.GOLD, SupporterRoles.styleFor("plus"));
        assertEquals(SupporterRoles.Style.GOLD, SupporterRoles.styleFor("boss"));
        assertEquals(SupporterRoles.Role.OWNER, SupporterRoles.roleFor("5hekel"));
        for (String name : new String[]{"5hekel", "Staff", "other", "bad", null})
            assertEquals(SupporterRoles.Style.NONE, SupporterRoles.styleFor(name));
        cache.set(null, ctor.newInstance(roles, System.nanoTime() - TimeUnit.MINUTES.toNanos(6)));
        assertEquals(SupporterRoles.Role.NONE, SupporterRoles.roleFor("Miner7"));
    }

    @Test void websitePaletteAndMotion() {
        var cyan = SupporterRoles.Style.CYAN;
        var gold = SupporterRoles.Style.GOLD;
        assertEquals(0x22d3ee, cyan.rgbAt(0));
        assertEquals(0x38bdf8, cyan.rgbAt(.5));
        assertEquals(0xa5f3fc, cyan.rgbAt(1));
        assertEquals(0x6f4300, gold.rgbAt(0));
        assertEquals(0xfff1a8, gold.rgbAt(.46));
        for (var style : new SupporterRoles.Style[]{cyan, gold}) {
            assertNotEquals(style.animatedRgb(.5, 0), style.animatedRgb(.5, 1000));
            assertEquals(style.animatedRgb(.5, 0), style.animatedRgb(.5, style == cyan ? 4000 : 6400));
        }
    }
}
