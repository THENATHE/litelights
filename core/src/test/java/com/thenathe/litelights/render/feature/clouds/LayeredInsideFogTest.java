package com.thenathe.litelights.render.feature.clouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Vanilla's fog inside a Layered cloud (when LiteLights' own fog doesn't replace it): each distance closes in toward
 * the sight deep inside a cloud by the veil's thickness, so a quarter of the veil at a cloud's face already shows.
 */
class LayeredInsideFogTest {
    @Test
    void theFogClosesInAsTheVeilGrowsAndNeverJumps() {
        float far = 512.0f;
        float inCloud = 48.0f;
        assertEquals(far, LayeredClouds.closeIn(far, inCloud, 0.0f), 1e-3f, "no veil, no change");
        assertEquals(inCloud, LayeredClouds.closeIn(far, inCloud, 1.0f), 1e-3f, "the whole veil, the sight inside a cloud");
        assertTrue(LayeredClouds.closeIn(far, inCloud, 0.25f) < 160.0f, "closed in at the face");
        float before = far;
        for (int step = 1; step <= 1_000; step++) {
            float now = LayeredClouds.closeIn(far, inCloud, step / 1_000.0f);
            assertTrue(now <= before, "only closer as the veil grows");
            assertTrue(before - now < 0.02f * far, "no jump between neighbouring veils: " + (before - now));
            before = now;
        }
        assertEquals(20.0f, LayeredClouds.closeIn(20.0f, inCloud, 0.6f), 0.0f, "a fog already nearer stays where it is");
    }
}
