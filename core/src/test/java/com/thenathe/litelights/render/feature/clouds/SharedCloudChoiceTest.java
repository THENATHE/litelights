package com.thenathe.litelights.render.feature.clouds;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.thenathe.layeredclouds.SharedCloudSettings;
import com.thenathe.litelights.config.LiteLightsOptions.Clouds;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/** LiteLights' cloud choices under the names both mods use for them, each its own. */
class SharedCloudChoiceTest {
    @Test
    void everyChoiceHasItsOwnSharedName() {
        assertEquals(SharedCloudSettings.OFF, SharedCloudChoice.kindOf(Clouds.OFF));
        assertEquals(SharedCloudSettings.FLAT, SharedCloudChoice.kindOf(Clouds.FLAT));
        assertEquals(SharedCloudSettings.FANCY, SharedCloudChoice.kindOf(Clouds.FANCY));
        assertEquals(SharedCloudSettings.LAYERED, SharedCloudChoice.kindOf(Clouds.LAYERED));
        assertEquals(SharedCloudSettings.VOLUMETRIC, SharedCloudChoice.kindOf(Clouds.DYNAMIC));
    }

    @Test
    void theKindsOfferedAreLiteLightsChoicesInItsOrder() {
        assertEquals(List.of("off", "flat", "fancy", "layered", "volumetric"), Arrays.stream(Clouds.values()).map(SharedCloudChoice::kindOf).toList());
    }
}
