package com.thenathe.litelights.render.frame;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Outside a level nothing paces the weather: the world's rain and thunder a seasons mod gives are
 * passed through exactly as they are, as in 1.0.9.
 */
class ShownWeatherTest {
    @Test
    void outsideALevelTheWorldsLevelsAreTheRealOnes() {
        for (float real : new float[] {0.0f, 0.37f, 1.0f}) {
            assertEquals(real, ShownWeather.worldRain(null, real));
            assertEquals(real, ShownWeather.worldThunder(null, real));
        }
    }
}
