package com.thenathe.litelights.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.thenathe.litelights.render.modules.ModuleRows;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Foam needs more than (water135) is new in 1.3.5. A file 1.3.4 wrote (every 1.3.4 key, with Foam
 * only against blocks and Enhanced water turned off) loads with every value as it was, and the new
 * row at its default of 1.
 */
class FoamMinBlocksUpgradeTest {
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
        ModuleRows.declareFarTerrain();
    }

    @Test
    void theRowIsAWholeNumberFrom0To16StartingAt1() {
        assertEquals(1, LiteLightsOptions.FOAM_MIN_BLOCKS.defaultValue());
        assertEquals(0, LiteLightsOptions.FOAM_MIN_BLOCKS.min());
        assertEquals(16, LiteLightsOptions.FOAM_MIN_BLOCKS.max());
    }

    @Test
    void aFileFrom134KeepsEveryValueAndGetsTheDefault() throws IOException {
        Path path = folder.resolve("litelights.json");
        String written;
        try (InputStream stream = FoamMinBlocksUpgradeTest.class.getResourceAsStream("/config/litelights-1.3.4.json")) {
            written = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        Files.writeString(path, written);
        JsonObject before = JsonParser.parseString(written).getAsJsonObject().getAsJsonObject("options");
        assertFalse(before.has("water.foam_min_blocks"), "1.3.4 had no such row");
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            ConfigFile file = new ConfigFile(path, registry, ConfigMigrations.standard());
            file.load();
            assertEquals(1, LiteLightsOptions.FOAM_MIN_BLOCKS.value());
            assertFalse(LiteLightsOptions.EDGE_FOAM_BLOCKS_ONLY.on());
            assertFalse(LiteLightsOptions.ENHANCED_WATER.on());
            // 1.3.4 needed no step of its own; 1.3.7's mist step is the only one it goes through.
            assertTrue(Files.exists(folder.resolve("litelights.json.schema6.bak")), "backed up before the mist step");

            file.save();
            JsonObject after = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("options");
            for (String key : before.keySet()) {
                assertEquals(before.get(key), after.get(key), key + " is saved as 1.3.4 saved it");
            }
            assertEquals(1, after.get("water.foam_min_blocks").getAsInt());
        } finally {
            registry.resetAll();
        }
    }
}
