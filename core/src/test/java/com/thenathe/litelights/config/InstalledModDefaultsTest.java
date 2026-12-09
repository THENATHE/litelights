package com.thenathe.litelights.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A switch whose default follows the installed mods (Grass on all sides, on beside
 * LambdaBetterGrass; 1.3.1). Each "session" here is a fresh registry and option over the same file,
 * as a restart of the game is, with the default the mods installed then would give. A value the
 * player picked always stays, in both directions; a value left at the default follows the mods;
 * a value saved by 1.3.0, which noted nothing, counts as the player's.
 */
class InstalledModDefaultsTest {
    private static final String ID = "test.follows_installed_mods";

    @TempDir
    Path folder;

    private record Session(ConfigFile file, BoolOption option) {
    }

    /** Loads the file, then registers the option, as the far terrain module does after core's load. */
    private Session start(boolean defaultNow) {
        OptionRegistry registry = new OptionRegistry();
        ConfigFile file = new ConfigFile(folder.resolve("litelights.json"), registry, ConfigMigrations.standard());
        file.load();
        BoolOption option = registry.register(BoolOption.builder(ID, defaultNow).at("test", "test").defaultFollowsInstalledMods().build());
        return new Session(file, option);
    }

    private JsonObject saved() throws IOException {
        return JsonParser.parseString(Files.readString(folder.resolve("litelights.json"))).getAsJsonObject();
    }

    @Test
    void aValueLeftAtTheDefaultFollowsTheModsBothWays() throws IOException {
        Session without = start(false);
        assertFalse(without.option().get());
        without.file().save();
        assertFalse(saved().getAsJsonObject("options").get(ID).getAsBoolean(), "every value is saved, as before");
        assertFalse(saved().getAsJsonObject("installed_mod_defaults").get(ID).getAsBoolean(), "noted as the default it was");

        Session with = start(true);
        assertTrue(with.option().get(), "the mod installed: the new default, not the saved one");
        with.file().save();

        Session removed = start(false);
        assertFalse(removed.option().get(), "the mod removed again: off");
    }

    @Test
    void aValueThePlayerPickedStaysInBothDirections() throws IOException {
        Session with = start(true);
        with.option().set(false);
        with.file().save();
        assertFalse(saved().has("installed_mod_defaults"), "a changed value isn't noted as a default");
        assertFalse(start(true).option().get(), "turned off beside the mod: stays off");

        Files.delete(folder.resolve("litelights.json"));
        Session without = start(false);
        without.option().set(true);
        without.file().save();
        assertTrue(start(false).option().get(), "turned on without the mod: stays on");
        assertTrue(start(true).option().get(), "and with it");
    }

    @Test
    void aFileFrom130CountsItsValueAsThePlayers() throws IOException {
        Files.writeString(folder.resolve("litelights.json"), """
                {
                  "schema": 6,
                  "options": { "test.follows_installed_mods": false },
                  "modules": { "first_setup": { "done": true } }
                }""");
        Session upgraded = start(true);
        assertFalse(upgraded.option().get(), "1.3.0 noted nothing, so its saved value stands");
        upgraded.file().save();
        JsonObject saved = saved();
        assertFalse(saved.getAsJsonObject("options").get(ID).getAsBoolean());
        assertFalse(saved.has("installed_mod_defaults"));
        assertTrue(saved.getAsJsonObject("modules").getAsJsonObject("first_setup").get("done").getAsBoolean(), "the rest of the file kept");
    }

    @Test
    void aFileFrom130AtTodaysDefaultStillCountsAsThePlayers() throws IOException {
        Files.writeString(folder.resolve("litelights.json"), """
                {
                  "schema": 6,
                  "options": { "test.follows_installed_mods": false }
                }""");
        Session upgraded = start(false);
        upgraded.file().save();
        assertFalse(saved().has("installed_mod_defaults"), "the saved value equals the default, but it was saved, not noted");
        assertFalse(start(true).option().get(), "so installing the mod later leaves it off");
    }

    @Test
    void changingAHeldValueBackToTheDefaultFollowsTheModsAgain() throws IOException {
        Files.writeString(folder.resolve("litelights.json"), """
                {
                  "schema": 6,
                  "options": { "test.follows_installed_mods": false }
                }""");
        Session upgraded = start(false);
        upgraded.option().set(true);
        upgraded.option().set(false);
        upgraded.file().save();
        assertTrue(start(true).option().get(), "set back to the default by the player: it follows the mods");
    }

    @Test
    void aNoteForAnOptionNotRegisteredIsKept() throws IOException {
        Session first = start(true);
        first.file().save();
        // A session in which the option isn't declared (its module stepped aside) keeps the note.
        OptionRegistry registry = new OptionRegistry();
        ConfigFile file = new ConfigFile(folder.resolve("litelights.json"), registry, ConfigMigrations.standard());
        file.load();
        file.save();
        assertTrue(saved().getAsJsonObject("installed_mod_defaults").get(ID).getAsBoolean());
        assertTrue(saved().getAsJsonObject("options").get(ID).getAsBoolean());
        assertEquals(false, start(false).option().get(), "and the next session with the option still follows the mods");
    }
}
