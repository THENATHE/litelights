package com.thenathe.litelights.config;

import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.api.VulkanOnlyForTests;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A session on OpenGL leaves litelights.json exactly as it found it. */
class SwitchedOffSettingsTest {
    @TempDir
    Path folder;

    @AfterEach
    void forgetTheDecision() {
        VulkanOnlyForTests.forget();
    }

    private Path file() {
        return folder.resolve("litelights.json");
    }

    private static OptionRegistry registryWithOneOption() {
        OptionRegistry registry = new OptionRegistry();
        registry.register(IntOption.builder("test.distance", 256, 64, 512, 16).at("page", "section").build());
        return registry;
    }

    @Test
    void savingWhileSwitchedOffLeavesTheFileByteForByte() throws IOException {
        // Hand-written spacing, an unknown key and a value out of range: any write would change them.
        String saved = "{ \"schema\": 3,\n  \"options\": {\"test.distance\": 9000, \"gone.option\": true},\n"
            + "  \"modules\": {\"overlays\": {\"kept\": 1}}, \"someday\": [1, 2] }\n";
        Files.writeString(file(), saved);
        byte[] before = Files.readAllBytes(file());

        VulkanOnly.decide("OpenGL");
        OptionRegistry registry = registryWithOneOption();
        ConfigFile config = new ConfigFile(file(), registry, ConfigMigrations.standard());
        config.load();
        ((IntOption) registry.get("test.distance")).set(128);
        config.save();

        assertArrayEquals(before, Files.readAllBytes(file()));
    }

    @Test
    void noFileIsCreatedWhileSwitchedOff() {
        VulkanOnly.decide("OpenGL");
        ConfigFile config = new ConfigFile(file(), registryWithOneOption(), ConfigMigrations.standard());
        config.load();
        config.save();

        assertFalse(Files.exists(file()));
    }

    @Test
    void onVulkanTheFileIsSavedAsBefore() {
        VulkanOnly.decide("Vulkan");
        ConfigFile config = new ConfigFile(file(), registryWithOneOption(), ConfigMigrations.standard());
        config.load();
        config.save();

        assertTrue(Files.exists(file()));
    }
}
