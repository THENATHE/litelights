package com.thenathe.litelights.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.thenathe.litelights.gui.PageModel;
import com.thenathe.litelights.gui.RowValue;
import com.thenathe.litelights.render.RenderSettings;
import com.thenathe.litelights.render.RenderSettingsFeed;
import com.thenathe.litelights.render.RenderSettingsAccess;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Mist wisp detail (mist-wisps-121): Per pixel by default and for every settings file saved before
 * it, on the Fog page beside Mist banks, off the page while the mist banks can't show, and saved by
 * its own id.
 */
class MistWispsOptionTest {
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
    void perPixelIsTheDefaultBesideTheMistBanks() {
        assertEquals(LiteLightsOptions.MistWisps.PER_PIXEL, LiteLightsOptions.MIST_WISPS.defaultValue());
        assertEquals("fog.mist_wisps", LiteLightsOptions.MIST_WISPS.id());
        assertEquals(LiteLightsOptions.MIST_BANKS.page(), LiteLightsOptions.MIST_WISPS.page());
        assertEquals(LiteLightsOptions.MIST_BANKS.section(), LiteLightsOptions.MIST_WISPS.section());
        assertEquals(Cost.LOW, LiteLightsOptions.MIST_WISPS.costOf(LiteLightsOptions.MistWisps.PER_VERTEX));
    }

    @Test
    void theRowIsOnThePageOnlyWhileTheMistBanksCanShow() {
        assertTrue(onPage(), "Haze with mist banks shows it");
        LiteLightsOptions.MIST_BANKS.set(false);
        assertFalse(onPage(), "no mist banks, no wisps");
        LiteLightsOptions.MIST_BANKS.set(true);
        LiteLightsOptions.FOG_LOOK.set(LiteLightsOptions.FogLook.VANILLA);
        assertFalse(onPage(), "vanilla's fog has no mist banks");
        LiteLightsOptions.FOG_LOOK.set(LiteLightsOptions.FogLook.OFF);
        assertFalse(onPage(), "nor does no fog");
    }

    @Test
    void theChoiceReachesTheRenderSettings() {
        LiteLightsOptions.MIST_WISPS.set(LiteLightsOptions.MistWisps.PER_VERTEX);
        RenderSettingsFeed.refresh();
        assertEquals(RenderSettings.MistWisps.PER_VERTEX, RenderSettingsAccess.current().fog().mistWisps());
        LiteLightsOptions.MIST_WISPS.reset();
        RenderSettingsFeed.refresh();
        assertEquals(RenderSettings.MistWisps.PER_PIXEL, RenderSettingsAccess.current().fog().mistWisps());
    }

    @Test
    void aFileFromBeforeLoadsPerPixelAndAChoiceIsSavedByItsId() throws IOException {
        Path path = folder.resolve("litelights.json");
        Files.writeString(path, """
                {
                  "schema": 3,
                  "options": {
                    "fog.look": "haze",
                    "fog.mist_banks": true,
                    "fog.density": 1.25
                  }
                }""");
        ConfigFile file = new ConfigFile(path, LiteLightsConfig.registry(), ConfigMigrations.standard());
        file.load();
        assertEquals(LiteLightsOptions.MistWisps.PER_PIXEL, LiteLightsOptions.MIST_WISPS.get());
        assertEquals(1.25f, LiteLightsOptions.FOG_DENSITY.value(), 1.0e-6f);
        assertTrue(LiteLightsOptions.MIST_BANKS.on());

        LiteLightsOptions.MIST_WISPS.set(LiteLightsOptions.MistWisps.PER_VERTEX);
        file.save();
        JsonObject options = JsonParser.parseString(Files.readString(path)).getAsJsonObject().getAsJsonObject("options");
        assertEquals("per_vertex", options.get("fog.mist_wisps").getAsString());
        LiteLightsConfig.registry().resetAll();
        file.load();
        assertEquals(LiteLightsOptions.MistWisps.PER_VERTEX, LiteLightsOptions.MIST_WISPS.get());
    }

    private static boolean onPage() {
        return PageModel.onPage(RowValue.of(LiteLightsOptions.MIST_WISPS));
    }
}
