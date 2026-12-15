package com.mmm.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;

class MmmConfigMigrationTest
{
    @Test
    void migratesLegacyToggleNames()
    {
        JsonObject root = new JsonObject();
        JsonObject legacy = new JsonObject();
        legacy.addProperty("tweakMiningTracker", false);
        legacy.addProperty("tweakDailyGoal", true);
        legacy.addProperty("tweakFlatDigger", true);
        root.add("TweakToggles", legacy);

        MmmConfigMigration.migrateLegacyFeatureToggleSections(root);

        JsonObject migrated = root.getAsJsonObject(MmmConfigMigration.TOGGLES_SECTION);
        assertEquals(false, migrated.has("mmmMiningTracker"));
        assertEquals(false, migrated.has("mmmDailyGoal"));
        assertEquals(true, migrated.get("mmmFlatDigger").getAsBoolean());
    }

    @Test
    void keepsExistingMmmValueWhenLegacyValueAlsoExists()
    {
        JsonObject root = new JsonObject();
        JsonObject current = new JsonObject();
        current.addProperty("mmmFlatDigger", true);
        root.add(MmmConfigMigration.TOGGLES_SECTION, current);
        JsonObject legacy = new JsonObject();
        legacy.addProperty("tweakFlatDigger", false);
        root.add("TweakToggles", legacy);

        MmmConfigMigration.migrateLegacyFeatureToggleSections(root);

        assertEquals(true, root.getAsJsonObject(MmmConfigMigration.TOGGLES_SECTION)
                .get("mmmFlatDigger").getAsBoolean());
    }

    @Test
    void migratesLegacyFeatureHotkeys()
    {
        JsonObject root = new JsonObject();
        JsonObject legacy = new JsonObject();
        legacy.addProperty("tweakToggleTab", "KEY_T");
        root.add("TweakHotkeys", legacy);

        MmmConfigMigration.migrateLegacyFeatureToggleSections(root);

        assertEquals("KEY_T", root.getAsJsonObject(MmmConfigMigration.HOTKEYS_SECTION)
                .get("mmmToggleTab").getAsString());
    }
}
