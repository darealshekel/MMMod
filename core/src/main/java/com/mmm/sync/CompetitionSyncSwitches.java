package com.mmm.sync;

/**
 * Developer kill switches for the website competition sync, read from JVM flags so a bad change can be
 * turned off without a rebuild. All default to on.
 *
 * <ul>
 *   <li>{@code -Dmmm.sessionAntiCheat=false}: stop sending session.anti_cheat. Deliberately not a player
 *       setting: the website holds sessions from builds that should send it but don't, so turning it off
 *       is not a way around the checks.</li>
 *   <li>{@code -Dmmm.weeklyFastest100k=false}: stop sending mining_records.weekly_fastest_100k.</li>
 *   <li>{@code -Dmmm.pushTokens=false}: /mmm push refuses to run.</li>
 * </ul>
 */
public final class CompetitionSyncSwitches
{
    static final String SESSION_ANTI_CHEAT = "mmm.sessionAntiCheat";
    static final String WEEKLY_FASTEST_100K = "mmm.weeklyFastest100k";
    static final String PUSH_TOKENS = "mmm.pushTokens";

    private CompetitionSyncSwitches()
    {
    }

    public static boolean sessionAntiCheatEnabled()
    {
        return enabled(SESSION_ANTI_CHEAT);
    }

    public static boolean weeklyFastest100kEnabled()
    {
        return enabled(WEEKLY_FASTEST_100K);
    }

    public static boolean pushTokensEnabled()
    {
        return enabled(PUSH_TOKENS);
    }

    static boolean enabled(String key)
    {
        String value = System.getProperty(key);
        return value == null || "false".equalsIgnoreCase(value.trim()) == false;
    }
}
