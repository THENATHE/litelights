package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SodiumHeightHookTest {
    @BeforeEach
    void bothMixinsIn() {
        SodiumHeightHook.resetForTest();
    }

    @AfterEach
    void backToStartUp() {
        SodiumHeightHook.resetForTest();
        SodiumHeightHook.checked("Sodium isn't installed");
    }

    @Test
    void changesNothingUntilAskedFor() {
        assertEquals(200.0f, SodiumHeightHook.searchHeight(200.0f));
        assertEquals(-200.0f, SodiumHeightHook.listHeight(-200.0f));
        assertFalse(SodiumHeightHook.liftedInSodium());
    }

    @Test
    void theSeamBelievesTheLiftOnlyOnceBothTestsHaveRunWithIt() {
        SodiumHeightHook.request(true, -4);
        assertFalse(SodiumHeightHook.liftedInSodium(), "asked for, Sodium hasn't culled yet");
        assertEquals(0.0f, SodiumHeightHook.searchHeight(150.0f));
        assertFalse(SodiumHeightHook.liftedInSodium(), "the draw list hasn't run yet");
        assertEquals(0.0f, SodiumHeightHook.listHeight(-150.0f));
        assertFalse(SodiumHeightHook.liftedInSodium(), "nor a tree been made");
        assertEquals(-4, SodiumHeightHook.treeFloor(4, 128.0f));
        assertTrue(SodiumHeightHook.liftedInSodium());

        SodiumHeightHook.request(false, -4);
        assertFalse(SodiumHeightHook.liftedInSodium());
        assertEquals(150.0f, SodiumHeightHook.searchHeight(150.0f));
        SodiumHeightHook.request(true, -4);
        assertFalse(SodiumHeightHook.liftedInSodium(), "asked for anew: the last culling doesn't count");
    }

    @Test
    void theTreeFloorGoesToTheWorldsBottomKeepingRoomAbove() {
        // Render distance 8: Sodium's floor is nine sections under the camera's.
        assertEquals(-4, SodiumHeightHook.lowerFloor(13 - 9, 128.0f, -4), "150 blocks up in the overworld");
        assertEquals(4, SodiumHeightHook.lowerFloor(4, 128.0f, 10), "never higher than Sodium's");
        assertEquals(100 + 18 - 63, SodiumHeightHook.lowerFloor(100 - 9, 128.0f, -4), "far up, 18 sections kept above the camera");
        assertEquals(30, SodiumHeightHook.treeFloor(30, 128.0f), "not asked for: Sodium's");
    }

    @Test
    void neverLiftsWithoutAllThreeMixins() {
        SodiumHeightHook.checked("this Sodium version has no isWithinCylinderDistance(FFF)Z in its culler");
        SodiumHeightHook.request(true, -4);
        assertEquals(150.0f, SodiumHeightHook.searchHeight(150.0f));
        assertFalse(SodiumHeightHook.liftedInSodium());
        assertNotNull(SodiumHeightHook.whyUnavailable());
    }

    @Test
    void aStrangeHeightTurnsTheLiftOffForGood() {
        assertNull(SodiumHeightHook.whyUnavailable());
        SodiumHeightHook.request(true, -4);
        assertEquals(-1.0f, SodiumHeightHook.searchHeight(-1.0f), "a height the search never gives");
        assertFalse(SodiumHeightHook.liftedInSodium());
        assertTrue(SodiumHeightHook.whyUnavailable().startsWith("it stopped"));
        SodiumHeightHook.request(false, -4);
        SodiumHeightHook.request(true, -4);
        assertEquals(Float.NaN, SodiumHeightHook.listHeight(Float.NaN));
        assertEquals(150.0f, SodiumHeightHook.searchHeight(150.0f), "stays off");
    }
}
