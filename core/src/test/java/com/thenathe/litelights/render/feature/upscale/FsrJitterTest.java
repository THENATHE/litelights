package com.thenathe.litelights.render.feature.upscale;

import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FsrJitterTest {
    @Test
    void theSequenceIsEightPointsPerWindowPixelARenderPixelCovers() {
        // AMD's phase counts for its named modes: 8 x ratio^2, rounded down.
        assertEquals(8, FsrJitter.phaseCount(2560, 2560));
        assertEquals(18, FsrJitter.phaseCount(1706, 2560));   // Quality, 1.5x (2560 / 1706 is a hair over 1.5)
        assertEquals(18, FsrJitter.phaseCount(1280, 1920));   // Quality at 1080p, exactly 1.5x
        assertEquals(23, FsrJitter.phaseCount(1129, 1920));   // Balanced, 1.7x
        assertEquals(32, FsrJitter.phaseCount(1280, 2560));   // Performance, 2.0x
        assertEquals(72, FsrJitter.phaseCount(640, 1920));    // Ultra performance, 3.0x
    }

    @Test
    void thePointsAreAmdsHaltonPointsLessAHalf() {
        // Halton (2, 3) from index 1: (1/2, 1/3), (1/4, 2/3), (3/4, 1/9), (1/8, 4/9).
        float[][] expected = {{0.0f, -1.0f / 6.0f}, {-0.25f, 1.0f / 6.0f}, {0.25f, 1.0f / 9.0f - 0.5f}, {-0.375f, 4.0f / 9.0f - 0.5f}};
        for (int frame = 0; frame < expected.length; frame++) {
            assertEquals(expected[frame][0], FsrJitter.x(frame, 8), 1.0e-6f);
            assertEquals(expected[frame][1], FsrJitter.y(frame, 8), 1.0e-6f);
        }
    }

    @Test
    void everyPointStaysInsideItsPixelAndNoneRepeatsWithinACycle() {
        for (int phases : new int[] {8, 18, 23, 32}) {
            Set<String> seen = new HashSet<>();
            for (int frame = 0; frame < phases; frame++) {
                float x = FsrJitter.x(frame, phases);
                float y = FsrJitter.y(frame, phases);
                assertTrue(x >= -0.5f && x < 0.5f && y >= -0.5f && y < 0.5f, phases + " phases, frame " + frame);
                assertTrue(seen.add(x + "," + y), phases + " phases, frame " + frame + " repeats");
            }
        }
    }

    @Test
    void theSequenceRepeatsEveryCycleAndAcceptsAnyFrameNumber() {
        for (int frame = -40; frame < 40; frame++) {
            assertEquals(FsrJitter.x(frame, 18), FsrJitter.x(frame + 18, 18));
            assertEquals(FsrJitter.y(frame, 18), FsrJitter.y(frame - 18, 18));
        }
    }
}
