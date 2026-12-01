package com.mmm.event;

import com.google.gson.JsonObject;
import com.mmm.config.Configs;
import com.mmm.config.MmmConfigIO;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class UnearthedVisibilityTest {
    @Test
    void persistedOptionsRoundTripBothHideAndRestore() {
        var setting = Configs.Generic.SHOW_UNEARTHED_BOSS_BAR;
        boolean original = setting.getBooleanValue();
        try {
            for (boolean enabled : new boolean[]{false, true}) {
                setting.setBooleanValue(enabled);
                JsonObject json = new JsonObject();
                MmmConfigIO.writeConfigBase(json, "Generic", Configs.Generic.PERSISTED_OPTIONS);
                assertEquals(enabled, json.getAsJsonObject("Generic").get("showUnearthedBossBar").getAsBoolean());
                setting.setBooleanValue(!enabled);
                MmmConfigIO.readConfigBase(json, "Generic", Configs.Generic.PERSISTED_OPTIONS);
                assertEquals(enabled, setting.getBooleanValue());
            }
        } finally {
            setting.setBooleanValue(original);
        }
    }
}
