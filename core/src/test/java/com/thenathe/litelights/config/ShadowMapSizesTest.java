package com.thenathe.litelights.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ShadowMapSizesTest {
    private static final long MIB = 1024L * 1024L;

    @TempDir
    static Path configFolder;

    @BeforeAll
    static void loadOptions() {
        if (!LiteLightsConfig.loaded()) {
            LiteLightsConfig.useFile(configFolder.resolve("litelights.json"));
        }
        LiteLightsConfig.init();
    }

    @Test
    void typedSizesRoundToTheNearestMultipleOf512() {
        assertEquals(5120, ShadowMapSizes.round(5000, 16384));
        assertEquals(6144, ShadowMapSizes.round(6000, 16384));
        assertEquals(10240, ShadowMapSizes.round(10000, 16384));
        assertEquals(4096, ShadowMapSizes.round(4096, 16384));
    }

    @Test
    void halvesRoundUp() {
        assertEquals(5632, ShadowMapSizes.round(5376, 16384));
        assertEquals(1024, ShadowMapSizes.round(768, 16384));
        assertEquals(1024, ShadowMapSizes.round(767 + 1, 16384));
        assertEquals(512, ShadowMapSizes.round(767, 16384));
    }

    @Test
    void sizesStayBetween512AndTheLargestAllowed() {
        assertEquals(512, ShadowMapSizes.round(0, 16384));
        assertEquals(512, ShadowMapSizes.round(-4000, 16384));
        assertEquals(512, ShadowMapSizes.round(100, 16384));
        assertEquals(16384, ShadowMapSizes.round(99999, 16384));
        assertEquals(8192, ShadowMapSizes.round(12000, 8192));
    }

    @Test
    void theLargestAllowedIsTheCapOrTheDevicesLimit() {
        try {
            ShadowMapSizes.setDeviceLimit(65536);
            assertEquals(ShadowMapSizes.LARGEST, ShadowMapSizes.largestAllowed());
            ShadowMapSizes.setDeviceLimit(8000);
            assertEquals(7680, ShadowMapSizes.largestAllowed());
            assertEquals(7680, ShadowMapSizes.round(9000));
        } finally {
            ShadowMapSizes.setDeviceLimit(ShadowMapSizes.LARGEST);
        }
    }

    @Test
    void memoryIsTwoFourByteDepthMaps() {
        assertEquals(512 * MIB, ShadowMapSizes.sunMapBytes(8192));
        assertEquals(1152 * MIB, ShadowMapSizes.sunMapBytes(12288));
        assertEquals(2048 * MIB, ShadowMapSizes.sunMapBytes(16384));
    }

    @Test
    void mobMapIs2048From4096Up() {
        assertEquals(1024, ShadowMapSizes.mobMapSize(3584));
        assertEquals(2048, ShadowMapSizes.mobMapSize(4096));
        assertEquals(2048, ShadowMapSizes.mobMapSize(12288));
    }

    @Test
    void theOptionKeepsWhatTheRoundingGives() {
        for (int typed = 0; typed < 20000; typed += 37) {
            int rounded = ShadowMapSizes.round(typed, ShadowMapSizes.LARGEST);
            LiteLightsOptions.SHADOW_CUSTOM_SIZE.set(rounded);
            assertEquals(rounded, LiteLightsOptions.SHADOW_CUSTOM_SIZE.value(), "typed " + typed);
            assertEquals(rounded, LiteLightsOptions.SHADOW_CUSTOM_SIZE.roundTyped(typed), "typed " + typed);
        }
        LiteLightsOptions.SHADOW_CUSTOM_SIZE.reset();
    }
}
