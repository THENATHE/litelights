package com.thenathe.litelights.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * water-124's step: the Dust specks switch becomes Above ground and Below ground. A saved Off turns
 * both rows Off; a saved on (the old default) takes the new defaults, Clean and Dusty.
 */
class DustRowsMigrationTest {
    @TempDir
    static Path configFolder;

    @TempDir
    Path folder;

    @BeforeAll
    static void loadOptions() {
        if (!LiteLightsConfig.loaded()) {
            LiteLightsConfig.useFile(configFolder.resolve("litelights.json"));
        }
        LiteLightsConfig.init();
    }

    private static JsonObject migrated(String options) {
        JsonObject root = JsonParser.parseString("{\"schema\": 4, \"options\": {" + options + "}}").getAsJsonObject();
        assertEquals(ConfigMigrations.CURRENT_SCHEMA, ConfigMigrations.standard().migrate(root, 4));
        return root.getAsJsonObject("options");
    }

    @Test
    void offTurnsBothRowsOff() {
        JsonObject options = migrated("\"particles.dust\": false, \"particles.pollen\": false");
        assertEquals("off", options.get("particles.dust_above_ground").getAsString());
        assertEquals("off", options.get("particles.dust_below_ground").getAsString());
        assertFalse(options.get("particles.dust").getAsBoolean(), "the old switch stays in the file");
        assertFalse(options.get("particles.pollen").getAsBoolean(), "everything else is left as it was");
    }

    @Test
    void onTakesTheNewDefaults() {
        JsonObject options = migrated("\"particles.dust\": true");
        assertFalse(options.has("particles.dust_above_ground"));
        assertFalse(options.has("particles.dust_below_ground"));
        assertFalse(migrated("\"particles.pollen\": true").has("particles.dust_above_ground"), "no switch saved, nothing to do");
        assertFalse(migrated("\"particles.dust\": \"maybe\"").has("particles.dust_below_ground"), "an unreadable value is left alone");
    }

    @Test
    void aRowAlreadyThereIsKept() {
        JsonObject options = migrated("\"particles.dust\": false, \"particles.dust_below_ground\": \"filthy\"");
        assertEquals("filthy", options.get("particles.dust_below_ground").getAsString());
        assertEquals("off", options.get("particles.dust_above_ground").getAsString());
    }

    @Test
    void anOlderSchemaRunsEveryStepUpToTheDust() {
        JsonObject root = JsonParser.parseString("{\"options\": {\"particles.dust\": false, \"water.jump_splash\": true}}").getAsJsonObject();
        assertEquals(ConfigMigrations.CURRENT_SCHEMA, ConfigMigrations.standard().migrate(root, 1));
        JsonObject options = root.getAsJsonObject("options");
        assertEquals("off", options.get("particles.dust_above_ground").getAsString());
        assertEquals("advanced", options.get("water.jump_splash").getAsString());
    }

    @Test
    void aFileFrom123LoadsWithItsDust() throws IOException {
        Path path = folder.resolve("litelights.json");
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            for (boolean dust : new boolean[] {true, false}) {
                Files.writeString(path, """
                        {
                          "schema": 4,
                          "options": {
                            "particles.dust": %s,
                            "particles.spores": false
                          }
                        }""".formatted(dust));
                ConfigFile file = new ConfigFile(path, registry, ConfigMigrations.standard());
                file.load();
                assertEquals(dust ? LiteLightsOptions.DustAmount.CLEAN : LiteLightsOptions.DustAmount.OFF,
                    LiteLightsOptions.DUST_ABOVE_GROUND.get());
                assertEquals(dust ? LiteLightsOptions.DustAmount.DUSTY : LiteLightsOptions.DustAmount.OFF,
                    LiteLightsOptions.DUST_BELOW_GROUND.get());
                assertFalse(LiteLightsOptions.SPORES.on(), "the rest comes through");
                assertTrue(Files.exists(folder.resolve("litelights.json.schema4.bak")), "the 1.2.3 file is backed up first");

                file.save();
                JsonObject saved = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                assertEquals(ConfigMigrations.CURRENT_SCHEMA, saved.get("schema").getAsInt());
                JsonObject options = saved.getAsJsonObject("options");
                assertEquals(dust, options.get("particles.dust").getAsBoolean(), "the old value is never dropped");

                // Loading the upgraded file again changes nothing.
                registry.resetAll();
                file.load();
                assertEquals(dust ? LiteLightsOptions.DustAmount.DUSTY : LiteLightsOptions.DustAmount.OFF,
                    LiteLightsOptions.DUST_BELOW_GROUND.get());
                registry.resetAll();
            }
        } finally {
            registry.resetAll();
        }
    }
}
