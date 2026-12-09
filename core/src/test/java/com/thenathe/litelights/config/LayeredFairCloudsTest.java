package com.thenathe.litelights.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.thenathe.layeredclouds.FairClouds;
import com.thenathe.layeredclouds.LayeredChunks;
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
 * The Layered clouds' density and size rows (layered-density-123) and Clear patches (fair-125): their defaults are the
 * library's, a settings file from 1.2.1 keeps every value it had and takes the defaults for these, one from 1.2.2 keeps
 * its five rows as saved and takes the default Clear patches, every row is read with Layered Clouds 1.4.0's meaning
 * (clouds-124: rounded shapes), and the holder Almanac's screen goes through reads and changes them and the detail.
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
        assertEquals(FairClouds.ONE_FOUR_DEFAULTS, SharedCloudChoice.fairCloudsNow());
        assertEquals(LayeredChunks.DEFAULT_DETAIL, SharedCloudChoice.detailNow());
    }

    @Test
    void the121SizesStillDraw121sSky() {
        SharedCloudChoice.applyFairClouds(new FairClouds(50, false, 100, 0, 20, 0));
        FairClouds now = SharedCloudChoice.fairCloudsNow();
        assertEquals(FairClouds.Shapes.ONE_FOUR, now.shapes());
        assertFalse(now.rounded(), "1.0.0's sizes keep 1.0.0's stepped shapes");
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
        assertEquals(FairClouds.ONE_FOUR_DEFAULTS, SharedCloudChoice.fairCloudsNow());
        assertEquals(LayeredChunks.DEFAULT_DETAIL, SharedCloudChoice.detailNow());

        FairClouds chosen = new FairClouds(35, false, 260, 15, 70, 45);
        SharedCloudChoice.applyFairClouds(chosen);
        file.save();
        JsonObject options = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("options");
        assertEquals(0.35f, options.get("sky.cloud_density").getAsFloat(), 1.0e-6f);
        assertEquals(false, options.get("sky.cloud_density_shared").getAsBoolean());
        LiteLightsConfig.registry().resetAll();
        file.load();
        assertEquals(chosen.withShapes(FairClouds.Shapes.ONE_FOUR), SharedCloudChoice.fairCloudsNow());
        assertEquals(3, LiteLightsOptions.CLOUD_LEVELS.value());
    }

    @Test
    void aFileFrom122KeepsItsRowsAsSavedAndTakesTheDefaultClearPatches() throws IOException {
        Path path = folder.resolve("litelights.json");
        // 1.2.2 saved every row, at its defaults here.
        String saved = """
                {
                  "schema": 4,
                  "options": {
                    "sky.clouds": "layered",
                    "sky.cloud_density": 1.0,
                    "sky.cloud_density_shared": true,
                    "sky.cloud_largest": 2.0,
                    "sky.cloud_size_variation": 0.6,
                    "sky.cloud_tall": 0.5
                  }
                }""";
        Files.writeString(path, saved);
        ConfigFile file = new ConfigFile(path, LiteLightsConfig.registry(), ConfigMigrations.standard());
        file.load();
        assertEquals(saved, Files.readString(path), "loading doesn't rewrite the file");
        assertEquals(2.0f, LiteLightsOptions.CLOUD_LARGEST.value());
        assertEquals(0.5f, LiteLightsOptions.CLOUD_TALL.value());
        assertEquals(0.3f, LiteLightsOptions.CLOUD_CLEAR_PATCHES.value(), 1.0e-6f);
        // The same values as the 1.2.x defaults, with 1.4.0's meaning: the larger largest clouds and the rounded
        // shapes come without a change.
        FairClouds now = SharedCloudChoice.fairCloudsNow();
        assertEquals(FairClouds.ONE_FOUR_DEFAULTS, now);
        assertTrue(now.rounded());
        file.save();
        JsonObject options = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("options");
        assertEquals(2.0f, options.get("sky.cloud_largest").getAsFloat(), 1.0e-6f);
        assertEquals(0.5f, options.get("sky.cloud_tall").getAsFloat(), 1.0e-6f);
    }

    @Test
    void theSharedHolderReadsAndChangesTheRows() {
        SharedCloudSettings.Holder holder = sharedHolder();
        assertEquals(FairClouds.ONE_FOUR_DEFAULTS, holder.fairClouds());
        FairClouds chosen = FairClouds.ONE_FOUR_DEFAULTS.withDensity(60).withTall(10).withClearPatches(70);
        SharedCloudChoice.applyFairClouds(chosen);
        assertEquals(chosen, holder.fairClouds());
        assertEquals(0.6f, LiteLightsOptions.CLOUD_DENSITY.value(), 1.0e-6f);
        assertEquals(0.7f, LiteLightsOptions.CLOUD_CLEAR_PATCHES.value(), 1.0e-6f);
        assertTrue(LiteLightsOptions.CLOUD_DENSITY_SHARED.get());
        // Settings from an Almanac built before 1.3.0 have no Clear patches: the row keeps its own.
        SharedCloudChoice.applyFairClouds(new FairClouds(80, true, 150, 40, 30));
        assertEquals(0.8f, LiteLightsOptions.CLOUD_DENSITY.value(), 1.0e-6f);
        assertEquals(0.7f, LiteLightsOptions.CLOUD_CLEAR_PATCHES.value(), 1.0e-6f);

        assertTrue(holder.keepsDetail());
        assertEquals(LayeredChunks.DEFAULT_DETAIL, holder.detail());
        holder.setDetail(175);
        assertEquals(1.75f, LiteLightsOptions.CLOUD_DETAIL.value(), 1.0e-6f);
        assertEquals(175, holder.detail());
        holder.setDetail(1000);
        assertEquals(LayeredChunks.MOST_DETAIL, holder.detail());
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
