package com.thenathe.litelights.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The game speed-ups on General (optim-134): on by default and for every settings file saved before
 * them, together in one section, and each saved by its own id without touching anything else.
 */
class SpeedUpOptionsTest {
    private static final List<BoolOption> SPEED_UPS = List.of(
        LiteLightsOptions.AMBIENT_PARTICLE_CACHE, LiteLightsOptions.STILL_SOUND_LISTENER, LiteLightsOptions.RENDERER_LOOKUP);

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
    void onByDefaultAndTogetherOnGeneral() {
        for (BoolOption option : SPEED_UPS) {
            assertTrue(option.defaultValue(), option.id());
            assertEquals(Pages.GENERAL, option.page(), option.id());
            assertEquals("speed_ups", option.section(), option.id());
        }
    }

    @Test
    void aFileFrom133LoadsThemOnAndKeepsEverythingElse() throws IOException {
        Path path = folder.resolve("litelights.json");
        Files.writeString(path, """
                {
                  "schema": 6,
                  "options": {
                    "fog.density": 1.25,
                    "general.shader_loop_caps": false
                  }
                }""");
        ConfigFile file = new ConfigFile(path, LiteLightsConfig.registry(), ConfigMigrations.standard());
        file.load();
        for (BoolOption option : SPEED_UPS) {
            assertTrue(option.on(), option.id());
        }
        assertEquals(1.25f, LiteLightsOptions.FOG_DENSITY.value(), 1.0e-6f);
        assertFalse(LiteLightsOptions.SHADER_LOOP_CAPS.on());

        LiteLightsOptions.STILL_SOUND_LISTENER.set(false);
        file.save();
        JsonObject options = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("options");
        assertFalse(options.get("general.speed_ups.still_sound_listener").getAsBoolean());
        LiteLightsConfig.registry().resetAll();
        file.load();
        assertFalse(LiteLightsOptions.STILL_SOUND_LISTENER.on());
        assertTrue(LiteLightsOptions.AMBIENT_PARTICLE_CACHE.on());
        assertTrue(LiteLightsOptions.RENDERER_LOOKUP.on());
    }
}
