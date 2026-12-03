package com.thenathe.litelights.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.thenathe.layeredclouds.FairClouds;
import com.thenathe.layeredclouds.SharedCloudSettings;
import com.thenathe.litelights.render.feature.clouds.SharedCloudChoice;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The Layered clouds' density and size rows (layered-density-123): their defaults are the library's, a settings file
 * from 1.2.1 keeps every value it had and takes the defaults for these, and the holder Almanac's screen goes through
 * reads and changes them.
 */
class LayeredFairCloudsTest {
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

    @AfterEach
    void putEverythingBack() {
        LiteLightsConfig.registry().resetAll();
    }

    @Test
    void theRowsDefaultsAreTheLibrarysDefaults() {
        assertEquals(FairClouds.DEFAULTS, SharedCloudChoice.fairCloudsNow());
    }

    @Test
    void aFileFrom121KeepsItsValuesAndTakesTheDefaultsForTheNewRows() throws IOException {
        Path path = folder.resolve("litelights.json");
        Files.writeString(path, """
                {
                  "schema": 4,
                  "options": {
                    "sky.clouds": "layered",
                    "sky.cloud_levels": 3,
                    "sky.cloud_reach": 4096,
                    "sky.cloud_shadows": false
                  }
                }""");
        ConfigFile file = new ConfigFile(path, LiteLightsConfig.registry(), ConfigMigrations.standard());
        file.load();
        assertEquals(LiteLightsOptions.Clouds.LAYERED, LiteLightsOptions.CLOUDS.get());
        assertEquals(3, LiteLightsOptions.CLOUD_LEVELS.value());
        assertEquals(4096, LiteLightsOptions.CLOUD_REACH.value());
        assertEquals(false, LiteLightsOptions.CLOUD_SHADOWS.get());
        assertEquals(FairClouds.DEFAULTS, SharedCloudChoice.fairCloudsNow());

        FairClouds chosen = new FairClouds(35, false, 260, 15, 70);
        SharedCloudChoice.applyFairClouds(chosen);
        file.save();
        JsonObject options = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("options");
        assertEquals(0.35f, options.get("sky.cloud_density").getAsFloat(), 1.0e-6f);
        assertEquals(false, options.get("sky.cloud_density_shared").getAsBoolean());
        LiteLightsConfig.registry().resetAll();
        file.load();
        assertEquals(chosen, SharedCloudChoice.fairCloudsNow());
        assertEquals(3, LiteLightsOptions.CLOUD_LEVELS.value());
    }

    @Test
    void theSharedHolderReadsAndChangesTheRows() {
        SharedCloudSettings.Holder holder = sharedHolder();
        assertEquals(FairClouds.DEFAULTS, holder.fairClouds());
        FairClouds chosen = FairClouds.DEFAULTS.withDensity(60).withTall(10);
        SharedCloudChoice.applyFairClouds(chosen);
        assertEquals(chosen, holder.fairClouds());
        assertEquals(0.6f, LiteLightsOptions.CLOUD_DENSITY.value(), 1.0e-6f);
        assertTrue(LiteLightsOptions.CLOUD_DENSITY_SHARED.get());
    }

    private static SharedCloudSettings.Holder sharedHolder() {
        for (SharedCloudSettings.Holder holder : SharedCloudSettings.holders()) {
            if (holder.owner().equals("litelights")) {
                return holder;
            }
        }
        SharedCloudChoice.register();
        return SharedCloudSettings.owner();
    }
}
