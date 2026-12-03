package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RefiningPassesTest {
    @Test
    void eachPassDoublesHowFarFullDetailReachesUpTo4Km() {
        float medium = FarLandSettings.Detail.MEDIUM.levelDistance;
        assertEquals(256.0f, PredictedLand.refinedDistance(medium, 0));
        assertEquals(512.0f, PredictedLand.refinedDistance(medium, 1));
        assertEquals(2048.0f, PredictedLand.refinedDistance(medium, 3));
        float ultra = FarLandSettings.Detail.ULTRA.levelDistance;
        assertEquals(4096.0f, PredictedLand.refinedDistance(ultra, 2));
        assertEquals(4096.0f, PredictedLand.refinedDistance(ultra, 3), "never past 4 km");
    }

    @Test
    void ultraHasRoomForTwoPassesAndTheRestForAllThree() {
        assertEquals(3, PredictedLand.passesPossible(FarLandSettings.Detail.LOW.levelDistance, 3));
        assertEquals(3, PredictedLand.passesPossible(FarLandSettings.Detail.HIGH.levelDistance, 3));
        assertEquals(2, PredictedLand.passesPossible(FarLandSettings.Detail.ULTRA.levelDistance, 3));
        assertEquals(1, PredictedLand.passesPossible(FarLandSettings.Detail.ULTRA.levelDistance, 1));
    }

    @Test
    void impactIsOneThreadHalfOrAll() {
        assertEquals(1, FarLandSettings.RefineImpact.LOW.workers(6));
        assertEquals(3, FarLandSettings.RefineImpact.MEDIUM.workers(6));
        assertEquals(6, FarLandSettings.RefineImpact.HIGH.workers(6));
        assertEquals(1, FarLandSettings.RefineImpact.MEDIUM.workers(1), "never none");
    }

    @Test
    void framesAreSlowUnderTheFloorOrTheLimitLessATenth() {
        assertTrue(PredictedLand.Refining.framesSlow(25, 260, 30));
        assertFalse(PredictedLand.Refining.framesSlow(28, 260, 30), "within a tenth of the floor");
        assertFalse(PredictedLand.Refining.framesSlow(29, 30, 60), "held at a 30 fps limit: the limit is the floor");
        assertTrue(PredictedLand.Refining.framesSlow(20, 30, 60));
        assertFalse(PredictedLand.Refining.framesSlow(0, 260, 30), "no reading yet");
    }
}
