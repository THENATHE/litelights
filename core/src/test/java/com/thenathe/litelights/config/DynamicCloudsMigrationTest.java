package com.thenathe.litelights.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
 * 1.3.0's step (26.4): the Dynamic clouds are gone, and a saved Dynamic becomes Layered. The
 * Dynamic clouds' own rows (Cloud quality) stay in the file as they were.
 */
class DynamicCloudsMigrationTest {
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
        JsonObject root = JsonParser.parseString("{\"schema\": 5, \"options\": {" + options + "}}").getAsJsonObject();
        assertEquals(ConfigMigrations.CURRENT_SCHEMA, ConfigMigrations.standard().migrate(root, 5));
        return root.getAsJsonObject("options");
    }

    @Test
    void dynamicBecomesLayeredAndTheRestStays() {
        JsonObject options = migrated("\"sky.clouds\": \"dynamic\", \"sky.cloud_quality\": \"high\", \"sky.cloud_reach\": 4096");
        assertEquals("layered", options.get("sky.clouds").getAsString());
        assertEquals("high", options.get("sky.cloud_quality").getAsString(), "the old row stays in the file");
        assertEquals(4096, options.get("sky.cloud_reach").getAsInt());
    }

    @Test
    void otherChoicesAreLeftAlone() {
        for (String choice : new String[] {"off", "flat", "fancy", "layered"}) {
            assertEquals(choice, migrated("\"sky.clouds\": \"" + choice + "\"").get("sky.clouds").getAsString());
        }
    }

    @Test
    void aFileFrom124LoadsWithLayeredClouds() throws IOException {
        Path path = folder.resolve("litelights.json");
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            Files.writeString(path, """
                    {
                      "schema": 5,
                      "options": {
                        "sky.clouds": "dynamic",
                        "sky.cloud_quality": "high",
                        "sky.cloud_reach": 4096
                      }
                    }""");
            ConfigFile file = new ConfigFile(path, registry, ConfigMigrations.standard());
            file.load();
            assertEquals(LiteLightsOptions.Clouds.LAYERED, LiteLightsOptions.CLOUDS.get());
            assertEquals(4096, LiteLightsOptions.CLOUD_REACH.get());
            assertTrue(Files.exists(folder.resolve("litelights.json.schema5.bak")), "the 1.2.4 file is backed up first");

            file.save();
            JsonObject saved = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
            assertEquals(ConfigMigrations.CURRENT_SCHEMA, saved.get("schema").getAsInt());
            assertEquals("high", saved.getAsJsonObject("options").get("sky.cloud_quality").getAsString(), "the old row is never dropped");
        } finally {
            registry.resetAll();
        }
    }
}
