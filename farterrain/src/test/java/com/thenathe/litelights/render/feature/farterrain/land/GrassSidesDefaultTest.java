package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

/** Grass on all sides is on by default beside LambdaBetterGrass, found by its Fabric mod id, and off without it (1.3.1). */
class GrassSidesDefaultTest {
    @Test
    void onBesideLambdaBetterGrass() {
        assertTrue(FarLandSettings.grassSidesDefault(Set.of("fabric-api", "sodium", "lambdabettergrass")::contains));
    }

    @Test
    void offWithoutIt() {
        assertFalse(FarLandSettings.grassSidesDefault(Set.of("fabric-api", "sodium", "lambdynlights")::contains));
        assertFalse(FarLandSettings.grassSidesDefault(modId -> false));
    }
}
