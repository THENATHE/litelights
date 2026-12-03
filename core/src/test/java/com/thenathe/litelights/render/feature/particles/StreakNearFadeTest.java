package com.thenathe.litelights.render.feature.particles;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Rain near the eye (weather-lines-123): streaks fade out by their nearest point, not their middle. */
class StreakNearFadeTest {
    @Test
    void rainWallStreaksAndDripsFadeNearTheEye() {
        assertTrue(ParticleKind.RAIN.nearFade > 0.0f);
        assertTrue(ParticleKind.WALL_STREAK.nearFade > 0.0f);
        assertTrue(ParticleKind.RAIN_DRIP.nearFade > 0.0f);
    }

    @Test
    void aStreakPassingTheEyeIsMeasuredAtItsNearestPoint() {
        // A drop a block to the side, its streak running a block up and down past the eye's height.
        assertEquals(1.0f, ParticleRenderer.distanceToStreak(1.0f, 0.5f, 0.0f, 0.0f, 1.0f, 0.0f), 1.0e-6f);
        // Straight overhead, its lower end three centimetres over the eye: its middle is half a block off.
        assertEquals(0.03f, ParticleRenderer.distanceToStreak(0.0f, 0.43f, 0.0f, 0.0f, 0.4f, 0.0f), 1.0e-5f);
    }

    @Test
    void pastItsEndsTheEndCounts() {
        assertEquals(2.0f, ParticleRenderer.distanceToStreak(0.0f, 3.0f, 0.0f, 0.0f, 1.0f, 0.0f), 1.0e-6f);
        assertEquals(5.0f, ParticleRenderer.distanceToStreak(3.0f, 0.0f, 4.0f, 0.0f, 0.0f, 0.0f), 1.0e-6f);
    }
}
