package qa;

import com.mmm.sync.SupporterRoles.Style;
import com.mmm.tags.LegacyNameColor;
import com.mmm.tags.LegacyNameFormatter;
import com.mmm.tags.PlayerTagData;
import java.lang.reflect.Method;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** hh = ITextComponent, ho = TextComponentString, hn = Style in the production 1.12.2 jar. */
class LegacyComponentParityTest {
    @Test void flattenedGlyphsRetainExactTierAndRoleColors() throws Exception {
        Class<?> text = Class.forName("hh"), style = Class.forName("hn");
        var literal = Class.forName("ho").getConstructor(String.class);
        Method format = LegacyNameFormatter.class.getDeclaredMethod("format",
                String.class, text, PlayerTagData.class, Style.class, boolean.class);
        format.setAccessible(true);
        var tag = new PlayerTagData("Miner7", 1200, 0xec781b);
        Object original = literal.newInstance("[Miner7x] "), mi = literal.newInstance("Mi");
        Object italic = style.getMethod("b", Boolean.class).invoke(style.getConstructor().newInstance(), true);
        text.getMethod("a", style).invoke(mi, italic);
        for (Object child : List.of(mi, literal.newInstance("ner7"), literal.newInstance(" [VIP]")))
            text.getMethod("a", text).invoke(original, child);
        Method flat = text.getMethod("d"), plain = text.getMethod("c");
        String before = (String)flat.invoke(original);
        for (Style role : List.of(Style.NONE, Style.CYAN, Style.GOLD)) {
            for (var tier : new PlayerTagData[]{null, tag}) {
                Object result = format.invoke(null, "Miner7", original, tier, role, false);
                if (tier == null && role == Style.NONE) { assertNull(result); continue; }
                String prefix = tier == null ? "" : "1.2k | ";
                assertEquals(prefix + "Miner7", plain.invoke(result));
                String line = (String)flat.invoke(result);
                int glyph = 0;
                for (int i = 0; i < line.length(); i++) {
                    if (line.charAt(i) == '\u00a7') { i++; continue; }
                    int pos = glyph++ - prefix.length();
                    // Solid tier/divider spans set GL color once for a contiguous run.
                    // Only the first glyph after their marker is sampled by the redirect.
                    if (pos < 0 && glyph != 1 && glyph != 5) {
                        assertNotEquals('\u00a7', line.charAt(i - 2));
                        continue;
                    }
                    for (long time : new long[]{0, 1000}) {
                        int expected = pos < 0 ? (glyph <= 4 ? 0xec781b : 0x777777)
                                : role == Style.NONE ? -1 : role.animatedRgb(pos / 5.0, time);
                        assertEquals(expected, LegacyNameColor.rgb(line, i, time), "glyph " + glyph);
                    }
                }
                assertEquals(prefix.length() + 6, glyph);
                if (tier != null) assertNull(format.invoke(null, "Miner7", text.getMethod("f").invoke(result), tier, role, false));
            }
            for (String bad : List.of("Miner7_alt", "Miner7 vs Miner7"))
                assertNull(format.invoke(null, "Miner7", literal.newInstance(bad), tag, role, false));
        }
        assertEquals(before, flat.invoke(original));
    }
}
