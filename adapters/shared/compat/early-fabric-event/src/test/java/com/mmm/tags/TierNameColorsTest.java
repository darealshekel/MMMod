package com.mmm.tags;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mmm.sync.SupporterRoles;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.text.MutableText;
import net.minecraft.text.Style;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class TierNameColorsTest
{
    private static final String USERNAME = "Miner7";
    private static final String PREFIX = "[Miner7x] ";
    private static final String SUFFIX = " [VIP]";
    private static final String TIER = "1.2k";
    private static final String SEPARATOR = " | ";
    private static final int TEAM_COLOR = 0x406B42;
    private static final int TIER_COLOR = 0xEC781B;
    @Test
    void nonSupporterTierStripsTeamAffixesButKeepsEffectiveUsernameStyles()
    {
        MutableText original = serverName(USERNAME);
        List<Style> before = styles(original);
        Text decorated = decorate(original, SupporterRoles.Style.NONE);
        assertEquals(PREFIX + USERNAME + SUFFIX, original.getString());
        assertEquals(before, styles(original), "must not mutate the input");
        List<Style> actual = tierUsernameStyles(decorated, USERNAME);
        assertEquals(usernameStyles(before), actual);
        for (Style style : actual) assertStaticColor(style.getColor(), TEAM_COLOR);
    }

    @Test
    void roleWithoutTierOnlyColorsTheUsername()
    {
        Text original = serverName(USERNAME);
        assertNull(TierNameFormatter.format(null, USERNAME, original, SupporterRoles.Style.NONE));
        Text colored = TierNameFormatter.format(null, USERNAME, original, SupporterRoles.Style.CYAN);
        assertNotNull(colored);
        assertEquals(USERNAME, colored.getString());
        assertGradient(usernameStyles(styles(original)), styles(colored), SupporterRoles.Style.CYAN);
    }

    @Test
    void unknownPlainNameStillInheritsTheSurroundingColor()
    {
        String unknown = "QATestMiner0";
        Text name = literal(unknown);
        Text decorated = TierNameFormatter.format(new PlayerTagData(unknown, 1200L, TIER_COLOR), unknown, name);
        assertEquals(styles(name), tierUsernameStyles(decorated, unknown));
        Text outer = literal("").styled(s -> s.withColor(TEAM_COLOR)).append(decorated);
        assertEquals(TEAM_COLOR, styles(outer).get(outer.getString().length() - 1).getColor().getRgb());
    }

    @Test
    void activeDiggersUnknownUsernameKeepsTheHudColor()
    {
        String unknown = "QATestMiner0";
        Text name = AnimatedNameColor.username(unknown);
        assertEquals(unknown, name.getString());
        for (Style style : styles(name)) assertNull(style.getColor());
    }

    @Test
    void animationSamplerIsPublicForOtherRenderers() throws NoSuchMethodException
    {
        assertEquals(int.class, AnimatedNameColor.class.getMethod("rgbAt", TextColor.class, long.class).getReturnType());
    }

    @ParameterizedTest
    @EnumSource(value = SupporterRoles.Style.class, names = {"CYAN", "GOLD"})
    void supporterGradientOverridesOnlyTheWholeUsernameAcrossStyledNodes(SupporterRoles.Style palette)
    {
        MutableText original = serverName(USERNAME);
        List<Style> before = styles(original);
        Text decorated = decorate(original, palette);
        assertGradient(usernameStyles(before), tierUsernameStyles(decorated, USERNAME), palette);
        assertEquals(before, styles(original), "painting a supporter must not mutate the server text");
        assertEquals(PREFIX + USERNAME + SUFFIX, original.getString());
    }

    @Test
    void absentOrAmbiguousUsernameSkipsDecorationEntirely()
    {
        for (String label : List.of("Miner7_alt", "Miner7 vs Miner7"))
        {
            Text original = literal(label).styled(s -> s.withColor(TEAM_COLOR).withBold(true));
            assertEquals("", TierNameFormatter.findDisplayedUsername(original, Map.of("miner7", USERNAME)));
            assertNull(decorate(original, SupporterRoles.Style.NONE));
            assertNull(decorate(original, SupporterRoles.Style.CYAN));
            assertNull(TierNameFormatter.format(null, USERNAME, original, SupporterRoles.Style.CYAN));
        }
    }

    @Test
    void successiveTeamAndTabDecorationsDoNotDuplicateTheTier()
    {
        Text original = serverName(USERNAME);
        assertEquals(USERNAME, TierNameFormatter.findDisplayedUsername(original, Map.of("miner7", USERNAME)));
        Text first = decorate(original, SupporterRoles.Style.GOLD);
        assertNull(decorate(literal("").append(first), SupporterRoles.Style.GOLD));
    }

    private static MutableText literal(String s) { return Text.of(s).copy(); }

    private static Text decorate(Text original, SupporterRoles.Style palette)
    {
        return TierNameFormatter.format(new PlayerTagData(USERNAME, 1200L, TIER_COLOR), USERNAME, original, palette);
    }

    private static MutableText serverName(String name)
    {
        return literal("").setStyle(Style.EMPTY.withColor(TEAM_COLOR).withInsertion("team member"))
                .append(literal(PREFIX).styled(s -> s.withColor(0x9B55C0).withBold(true)))
                .append(literal(name.substring(0, 2)).styled(s -> s.withItalic(true)))
                .append(literal(name.substring(2)).styled(s -> s.withUnderline(true)))
                .append(literal(SUFFIX).styled(s -> s.withColor(0xBDC040).withStrikethrough(true)));
    }

    // A styled visit resolves parent styles. Component boundaries need not survive rendering.
    private static List<Style> styles(Text text)
    {
        List<Style> result = new ArrayList<>();
        text.visit((style, run) -> {
            for (int i = 0; i < run.length(); i++) result.add(style);
            return Optional.empty();
        }, Style.EMPTY);
        return result;
    }

    private static List<Style> usernameStyles(List<Style> serverStyles)
    {
        return serverStyles.subList(PREFIX.length(), PREFIX.length() + USERNAME.length());
    }

    private static void assertStaticColor(TextColor color, int expected)
    {
        assertNotNull(color);
        assertEquals(expected, color.getRgb());
        assertEquals(expected, AnimatedNameColor.rgbAt(color, 0L));
        assertEquals(expected, AnimatedNameColor.rgbAt(color, 1000L));
    }

    private static void assertGradient(List<Style> original, List<Style> result, SupporterRoles.Style palette)
    {
        assertEquals(original.size(), result.size());
        boolean changed = false;
        for (int i = 0; i < result.size(); i++)
        {
            Style before = original.get(i);
            Style after = result.get(i);
            TextColor marked = after.getColor();
            assertNotNull(marked);
            int expected = palette.rgbAt((double) i / (result.size() - 1));
            assertEquals(expected, marked.getRgb(), "static gradient at username index " + i);
            assertEquals(before, after.withColor(before.getColor()), "only the username color may change");
            changed |= AnimatedNameColor.rgbAt(marked, 0L) != AnimatedNameColor.rgbAt(marked, 1000L);
            assertStaticColor(TextColor.fromRgb(expected), expected);
            assertEquals(expected, marked.getRgb(), "sampling animation must not mutate the stored style");
        }
        assertTrue(changed, "the marked username gradient must move between 0 and 1000 ms");
    }

    private static List<Style> tierUsernameStyles(Text decorated, String username)
    {
        assertNotNull(decorated);
        assertEquals(TIER + SEPARATOR + username, decorated.getString());
        List<Style> all = styles(decorated);
        int offset = TIER.length() + SEPARATOR.length();
        for (int i = 0; i < offset; i++)
        {
            assertStaticColor(all.get(i).getColor(), i < TIER.length() ? TIER_COLOR : 0x777777);
        }
        return all.subList(offset, all.size());
    }
}
