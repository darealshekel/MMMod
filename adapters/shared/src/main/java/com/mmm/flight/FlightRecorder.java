package com.mmm.flight;

import com.mmm.storage.SessionData;
import com.mmm.storage.SessionHistory;
import com.mmm.storage.WorldSessionContext;
import com.mmm.tracker.MiningStats;
import net.fabricmc.api.ClientModInitializer;

public final class FlightRecorder extends FlightPlatform implements ClientModInitializer {
    public static final FlightRecorder INSTANCE = new FlightRecorder();
    private SessionData lastSession;

    @Override public void onInitializeClient() { MiningStats.setSessionObserver(INSTANCE); }

    public static boolean current(SessionData session) {
        return session == INSTANCE.lastSession || session == MiningStats.getCurrentSession();
    }

    private static boolean active(SessionData session) {
        return MiningStats.isSessionActive() && session == MiningStats.getCurrentSession();
    }

    public static boolean available(SessionData session) {
        return session != null && INSTANCE.store.available(FlightIdentity.root(),session.startTimeMs,active(session));
    }

    public static FlightLog preview(SessionData session) {
        return INSTANCE.store.preview(FlightIdentity.root(),session.startTimeMs,active(session));
    }

    public record ShortReplay(String world, SessionData session) {}

    public static ShortReplay latestShort() {
        String[] info = INSTANCE.store.latestShort(FlightIdentity.root());
        if (info == null) return null;
        try {
            SessionData session = SessionData.deserialise(info[1]);
            return session == null || SessionHistory.isQualifyingSession(session) || !available(session)
                    ? null : new ShortReplay(info[0],session);
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    @Override public void reset() { store.reset(); }
    @Override public void restore(SessionData session) { store.restore(FlightIdentity.root(),session.startTimeMs); }
    @Override public void checkpoint(SessionData session) { store.checkpoint(FlightIdentity.root(),session.startTimeMs); }

    @Override public void finish(SessionData session) {
        lastSession = session;
        boolean qualifying = SessionHistory.isQualifyingSession(session);
        String world = WorldSessionContext.getCurrentWorldName();
        store.finish(FlightIdentity.root(),session.startTimeMs,qualifying,
                world == null ? "World" : world,qualifying ? null : session.serialise());
    }
}
