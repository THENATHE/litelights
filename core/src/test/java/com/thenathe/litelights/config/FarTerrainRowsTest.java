package com.thenathe.litelights.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.thenathe.litelights.render.modules.ModuleRows;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The far terrain module's own rows, declared through the internal API (ModuleSettings): they are
 * core options like any other, saved under their ids and read back, with the defaults round 2
 * chose (off, 4 km, Medium, Auto, Auto) and the Experimental tag on the switch.
 */
class FarTerrainRowsTest {
    @TempDir
    static Path configFolder;

    @TempDir
    Path folder;

    @BeforeAll
    static void declare() {
        if (!LiteLightsConfig.loaded()) {
            LiteLightsConfig.useFile(configFolder.resolve("litelights.json"));
        }
        LiteLightsConfig.init();
        ModuleRows.declareFarTerrain();
    }

    private static Map<String, Option<?>> options() {
        return LiteLightsConfig.registry().all().stream().collect(Collectors.toMap(Option::id, Function.identity()));
    }

    @Test
    void rowsAreOnTheFarTerrainPageWithTheirDefaults() {
        Map<String, Option<?>> options = options();
        Option<?> enabled = options.get("far_terrain.enabled");
        assertEquals(true, enabled.defaultValue(), "on by default since 1.3.1, the owner's choice (defaults131)");
        assertEquals("litelights.tag.experimental", enabled.tagKey());
        assertEquals("far_terrain", enabled.page());
        assertEquals("far_terrain", enabled.feature().id());
        assertEquals(Cost.MEDIUM, enabled.cost());
        assertEquals("KM_4", options.get("far_terrain.distance").defaultValue().toString());
        assertEquals("MEDIUM", options.get("far_terrain.detail").defaultValue().toString());
        assertEquals("AUTO", options.get("far_terrain.video_memory").defaultValue().toString());
        assertEquals("AUTO", options.get("far_terrain.threads").defaultValue().toString());
        assertEquals(true, options.get("far_terrain.lights").defaultValue(), "far lights on with far terrain");
        assertEquals("FULL", options.get("far_terrain.water_look").defaultValue().toString(), "far water keeps the near water's look");
        assertEquals(false, options.get("far_terrain.grass_sides").defaultValue(), "far grass sides as the game draws them without LambdaBetterGrass");
        assertTrue(options.get("far_terrain.grass_sides").defaultFollowsInstalledMods(), "and on beside it (GrassSidesDefaultTest)");
        assertEquals(true, options.get("far_terrain.fog_blend").defaultValue(), "far land fades into the fog as near land does");
        for (String id : new String[] {"far_terrain.distance", "far_terrain.detail", "far_terrain.video_memory", "far_terrain.threads",
            "far_terrain.lights", "far_terrain.water_look", "far_terrain.fog_blend", "far_terrain.grass_sides"}) {
            assertEquals(enabled, options.get(id).needs(), id + " is greyed out while the switch is off");
        }
    }

    @Test
    void savedValuesLoadBack() throws IOException {
        Path path = folder.resolve("litelights.json");
        Files.writeString(path, """
                {
                  "schema": 3,
                  "options": {
                    "far_terrain.enabled": true,
                    "far_terrain.distance": "km_8",
                    "far_terrain.detail": "high",
                    "far_terrain.video_memory": "gb_1",
                    "far_terrain.threads": "two",
                    "far_terrain.water_look": "plain",
                    "far_terrain.fog_blend": false
                  }
                }""");
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            ConfigFile file = new ConfigFile(path, registry, ConfigMigrations.standard());
            file.load();
            Map<String, Option<?>> options = options();
            assertEquals(true, options.get("far_terrain.enabled").get());
            assertEquals("KM_8", options.get("far_terrain.distance").get().toString());
            assertEquals("HIGH", options.get("far_terrain.detail").get().toString());
            assertEquals("GB_1", options.get("far_terrain.video_memory").get().toString());
            assertEquals("TWO", options.get("far_terrain.threads").get().toString());
            assertEquals("PLAIN", options.get("far_terrain.water_look").get().toString());
            assertEquals(false, options.get("far_terrain.fog_blend").get());

            file.save();
            JsonObject saved = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("options");
            assertTrue(saved.get("far_terrain.enabled").getAsBoolean());
            assertEquals("km_8", saved.get("far_terrain.distance").getAsString());
            assertEquals("two", saved.get("far_terrain.threads").getAsString());
            assertFalse(saved.get("far_terrain.fog_blend").getAsBoolean());
        } finally {
            registry.resetAll();
        }
    }

    @Test
    void aFileWithoutTheRowsTakesTheirDefaults() throws IOException {
        Path path = folder.resolve("litelights.json");
        Files.writeString(path, """
                {
                  "schema": 3,
                  "options": { "shadows.reach": 192 }
                }""");
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            new ConfigFile(path, registry, ConfigMigrations.standard()).load();
            assertTrue((Boolean) options().get("far_terrain.enabled").get(), "a file from before far terrain: the new default, on");
            assertEquals("KM_4", options().get("far_terrain.distance").get().toString());
            assertTrue((Boolean) options().get("far_terrain.fog_blend").get(), "a file from before Fade into the fog: the fade, as before");
        } finally {
            registry.resetAll();
        }
    }

    @Test
    void snowOnFarTerrainIsFarTerrainsOwnRowOnByDefault() {
        Option<?> farSnow = options().get("weather.visual_snow.far");
        assertEquals(true, farSnow.defaultValue(), "on: far land carries the snow the near land has");
        assertEquals("far_terrain", farSnow.page());
        assertEquals("far_terrain", farSnow.feature().id());
        assertEquals(options().get("far_terrain.enabled"), farSnow.needs(), "greyed out only while far terrain is off");
        BoolOption farTerrain = (BoolOption) options().get("far_terrain.enabled");
        farTerrain.set(true);
        LiteLightsOptions.VISUAL_SNOW.set(false);
        try {
            assertTrue(farSnow.active(), "Visual snow off doesn't touch it");
            farTerrain.set(false);
            assertFalse(farSnow.active(), "far terrain off does");
        } finally {
            LiteLightsOptions.VISUAL_SNOW.reset();
            farTerrain.reset();
        }
    }

    /**
     * Files saved by 1.1.4 and before, when Snow on far terrain sat under Visual snow: every file
     * holds the row (every value is saved), on unless the player turned it off.
     */
    @Test
    void snowOnFarTerrainSavedBy114CarriesOver() throws IOException {
        assertEquals(true, farSnowAfterLoading("\"weather.visual_snow\": true, \"weather.visual_snow.far\": true"),
            "Visual snow and far snow on: far snow stays on");
        assertEquals(false, farSnowAfterLoading("\"weather.visual_snow\": true, \"weather.visual_snow.far\": false"),
            "far snow turned off under Visual snow: stays off");
        assertEquals(false, farSnowAfterLoading("\"weather.visual_snow\": false, \"weather.visual_snow.far\": false"),
            "turned off, then Visual snow off: stays off");
        assertEquals(true, farSnowAfterLoading("\"weather.visual_snow\": false, \"weather.visual_snow.far\": true"),
            "never touched, Visual snow off (the old default): on, the new default");
        assertEquals(true, farSnowAfterLoading("\"shadows.reach\": 192"), "a file from before the row: the default");
    }

    private Object farSnowAfterLoading(String values) throws IOException {
        Path path = folder.resolve("litelights.json");
        Files.writeString(path, "{ \"schema\": 3, \"options\": { " + values + " } }");
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            ConfigFile file = new ConfigFile(path, registry, ConfigMigrations.standard());
            file.load();
            Object loaded = options().get("weather.visual_snow.far").get();
            file.save();
            JsonObject saved = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("options");
            assertEquals(loaded, saved.get("weather.visual_snow.far").getAsBoolean(), "saved back under its old name");
            return loaded;
        } finally {
            registry.resetAll();
        }
    }

    @Test
    void progressOnScreenIsOnAsABossBarBesideDoingNow() {
        Map<String, Option<?>> options = options();
        Option<?> progress = options.get("far_terrain.progress");
        assertEquals(true, progress.defaultValue(), "on by default, the owner's choice (1.3.7)");
        assertEquals("far_seed_generation", progress.section(), "beside Doing now");
        assertEquals(options.get("far_terrain.enabled"), progress.needs(), "it covers reading and meshing too, so it needs far terrain, not seed generation");
        assertEquals("BOSS_BAR", options.get("far_terrain.progress_style").defaultValue().toString(), "the boss bar by default, the owner's choice");
        assertEquals("AUTO", options.get("far_terrain.progress_position").defaultValue().toString());
        assertEquals(progress, options.get("far_terrain.progress_style").needs());
        assertEquals(progress, options.get("far_terrain.progress_position").needs());
    }

    @Test
    void a136FileKeepsItsValuesAndTakesTheProgressDefaults() throws IOException {
        Path path = folder.resolve("litelights.json");
        Files.writeString(path, """
                {
                  "schema": 3,
                  "options": {
                    "far_terrain.enabled": true,
                    "far_terrain.distance": "km_2",
                    "far_terrain.seed_generation": true,
                    "far_terrain.seed_first_fill": "blocks_32k"
                  }
                }""");
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            new ConfigFile(path, registry, ConfigMigrations.standard()).load();
            Map<String, Option<?>> options = options();
            assertEquals("KM_2", options.get("far_terrain.distance").get().toString());
            assertEquals(true, options.get("far_terrain.seed_generation").get());
            assertEquals("BLOCKS_32K", options.get("far_terrain.seed_first_fill").get().toString());
            assertEquals(true, options.get("far_terrain.progress").get());
            assertEquals("BOSS_BAR", options.get("far_terrain.progress_style").get().toString());
            assertEquals("AUTO", options.get("far_terrain.progress_position").get().toString());
        } finally {
            registry.resetAll();
        }
    }

    @Test
    void waitForDetailIsOnBySeedGeneration() {
        Map<String, Option<?>> options = options();
        Option<?> wait = options.get("far_terrain.seed_wait_for_detail");
        assertEquals(true, wait.defaultValue(), "on by default: the coarse stand-ins stay out of sight on a first fill");
        assertEquals("far_terrain", wait.page());
        assertEquals(options.get("far_terrain.seed_generation"), wait.needs(), "greyed out while Seed generation is off");
    }

    @Test
    void keepRefiningIsOffAndItsRowsFollowIt() {
        Map<String, Option<?>> options = options();
        Option<?> refining = options.get("far_terrain.seed_refining");
        assertEquals(false, refining.defaultValue(), "off by default: each pass costs video memory and drawing time");
        assertEquals(options.get("far_terrain.seed_generation"), refining.needs(), "greyed out while Seed generation is off");
        assertEquals("TWO", options.get("far_terrain.seed_refine_passes").defaultValue().toString());
        assertEquals("LOW", options.get("far_terrain.seed_refine_impact").defaultValue().toString());
        assertEquals("FPS_30", options.get("far_terrain.seed_refine_pause").defaultValue().toString());
        assertEquals(true, options.get("far_terrain.seed_refine_features").defaultValue(), "the game's features come with refining");
        for (String row : new String[] {"far_terrain.seed_refine_features", "far_terrain.seed_refine_passes", "far_terrain.seed_refine_impact",
            "far_terrain.seed_refine_pause"}) {
            assertEquals(refining, options.get(row).needs(), row + " is greyed out while Keep refining is off");
        }
    }

    @Test
    void firstFillReachesPastTheDistanceBySeedGeneration() {
        Map<String, Option<?>> options = options();
        Option<?> firstFill = options.get("far_terrain.seed_first_fill");
        assertEquals("BLOCKS_64K", firstFill.defaultValue().toString(), "64k by default, the owner's choice");
        assertEquals(options.get("far_terrain.seed_generation"), firstFill.needs(), "greyed out while Seed generation is off");
        assertEquals("far_terrain", firstFill.page());
    }

    /**
     * Refining distance is 1.2.3's Refining passes under a new name: the same id and values, so a
     * saved choice loads as it was, and each choice reads as the distance it gives at the Detail chosen.
     */
    @Test
    void refiningDistanceKeepsTheSavedPassesAndReadsAsDistances() throws IOException {
        Path path = folder.resolve("litelights.json");
        Files.writeString(path, """
                {
                  "schema": 3,
                  "options": {
                    "far_terrain.seed_refining": true,
                    "far_terrain.seed_refine_passes": "three",
                    "far_terrain.detail": "medium"
                  }
                }""");
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            ConfigFile file = new ConfigFile(path, registry, ConfigMigrations.standard());
            file.load();
            EnumOption<?> distance = (EnumOption<?>) options().get("far_terrain.seed_refine_passes");
            assertEquals("THREE", distance.get().toString());
            assertEquals(List.of("512 blocks", "1 km", "2 km"), labels(distance));
            EnumOption<?> detail = (EnumOption<?>) options().get("far_terrain.detail");
            setByName(detail, "HIGH");
            assertEquals(List.of("1 km", "2 km", "4 km (most)"), labels(distance), "the labels follow Detail");
            setByName(detail, "ULTRA");
            assertEquals(List.of("2 km", "4 km (most)", "4 km (most)"), labels(distance));
            setByName(detail, "LOW");
            assertEquals(List.of("256 blocks", "512 blocks", "1 km"), labels(distance));

            file.save();
            JsonObject saved = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("options");
            assertEquals("three", saved.get("far_terrain.seed_refine_passes").getAsString(), "saved under its old id and value");
        } finally {
            registry.resetAll();
        }
    }

    /** The labels as the page shows them, with the far terrain module's translations. */
    private static <E extends Enum<E>> List<String> labels(EnumOption<E> option) {
        Map<String, String> english = Map.of(
            "litelights.option.far_terrain.seed_refine_passes.blocks", "%s blocks",
            "litelights.option.far_terrain.seed_refine_passes.km", "%s km",
            "litelights.option.far_terrain.seed_refine_passes.most", "%s (most)");
        List<String> labels = new ArrayList<>();
        for (E choice : option.choices()) {
            labels.add(render(option.choiceLabel(choice), english));
        }
        return labels;
    }

    private static String render(Component component, Map<String, String> english) {
        if (!(component.getContents() instanceof TranslatableContents translated)) {
            return component.getString();
        }
        Object[] arguments = translated.getArgs();
        Object[] rendered = new Object[arguments.length];
        for (int i = 0; i < arguments.length; i++) {
            rendered[i] = arguments[i] instanceof Component inner ? render(inner, english) : arguments[i];
        }
        return String.format(english.get(translated.getKey()), rendered);
    }

    private static <E extends Enum<E>> void setByName(EnumOption<E> option, String name) {
        for (E choice : option.choices()) {
            if (choice.name().equals(name)) {
                option.set(choice);
            }
        }
    }

    @Test
    void aFileSavedBy111LoadsWholeAndWaitForDetailTakesItsDefault() throws IOException {
        Path path = folder.resolve("litelights.json");
        Files.writeString(path, """
                {
                  "schema": 3,
                  "options": {
                    "far_terrain.enabled": true,
                    "far_terrain.distance": "km_8",
                    "far_terrain.detail": "high",
                    "far_terrain.seed_generation": true,
                    "far_terrain.water_look": "plain",
                    "shadows.reach": 192
                  }
                }""");
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            ConfigFile file = new ConfigFile(path, registry, ConfigMigrations.standard());
            file.load();
            Map<String, Option<?>> options = options();
            assertEquals(true, options.get("far_terrain.enabled").get());
            assertEquals("KM_8", options.get("far_terrain.distance").get().toString());
            assertEquals("HIGH", options.get("far_terrain.detail").get().toString());
            assertEquals(true, options.get("far_terrain.seed_generation").get());
            assertEquals("PLAIN", options.get("far_terrain.water_look").get().toString());
            assertEquals(192, ((Number) options.get("shadows.reach").get()).intValue());
            assertEquals(true, options.get("far_terrain.seed_wait_for_detail").get());
            assertEquals(false, options.get("far_terrain.seed_refining").get(), "Keep refining starts off");

            file.save();
            JsonObject saved = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("options");
            assertTrue(saved.get("far_terrain.seed_generation").getAsBoolean(), "nothing the 1.1.1 file held is lost on saving");
            assertEquals("km_8", saved.get("far_terrain.distance").getAsString());
        } finally {
            registry.resetAll();
        }
    }
}
