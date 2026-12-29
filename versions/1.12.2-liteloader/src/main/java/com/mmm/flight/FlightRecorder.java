package com.mmm.flight;

import com.mmm.legacy.LegacyBlockIds;
import com.mmm.storage.AccountSessionStorage;
import com.mmm.storage.SessionData;
import com.mmm.storage.SessionHistory;
import com.mmm.storage.WorldSessionContext;
import com.mmm.tracker.MiningStats;
import java.util.IdentityHashMap;
import net.minecraft.block.Blocks;
import net.minecraft.block.state.BlockState;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.world.color.BiomeColors;
import net.minecraft.util.math.BlockPos;

/** Client-thread bridge from confirmed legacy harvests to the portable log. */
public final class FlightRecorder {
    private static final FlightStore STORE = new FlightStore();
    private static final IdentityHashMap<BlockState, String> IDS = new IdentityHashMap<>();

    private FlightRecorder() {}

    public static void record(ClientWorld world, String dimension, BlockPos pos, String original) {
        if (world == null || pos == null) return;
        FlightStore.Terrain terrain = null;
        // The one-argument overload also accepts the client's empty placeholder chunk.
        if (world.isChunkLoaded(pos, false)) {
            terrain = new FlightStore.Terrain() {
                private final BlockPos.Mutable cursor = new BlockPos.Mutable();
                @Override public String state(int x, int y, int z) {
                    if (y < 0 || y >= 256) return null;
                    BlockState state = world.getBlockState(cursor.set(x, y, z));
                    if (state.getBlock() == Blocks.AIR) return null;
                    return IDS.computeIfAbsent(state, LegacyBlockIds::canonicalId);
                }
                @Override public int grass() { return BiomeColors.getGrassColor(world, pos); }
                @Override public int foliage() { return BiomeColors.getFoliageColor(world, pos); }
                @Override public int water() { return BiomeColors.getWaterFogColor(world, pos); }
            };
        }
        STORE.record(dimension, pos.getX(), pos.getY(), pos.getZ(), original, terrain);
    }

    public static void reset() {
        IDS.clear();
        STORE.reset();
    }

    public static void restore(SessionData session) {
        STORE.restore(AccountSessionStorage.root(), session.startTimeMs);
    }

    public static void checkpoint(SessionData session) {
        STORE.checkpoint(AccountSessionStorage.root(), session.startTimeMs);
    }

    public static void finish(SessionData session) {
        boolean qualifying = SessionHistory.isQualifyingSession(session);
        String world = WorldSessionContext.getCurrentWorldName();
        STORE.finish(AccountSessionStorage.root(), session.startTimeMs, qualifying,
                world == null ? "World" : world, qualifying ? null : session.serialise());
    }

    private static boolean active(SessionData session) {
        return MiningStats.isSessionActive() && session == MiningStats.getCurrentSession();
    }

    public static boolean available(SessionData session) {
        return session != null && STORE.available(AccountSessionStorage.root(), session.startTimeMs, active(session));
    }

    public static FlightLog preview(SessionData session) {
        return STORE.preview(AccountSessionStorage.root(), session.startTimeMs, active(session));
    }

    public record ShortReplay(String world, SessionData session) {}

    public static ShortReplay latestShort() {
        String[] info = STORE.latestShort(AccountSessionStorage.root());
        if (info == null || info.length != 2) return null;
        try {
            SessionData session = SessionData.deserialise(info[1]);
            if (session == null || SessionHistory.isQualifyingSession(session) || !available(session)) return null;
            return new ShortReplay(info[0], session);
        } catch (RuntimeException invalid) {
            return null;
        }
    }
}
