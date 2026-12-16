package com.thenathe.litelights.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.thenathe.litelights.config.LiteLightsOptions.StormClouds;
import com.thenathe.litelights.config.LiteLightsOptions.StormType;
import com.thenathe.litelights.render.RenderSettings;
import com.thenathe.litelights.render.RenderSettingsAccess;
import com.thenathe.litelights.render.RenderSettingsFeed;
import com.thenathe.litelights.render.feature.particles.HazeField;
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
 * 1.3.7's mist step: the 3D puffs, the Classic billboards and Mist style went, and Sand drifts, End
 * mist and Nether ash haze were split from the rows they were part of. Each new row starts from
 * that row's saved value, and a file whose Mist style was 3D puffs or Classic loads into the Mist
 * field with every other value kept.
 */
class MistRowsMigrationTest {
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

    private static JsonObject migrated(String options) {
        JsonObject root = JsonParser.parseString("{\"schema\": 6, \"options\": {" + options + "}}").getAsJsonObject();
        assertEquals(ConfigMigrations.CURRENT_SCHEMA, ConfigMigrations.standard().migrate(root, 6));
        return root.getAsJsonObject("options");
    }

    private static RenderSettings liveSettings() {
        RenderSettingsFeed.refresh();
        return RenderSettingsAccess.current();
    }

    /** The file 1.3.6 saves with every row at its default, with the given changes. */
    private static String file136(String... changes) throws IOException {
        String written;
        try (InputStream stream = MistRowsMigrationTest.class.getResourceAsStream("/config/litelights-1.3.6.json")) {
            written = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
        for (int i = 0; i < changes.length; i += 2) {
            assertTrue(written.contains(changes[i]), changes[i] + " is in the 1.3.6 file");
            written = written.replace(changes[i], changes[i + 1]);
        }
        return written;
    }

    @Test
    void eachNewRowStartsFromTheRowItWasSplitFrom() {
        JsonObject off = migrated("\"weather.drifting_sand\": false, \"dimensions.end.motes\": false, "
            + "\"particles.dust_below_ground\": \"off\"");
        assertFalse(off.get("weather.sand_drifts").getAsBoolean());
        assertFalse(off.get("dimensions.end.mist").getAsBoolean());
        assertFalse(off.get("dimensions.nether.ash_haze").getAsBoolean());
        assertFalse(off.get("weather.drifting_sand").getAsBoolean(), "the old rows keep their values");
        assertFalse(off.get("dimensions.end.motes").getAsBoolean());

        JsonObject on = migrated("\"weather.drifting_sand\": true, \"dimensions.end.motes\": true, "
            + "\"particles.dust_below_ground\": \"spotless\"");
        assertTrue(on.get("weather.sand_drifts").getAsBoolean());
        assertTrue(on.get("dimensions.end.mist").getAsBoolean());
        assertTrue(on.get("dimensions.nether.ash_haze").getAsBoolean(), "any amount of dust below ground kept some ash haze");
    }

    @Test
    void aRowAlreadyThereOrAnUnreadableValueIsLeftAlone() {
        JsonObject kept = migrated("\"weather.drifting_sand\": false, \"weather.sand_drifts\": true, "
            + "\"particles.dust_below_ground\": \"off\", \"dimensions.nether.ash_haze\": true");
        assertTrue(kept.get("weather.sand_drifts").getAsBoolean());
        assertTrue(kept.get("dimensions.nether.ash_haze").getAsBoolean());

        JsonObject unreadable = migrated("\"weather.drifting_sand\": \"maybe\", \"dimensions.end.motes\": 3, "
            + "\"particles.dust_below_ground\": false");
        assertFalse(unreadable.has("weather.sand_drifts"));
        assertFalse(unreadable.has("dimensions.end.mist"));
        assertFalse(unreadable.has("dimensions.nether.ash_haze"));
        assertFalse(migrated("\"particles.pollen\": true").has("weather.sand_drifts"), "nothing saved, nothing to do");
    }

    @Test
    void anOlderFileRunsEveryStepUpToTheMist() {
        // 1.2.3's Dust specks Off becomes Below ground Off, and that the ash haze.
        JsonObject root = JsonParser.parseString("{\"schema\": 4, \"options\": {\"particles.dust\": false}}").getAsJsonObject();
        assertEquals(ConfigMigrations.CURRENT_SCHEMA, ConfigMigrations.standard().migrate(root, 4));
        assertFalse(root.getAsJsonObject("options").get("dimensions.nether.ash_haze").getAsBoolean());
    }

    @Test
    void everyOldMistStyleLoadsIntoTheMistFieldWithItsSettings() throws IOException {
        Path path = folder.resolve("litelights.json");
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            for (String style : new String[] {"puffs", "billboards", "field"}) {
                Files.deleteIfExists(folder.resolve("litelights.json.schema6.bak"));
                String written = file136("\"weather.mist_style\": \"field\"", "\"weather.mist_style\": \"" + style + "\"",
                    "\"weather.mist_distance\": 112", "\"weather.mist_distance\": 64",
                    "\"weather.mist_layers\": 1", "\"weather.mist_layers\": 3",
                    "\"weather.storms.blizzard.clouds\": \"follow_density\"", "\"weather.storms.blizzard.clouds\": \"off\"");
                Files.writeString(path, written);
                JsonObject before = JsonParser.parseString(written).getAsJsonObject().getAsJsonObject("options");

                ConfigFile file = new ConfigFile(path, registry, ConfigMigrations.standard());
                file.load();
                assertNull(file.notSavingReason(), style + " loads without an error");
                assertTrue(LiteLightsOptions.RAIN_MIST.on());
                assertEquals(64, LiteLightsOptions.MIST_DISTANCE.value(), style);
                assertEquals(3, LiteLightsOptions.MIST_LAYERS.value(), style);
                assertEquals(StormClouds.OFF, LiteLightsOptions.storm(StormType.BLIZZARD).clouds().get());
                assertEquals(StormClouds.FOLLOW_DENSITY, LiteLightsOptions.storm(StormType.HABOOB).clouds().get());
                assertTrue(HazeField.anySource(liveSettings()), style + " gets the Mist field");
                assertTrue(LiteLightsOptions.MIST_DISTANCE.active(), "Mist distance stays usable");
                assertTrue(Files.exists(folder.resolve("litelights.json.schema6.bak")), "the 1.3.6 file is backed up first");

                file.save();
                JsonObject saved = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                assertEquals(ConfigMigrations.CURRENT_SCHEMA, saved.get("schema").getAsInt());
                JsonObject after = saved.getAsJsonObject("options");
                for (String key : before.keySet()) {
                    assertEquals(before.get(key), after.get(key), key + " is saved as 1.3.6 saved it");
                }
                assertEquals(style, after.get("weather.mist_style").getAsString(), "the old style stays in the file, unread");
                assertFalse(saved.has("unreadable") && saved.getAsJsonObject("unreadable").size() > 0, "nothing was unreadable");
                registry.resetAll();
            }
        } finally {
            registry.resetAll();
        }
    }

    @Test
    void aFileWithTheOldRowsOffKeepsTheNewOnesOff() throws IOException {
        Path path = folder.resolve("litelights.json");
        Files.writeString(path, file136("\"weather.drifting_sand\": true", "\"weather.drifting_sand\": false",
            "\"dimensions.end.motes\": true", "\"dimensions.end.motes\": false",
            "\"particles.dust_below_ground\": \"dusty\"", "\"particles.dust_below_ground\": \"off\"",
            "\"weather.mist_style\": \"field\"", "\"weather.mist_style\": \"puffs\""));
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            ConfigFile file = new ConfigFile(path, registry, ConfigMigrations.standard());
            file.load();
            assertFalse(LiteLightsOptions.DRIFTING_SAND.on());
            assertFalse(LiteLightsOptions.SAND_DRIFTS.on());
            assertFalse(LiteLightsOptions.END_MOTES.on());
            assertFalse(LiteLightsOptions.END_MIST.on());
            assertEquals(LiteLightsOptions.DustAmount.OFF, LiteLightsOptions.DUST_BELOW_GROUND.get());
            assertFalse(LiteLightsOptions.NETHER_ASH_HAZE.on());
            assertTrue(LiteLightsOptions.RAIN_MIST.on(), "the rain's mist is still there");
            assertTrue(LiteLightsOptions.SANDSTORMS.on());

            // Loading the upgraded file again changes nothing.
            file.save();
            registry.resetAll();
            file.load();
            assertFalse(LiteLightsOptions.SAND_DRIFTS.on());
            assertFalse(LiteLightsOptions.END_MIST.on());
            assertFalse(LiteLightsOptions.NETHER_ASH_HAZE.on());
        } finally {
            registry.resetAll();
        }
    }

    @Test
    void aDefaultFileHasEveryNewRowOn() throws IOException {
        Path path = folder.resolve("litelights.json");
        Files.writeString(path, file136());
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            new ConfigFile(path, registry, ConfigMigrations.standard()).load();
            assertTrue(LiteLightsOptions.SAND_DRIFTS.on());
            assertTrue(LiteLightsOptions.END_MIST.on());
            assertTrue(LiteLightsOptions.NETHER_ASH_HAZE.on());
            assertFalse(LiteLightsOptions.SAND_DRIFTS.isChanged(), "at the default, as a new install has it");
        } finally {
            registry.resetAll();
        }
    }

    @Test
    void theMistFieldTurnsOffOnlyWithEveryRowThatDrawsIt() {
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            registry.resetAll();
            LiteLightsOptions.PARTICLE_DENSITY.set(LiteLightsOptions.ParticleDensity.OFF);
            assertTrue(HazeField.anySource(liveSettings()), "the field draws no particles");
            assertTrue(LiteLightsOptions.MIST_DISTANCE.active());
            for (BoolOption row : new BoolOption[] {LiteLightsOptions.RAIN_MIST, LiteLightsOptions.SAND_DRIFTS,
                    LiteLightsOptions.SANDSTORMS, LiteLightsOptions.NETHER_ASH_HAZE, LiteLightsOptions.END_MIST}) {
                assertTrue(HazeField.anySource(liveSettings()), row.id() + " still on");
                row.set(false);
            }
            assertFalse(HazeField.anySource(liveSettings()));
            assertFalse(LiteLightsOptions.MIST_DISTANCE.active());
            assertFalse(LiteLightsOptions.MIST_LAYERS.active());
        } finally {
            registry.resetAll();
        }
    }
}
