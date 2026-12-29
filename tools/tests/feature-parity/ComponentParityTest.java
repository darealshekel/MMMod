import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Production namespace equivalents of the component fixture in TierNameColorsTest. */
class ComponentParityTest {
    final boolean inter = System.getProperty("fixture.mc").startsWith("1.");
    final Class<?> text = game("class_2561", "Component"), style = game("class_2583", "Style");
    final Class<?> color = game("class_5251", "TextColor");
    final Class<?> role = Class.forName("com.mmm.sync.SupporterRoles$Style");
    final Object empty = style.getField(name("field_24360", "EMPTY")).get(null);
    final Class<?> data = Class.forName("com.mmm.tags.PlayerTagData");
    final Method format = Class.forName("com.mmm.tags.TierNameFormatter")
            .getDeclaredMethod("format", data, String.class, text, role);
    final Method sample = Class.forName("com.mmm.tags.AnimatedNameColor")
            .getMethod("rgbAt", color, long.class);
    final Object tag = data.getConstructor(String.class, long.class, int.class)
            .newInstance("Miner7", 1200L, 0xec781b);

    ComponentParityTest() throws Exception { format.setAccessible(true); }
    String name(String mapped, String official) { return inter ? mapped : official; }
    Class<?> game(String mapped, String official) throws Exception {
        return Class.forName("net.minecraft." + name(mapped, "network.chat." + official));
    }
    Object literal(String s) throws Exception {
        if ("1.17.1".equals(System.getProperty("fixture.mc")))
            return Class.forName("net.minecraft.class_2585").getConstructor(String.class).newInstance(s);
        return text.getMethod(name("method_43470", "literal"), String.class).invoke(null, s);
    }
    Object paint(Object s, int rgb) throws Exception {
        return style.getMethod(name("method_36139", "withColor"), int.class).invoke(s, rgb);
    }
    Object styled(String s, Object fmt) throws Exception {
        Object node = literal(s);
        return node.getClass().getMethod(name("method_10862", "setStyle"), style).invoke(node, fmt);
    }
    void append(Object parent, Object child) throws Exception {
        parent.getClass().getMethod(name("method_10852", "append"), text).invoke(parent, child);
    }
    List<Object> styles(Object node) throws Exception {
        var runs = new ArrayList<>();
        Class<?> visitor = Class.forName(name("net.minecraft.class_5348$class_5246",
                "net.minecraft.network.chat.FormattedText$StyledContentConsumer"));
        Object capture = Proxy.newProxyInstance(visitor.getClassLoader(), new Class<?>[]{visitor},
                (p, m, args) -> {
                    for (int i = 0; i < ((String)args[1]).length(); i++) runs.add(args[0]);
                    return Optional.empty();
                });
        String mc = System.getProperty("fixture.mc");
        String visit = ("26.4".equals(mc) || "26.4.1".equals(mc)) ? "visitUnbounded" : name("method_27658", "visit");
        text.getMethod(visit, visitor, style).invoke(node, capture, empty);
        return runs;
    }
    String string(Object node) throws Exception { return (String)text.getMethod("getString").invoke(node); }
    Object colorOf(Object s) throws Exception { return style.getMethod(name("method_10973", "getColor")).invoke(s); }
    int rgb(Object c) throws Exception { return (int)color.getMethod(name("method_27716", "getValue")).invoke(c); }

    @Test void decoratesUniqueStyledUsernameOnly() throws Exception {
        String prefix = "[Miner7x] ", user = "Miner7", suffix = " [VIP]";
        Object input = styled(prefix, paint(empty, 0x406b42));
        Object italic = style.getMethod(name("method_10978", "withItalic"), Boolean.class).invoke(empty, true);
        append(input, styled("Mi", italic));
        append(input, literal("ner7"));
        append(input, literal(suffix));
        List<Object> before = styles(input);
        for (String palette : List.of("NONE", "CYAN", "GOLD")) {
            Object r = role.getField(palette).get(null);
            boolean gradient = !"NONE".equals(palette);
            for (Object tier : new Object[]{null, tag}) {
                Object out = format.invoke(null, tier, user, input, r);
                if (tier == null && !gradient) { assertNull(out); continue; }
                String label = tier == null ? "" : "1.2k | ";
                assertEquals(label + user, string(out));
                List<Object> actual = styles(out);
                for (int i = 0; i < label.length(); i++) {
                    Object c = colorOf(actual.get(i));
                    int expected = i < 4 ? 0xec781b : 0x777777;
                    assertEquals(expected, sample.invoke(null, c, 1000L));
                    assertEquals(expected, rgb(c));
                }
                boolean moved = false;
                for (int i = 0; i < user.length(); i++) {
                    Object old = before.get(prefix.length() + i), now = actual.get(label.length() + i);
                    if (!gradient) { assertEquals(old, now); continue; }
                    Object c = colorOf(now);
                    assertEquals(role.getMethod("rgbAt", double.class).invoke(r, i / 5.0), rgb(c));
                    assertEquals(old, style.getMethod(name("method_27703", "withColor"), color)
                            .invoke(now, colorOf(old)));
                    moved |= !Objects.equals(sample.invoke(null, c, 0L), sample.invoke(null, c, 1000L));
                }
                assertEquals(gradient, moved);
                if (tier != null) assertNull(format.invoke(null, tag, user, out, r), "double decoration");
            }
            for (String bad : List.of("Miner7_alt", "Miner7 vs Miner7"))
                assertNull(format.invoke(null, tag, user, literal(bad), r));
        }
        assertEquals(prefix + user + suffix, string(input));
        assertEquals(before, styles(input));
    }
}
