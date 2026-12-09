package com.thenathe.litelights.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * visual-snow-120's step: the Snowy leaves and ground switch and the leaves' look become one Snowy
 * leaves choice. On loads as Whole block, off as Off, and a Tops only the player picked stays Tops only.
 */
class SnowyLeavesMigrationTest {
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
        JsonObject root = JsonParser.parseString("{\"schema\": 3, \"options\": {" + options + "}}").getAsJsonObject();
        assertEquals(ConfigMigrations.CURRENT_SCHEMA, ConfigMigrations.standard().migrate(root, 3));
        return root.getAsJsonObject("options");
    }

    @Test
    void onBecomesWholeBlockAndOffStaysOff() {
        assertEquals("whole", migrated("\"weather.snowy_leaves\": true").get("weather.snowy_leaves").getAsString());
        assertEquals("off", migrated("\"weather.snowy_leaves\": false").get("weather.snowy_leaves").getAsString());
    }

    @Test
    void aPickedTopsOnlyIsKept() {
        JsonObject options = migrated("\"weather.snowy_leaves\": true, \"weather.visual_snow\": true, \"weather.visual_snow.leaves\": \"tops\"");
        assertEquals("tops", options.get("weather.snowy_leaves").getAsString());
        assertEquals("tops", options.get("weather.visual_snow.leaves").getAsString(), "the old look stays in the file");
        assertEquals("tops", migrated("\"weather.visual_snow.leaves\": \"tops\"").get("weather.snowy_leaves").getAsString(),
            "on by default, with Tops only picked");
        assertEquals("tops", migrated("\"weather.visual_snow\": false, \"weather.visual_snow.leaves\": \"tops\"")
            .get("weather.snowy_leaves").getAsString(), "far terrain drew Tops only with the Visual snow switch off too");
        assertEquals("off", migrated("\"weather.snowy_leaves\": false, \"weather.visual_snow.leaves\": \"tops\"")
            .get("weather.snowy_leaves").getAsString(), "off wins over the look");
        assertEquals("whole", migrated("\"weather.snowy_leaves\": true, \"weather.visual_snow.leaves\": \"whole\"")
            .get("weather.snowy_leaves").getAsString());
    }

    @Test
    void untouchedOrUnreadableValuesAreLeftAlone() {
        assertFalse(migrated("\"weather.puddles\": false").has("weather.snowy_leaves"), "never changed: the new default, Whole block");
        assertEquals("tops", migrated("\"weather.snowy_leaves\": \"tops\"").get("weather.snowy_leaves").getAsString());
        assertEquals(7, migrated("\"weather.snowy_leaves\": 7").get("weather.snowy_leaves").getAsInt());
        JsonObject root = JsonParser.parseString("{\"schema\": 3}").getAsJsonObject();
        assertEquals(ConfigMigrations.CURRENT_SCHEMA, ConfigMigrations.standard().migrate(root, 3));
        assertFalse(root.has("options"));
    }

    @Test
    void aFileFrom119LoadsWithItsSnowyLeaves() throws IOException {
        Path path = folder.resolve("litelights.json");
        OptionRegistry registry = LiteLightsConfig.registry();
        String[][] cases = {
            {"true", "\"whole\"", "WHOLE"},
            {"false", "\"whole\"", "OFF"},
            {"true", "\"tops\"", "TOPS"},
        };
        try {
            for (String[] saved : cases) {
                Files.writeString(path, """
                        {
                          "schema": 3,
                          "options": {
                            "weather.snowy_leaves": %s,
                            "weather.visual_snow": true,
                            "weather.visual_snow.leaves": %s,
                            "weather.puddles": false
                          }
                        }""".formatted(saved[0], saved[1]));
                ConfigFile file = new ConfigFile(path, registry, ConfigMigrations.standard());
                file.load();
                assertEquals(LiteLightsOptions.SnowyLeavesLook.valueOf(saved[2]), LiteLightsOptions.SNOWY_LEAVES.get(), String.join(" ", saved));
                assertFalse(LiteLightsOptions.PUDDLES.on(), "the rest comes through");
                assertTrue(Files.exists(folder.resolve("litelights.json.schema3.bak")), "the 1.1.9 file is backed up first");

                file.save();
                JsonObject options = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("options");
                assertEquals(saved[2].toLowerCase(Locale.ROOT), options.get("weather.snowy_leaves").getAsString());
                registry.resetAll();
            }
        } finally {
            registry.resetAll();
        }
    }
}
