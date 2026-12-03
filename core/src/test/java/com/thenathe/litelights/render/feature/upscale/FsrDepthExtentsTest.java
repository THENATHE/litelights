package com.thenathe.litelights.render.feature.upscale;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Backs a claim docs/FSR-DESIGN.md and post/upscale/fsr3_prepare_inputs.fsh rely on: AMD's
 * {@code FindDepthExtents} (FSR 3.1.4, ffx_fsr3upscaler_prepare_inputs.h, mirrored here for reversed
 * depth) only ever changes its "farthest" depth to a value it already holds, so the farthest depth
 * its luminance pyramid averages is the centre pixel's own depth. The fragment port therefore makes
 * that level straight from the depth texture, at half size.
 */
class FsrDepthExtentsTest {
    private static final int[][] OFFSETS = {{0, 0}, {1, 0}, {0, 1}, {0, -1}, {-1, 0}, {-1, 1}, {1, 1}, {-1, -1}, {1, -1}};

    /** AMD's loop, reversed depth (FFX_FSR3UPSCALER_OPTION_INVERTED_DEPTH), all nine samples on screen. */
    private static float amdFarthest(float[] depths) {
        float nearest = depths[0];
        float farthest = depths[0];
        for (int index = 1; index < depths.length; index++) {
            float depth = depths[index];
            if (depth > nearest) {
                farthest = Math.min(farthest, depth);
                nearest = depth;
            }
        }
        return farthest;
    }

    @Test
    void amdsFarthestDepthIsAlwaysTheCentresDepth() {
        Random random = new Random(3);
        for (int trial = 0; trial < 10_000; trial++) {
            float[] depths = new float[OFFSETS.length];
            for (int index = 0; index < depths.length; index++) {
                depths[index] = random.nextInt(4) == 0 ? 0.0f : random.nextFloat();
            }
            assertEquals(depths[0], amdFarthest(depths));
        }
    }
}
