package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import org.junit.jupiter.api.Test;

class FillBackOffTest {
    private static long[] frames(int count, double millis) {
        long[] frames = new long[count];
        Arrays.fill(frames, (long) (millis * 1.0e6));
        return frames;
    }

    @Test
    void evenFramesDontStutter() {
        assertFalse(PredictedLand.stutters(frames(120, 8.0), 120));
    }

    @Test
    void aFewLongFramesInASecondAreAStutter() {
        long[] frames = frames(120, 8.0);
        for (int i = 0; i < 6; i++) {
            frames[i * 20] = 30_000_000L;
        }
        assertTrue(PredictedLand.stutters(frames, 120), "6 of 120 frames at 30 ms against 8");
    }

    @Test
    void oneLongFrameOrAFastGamesJitterIsNot() {
        long[] frames = frames(120, 8.0);
        frames[3] = 40_000_000L;
        assertFalse(PredictedLand.stutters(frames, 120), "one frame in a second");
        long[] fast = frames(400, 2.0);
        for (int i = 0; i < 40; i++) {
            fast[i * 10] = 5_000_000L;
        }
        assertFalse(PredictedLand.stutters(fast, 400), "5 ms frames against 2 are under the 8 ms floor");
    }

    @Test
    void tooFewFramesSayNothing() {
        assertFalse(PredictedLand.stutters(frames(5, 50.0), 5));
    }
}
