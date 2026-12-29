package com.mmm.flight;

import java.nio.file.Path;

final class FlightIdentity {
    static Path root() {
        return com.mmm.storage.AccountSessionStorage.root();
    }
}
