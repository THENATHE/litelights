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
 * Settings saved by 1.0.13 load unchanged into the snow round's build: every value they hold comes
 * through, the visual snow's new rows take their defaults (the master off, so the picture is as
 * before), and saving keeps what was there.
 */
class VisualSnowUpgradeTest {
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

    @Test
    void aFileFrom1013LoadsUnchangedAndTheNewRowsTakeTheirDefaults() throws IOException {
        Path path = folder.resolve("litelights.json");
        Files.writeString(path, """
                {
                  "schema": 3,
                  "options": {
                    "weather.snowy_leaves": false,
                    "weather.density": "dense",
                    "weather.puddles": false,
                    "particles.density": "sparse"
                  }
                }""");
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            ConfigFile file = new ConfigFile(path, registry, ConfigMigrations.standard());
            file.load();
            assertEquals(LiteLightsOptions.SnowyLeavesLook.OFF, LiteLightsOptions.SNOWY_LEAVES.get(), "off stays off (SnowyLeavesMigrationTest)");
            assertEquals(LiteLightsOptions.WeatherDensity.DENSE, LiteLightsOptions.WEATHER_DENSITY.get());
            assertFalse(LiteLightsOptions.PUDDLES.on());
            // The file has no master switch: it takes today's default, on since 1.3.1 (defaults131). A
            // file saved since the switch existed holds it and keeps its value (Defaults131Test).
            assertTrue(LiteLightsOptions.VISUAL_SNOW.on(), "the master switch takes its default");
            assertTrue(LiteLightsOptions.SNOW_ON_BLOCKS.on(), "each row starts on");
            // Snow on far terrain is far terrain's own row since far-snow-115: FarTerrainRowsTest.
            assertTrue(LiteLightsOptions.SNOW_ON_BLOCKS.active(), "and is in use with the master on");

            file.save();
            JsonObject options = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("options");
            assertEquals("off", options.get("weather.snowy_leaves").getAsString());
            assertEquals("dense", options.get("weather.density").getAsString());
            assertEquals("sparse", options.get("particles.density").getAsString());
        } finally {
            registry.resetAll();
        }
    }
}
