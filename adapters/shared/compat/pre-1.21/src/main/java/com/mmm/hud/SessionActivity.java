package com.mmm.hud;

import com.mmm.storage.SessionData;
import net.minecraft.client.MinecraftClient;

// These clients have no activity sampler or saved efficiency data.
final class SessionActivity {
    final SummaryReport.ActivityRow[] rows = new SummaryReport.ActivityRow[0];
    final String status = "No activity breakdown recorded";

    void load(SessionData session, MinecraftClient client) {}
}
