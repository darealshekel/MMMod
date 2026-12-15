package com.mmm.tracker;

import net.minecraft.network.packet.s2c.play.StatisticsS2CPacket;
import net.minecraft.stat.Stats;

public final class NativePlaytimeStat {
    private NativePlaytimeStat() {}

    public static Integer read(StatisticsS2CPacket packet) {
        var stats = packet.getStatMap();
        var key = Stats.CUSTOM.getOrCreateStat(Stats.PLAY_TIME);
        return stats.containsKey(key) ? stats.get(key) : null;
    }
}
