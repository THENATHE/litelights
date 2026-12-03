package com.thenathe.litelights.render.shadow;

import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShadowRedrawRulesTest {
    private static final Vector3fc UP = new Vector3f(0, 1, 0);

    private static Vector3fc tilted(double degrees) {
        double radians = Math.toRadians(degrees);
        return new Vector3f((float) -Math.sin(radians), (float) Math.cos(radians), 0);
    }

    @Test
    void firstFrameDraws() {
        assertEquals(ShadowRedrawRules.Reason.FIRST_DRAW, ShadowRedrawRules.decide(null, UP, 0, 0, 0, 0, 256, false));
    }

    @Test
    void nothingChangedMeansNoRedraw() {
        assertEquals(ShadowRedrawRules.Reason.NONE, ShadowRedrawRules.decide(UP, UP, 0, 0, 3, -2, 256, false));
    }

    @Test
    void sunRedrawsOnlyAfterHalfADegree() {
        assertEquals(ShadowRedrawRules.Reason.NONE, ShadowRedrawRules.decide(UP, tilted(0.4), 0, 0, 0, 0, 256, false));
        assertEquals(ShadowRedrawRules.Reason.LIGHT_MOVED, ShadowRedrawRules.decide(UP, tilted(0.6), 0, 0, 0, 0, 256, false));
    }

    @Test
    void cameraMayDriftHalfTheMarginBeforeRecentering() {
        double limit = ShadowRedrawRules.recenterDistance(256);
        assertEquals(32.0, limit);
        assertEquals(ShadowRedrawRules.Reason.NONE, ShadowRedrawRules.decide(UP, UP, 0, 0, limit - 1, 0, 256, false));
        assertEquals(ShadowRedrawRules.Reason.CAMERA_MOVED, ShadowRedrawRules.decide(UP, UP, 0, 0, limit + 1, 0, 256, false));
    }

    @Test
    void coverageAlwaysReachesTheShadowDistanceFromTheCamera() {
        for (int distance = 64; distance <= 512; distance += 16) {
            double reach = ShadowRedrawRules.coverageRadius(distance) - ShadowRedrawRules.recenterDistance(distance);
            assertTrue(reach >= distance, "distance " + distance);
        }
    }

    @Test
    void casterChangesWaitLongerWhenFarAway() {
        long tenthOfASecond = 100_000_000L;
        assertFalse(ShadowRedrawRules.casterChangeIsDue(Double.POSITIVE_INFINITY, Long.MAX_VALUE));
        assertTrue(ShadowRedrawRules.casterChangeIsDue(10, tenthOfASecond));
        assertFalse(ShadowRedrawRules.casterChangeIsDue(200, tenthOfASecond));
        assertTrue(ShadowRedrawRules.casterChangeIsDue(200, 20 * tenthOfASecond));
    }

    @Test
    void casterChangesComeAfterCameraAndLight() {
        assertEquals(ShadowRedrawRules.Reason.CASTERS_CHANGED, ShadowRedrawRules.decide(UP, UP, 0, 0, 0, 0, 256, true));
        assertEquals(ShadowRedrawRules.Reason.LIGHT_MOVED, ShadowRedrawRules.decide(UP, tilted(2), 0, 0, 0, 0, 256, true));
    }

    private static final long SECOND = 1_000_000_000L;

    @Test
    void theRedrawAngleIsTheLightRulesStep() {
        ShadowRedrawRules.LightRule fine = ShadowRedrawRules.LightRule.bySunMovement(0.1);
        ShadowRedrawRules.LightRule coarse = ShadowRedrawRules.LightRule.bySunMovement(3.0);
        assertEquals(ShadowRedrawRules.Reason.LIGHT_MOVED, ShadowRedrawRules.decide(UP, tilted(0.15), 0, 0, 0, 0, 256, false, fine, 0));
        assertEquals(ShadowRedrawRules.Reason.NONE, ShadowRedrawRules.decide(UP, tilted(2.5), 0, 0, 0, 0, 256, false, coarse, 0));
        assertEquals(ShadowRedrawRules.Reason.LIGHT_MOVED, ShadowRedrawRules.decide(UP, tilted(3.5), 0, 0, 0, 0, 256, false, coarse, 0));
    }

    @Test
    void timedRedrawsWaitForTheIntervalAfterTheLastOneFinished() {
        ShadowRedrawRules.LightRule timed = ShadowRedrawRules.LightRule.timed(2.0);
        Vector3fc moved = tilted(0.01);
        assertEquals(ShadowRedrawRules.Reason.NONE, ShadowRedrawRules.decide(UP, moved, 0, 0, 0, 0, 256, false, timed, SECOND));
        assertEquals(ShadowRedrawRules.Reason.TIMER, ShadowRedrawRules.decide(UP, moved, 0, 0, 0, 0, 256, false, timed, 2 * SECOND));
        // A large turn doesn't redraw early: only the timer moves the map with the light.
        assertEquals(ShadowRedrawRules.Reason.NONE, ShadowRedrawRules.decide(UP, tilted(10), 0, 0, 0, 0, 256, false, timed, SECOND));
    }

    @Test
    void timedRedrawsAreSkippedWhileTheLightStandsStill() {
        ShadowRedrawRules.LightRule timed = ShadowRedrawRules.LightRule.timed(0.1);
        Vector3fc same = new Vector3f(UP);
        assertEquals(ShadowRedrawRules.Reason.NONE, ShadowRedrawRules.decide(UP, same, 0, 0, 0, 0, 256, false, timed, 60 * SECOND));
    }

    @Test
    void cameraAndCastersStillRedrawInEitherMode() {
        ShadowRedrawRules.LightRule timed = ShadowRedrawRules.LightRule.timed(20.0);
        double outside = ShadowRedrawRules.recenterDistance(256) + 1;
        assertEquals(ShadowRedrawRules.Reason.CAMERA_MOVED, ShadowRedrawRules.decide(UP, UP, 0, 0, outside, 0, 256, false, timed, 0));
        assertEquals(ShadowRedrawRules.Reason.CASTERS_CHANGED, ShadowRedrawRules.decide(UP, UP, 0, 0, 0, 0, 256, true, timed, 0));
        ShadowRedrawRules.LightRule coarse = ShadowRedrawRules.LightRule.bySunMovement(5.0);
        assertEquals(ShadowRedrawRules.Reason.CASTERS_CHANGED, ShadowRedrawRules.decide(UP, tilted(1), 0, 0, 0, 0, 256, true, coarse, 0));
    }

    @Test
    void theDefaultRuleIsHalfADegree() {
        assertEquals(Math.cos(Math.toRadians(0.5)), ShadowRedrawRules.LightRule.DEFAULT.stepCosine(), 1e-12);
        assertFalse(ShadowRedrawRules.LightRule.DEFAULT.timed());
    }
}
