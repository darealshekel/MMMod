package com.mmm.flight;

import java.nio.file.Path;

final class FlightIdentity {
    static Path root() {
        String uuid = String.valueOf(net.minecraft.client.MinecraftClient.getInstance().getSession().getUuidOrNull())
                .replace("-", "").toLowerCase(java.util.Locale.ROOT);
        return com.mmm.storage.SharedStoragePaths.root().resolve("players")
                .resolve(uuid.matches("[a-f0-9]{32}") ? uuid : "unidentified");
    }
}
