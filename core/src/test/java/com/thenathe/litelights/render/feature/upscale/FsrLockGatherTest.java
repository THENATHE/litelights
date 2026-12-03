package com.thenathe.litelights.render.feature.upscale;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * The new-lock gather (include/upscale/fsr3.glsl) mirrored in Java, along one axis (the map is the
 * same on each): AMD's reactivity pass scatters each render pixel's lock into the window pixel its
 * sample lands in ({@code ComputeHrPosFromLrPos}); the fragment port has each window pixel find the
 * render pixel that lands in it. The two must agree exactly, for every size and jitter: each render
 * pixel found by the window pixel it lands in, and nothing found where nothing lands.
 */
class FsrLockGatherTest {
    /** fsr_upscale_pixel_of, as AMD computes it: floor((p + 0.5 - jitter) / render * window). */
    static int landing(int renderPixel, float jitter, int renderSize, int windowSize) {
        float unjittered = renderPixel + 0.5f - jitter;
        return (int) Math.floor(unjittered / renderSize * windowSize);
    }

    /** fsr_render_pixel_landing_in: an estimate, then the forward map decides among it and its neighbours. */
    static int renderPixelLandingIn(int windowPixel, float jitter, int renderSize, int windowSize) {
        float scale = (float) windowSize / renderSize;
        int first = (int) Math.ceil(windowPixel / scale - 0.5f + jitter);
        int found = -1;
        for (int step = -1; step <= 1; step++) {
            int candidate = first + step;
            if (landing(candidate, jitter, renderSize, windowSize) == windowPixel && found < 0) {
                found = candidate;
            }
        }
        return found < 0 || found >= renderSize ? -1 : found;
    }

    private static void checkAxis(int renderSize, int windowSize, float jitter) {
        int[] scattered = new int[windowSize];
        java.util.Arrays.fill(scattered, -1);
        for (int renderPixel = 0; renderPixel < renderSize; renderPixel++) {
            int target = landing(renderPixel, jitter, renderSize, windowSize);
            if (target >= 0 && target < windowSize) {
                assertEquals(-1, scattered[target], "two render pixels land in window pixel " + target);
                scattered[target] = renderPixel;
            }
        }
        for (int windowPixel = 0; windowPixel < windowSize; windowPixel++) {
            assertEquals(scattered[windowPixel], renderPixelLandingIn(windowPixel, jitter, renderSize, windowSize),
                "window pixel " + windowPixel + " of " + windowSize + " from " + renderSize + ", jitter " + jitter);
        }
    }

    @Test
    void theGatherFindsExactlyWhatTheScatterWrites() {
        int[][] sizes = {{2560, 2560}, {1706, 2560}, {1505, 2560}, {1280, 2560}, {960, 1440}, {847, 1440}, {720, 1440},
            {1129, 1920}, {1920, 2560}, {1713, 2560}, {641, 1281}};
        for (int[] size : sizes) {
            int phases = FsrJitter.phaseCount(size[0], size[1]);
            for (int frame = 0; frame < phases; frame++) {
                checkAxis(size[0], size[1], FsrJitter.x(frame, phases));
                checkAxis(size[0], size[1], FsrJitter.y(frame, phases));
            }
        }
    }

    @Test
    void itHoldsForAnyJitterInsideThePixel() {
        Random random = new Random(120);
        for (int trial = 0; trial < 200; trial++) {
            int windowSize = 200 + random.nextInt(3000);
            int renderSize = RenderScale.renderSize(windowSize, RenderScale.MIN_PERCENT + random.nextInt(51));
            float jitter = random.nextFloat() - 0.5f;
            checkAxis(renderSize, windowSize, jitter);
        }
    }
}
