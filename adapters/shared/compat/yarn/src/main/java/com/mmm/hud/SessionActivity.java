package com.mmm.hud;

import com.mmm.storage.SessionData;
import net.minecraft.client.MinecraftClient;
import com.mmm.storage.EfficiencyStore;
import com.mmm.tracker.MiningStats;
import com.mmm.tracker.SessionEfficiency;

final class SessionActivity {
    SummaryReport.ActivityRow[] rows = new SummaryReport.ActivityRow[0];
    String status = "No activity breakdown recorded";
    private boolean requested;

    void load(SessionData session, MinecraftClient client) {
        if (session.efficiency.tracked() > 0) {
            populate(session);
        } else if (!requested && session != MiningStats.getCurrentSession()) {
            requested = true;
            status = "Loading activity...";
            EfficiencyStore.load(session).whenComplete((data, failure) -> client.execute(() -> {
                if (failure != null) {
                    status = "Saved activity data unavailable";
                } else {
                    session.efficiency = data;
                    status = "No activity breakdown recorded";
                    if (data.tracked() > 0) populate(session);
                }
            }));
        }
    }

    private void populate(SessionData session) {
        var activities = SessionEfficiency.Activity.values();
        rows = new SummaryReport.ActivityRow[activities.length + 1];
        for (var a : activities) {
            rows[a.ordinal()] = new SummaryReport.ActivityRow(a.label, session.efficiency.time(a), a.color);
        }
        rows[activities.length] = new SummaryReport.ActivityRow("Untracked",
                session.efficiency.untracked(session.getActiveDurationMs()), 0xffb4aebc);
    }
}
