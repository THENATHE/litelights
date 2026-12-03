package com.thenathe.litelights.render.feature.upscale;

/**
 * FSR 3's sub-pixel jitter, as AMD's FidelityFX SDK makes it ({@code ffxFsr3UpscalerGetJitterPhaseCount}
 * and {@code ffxFsr3UpscalerGetJitterOffset} in {@code ffx_fsr3upscaler.cpp}, SDK 1.1.4, MIT): the
 * Halton (2, 3) points from the first, less a half, in render pixels. The sequence is longer the
 * further the render size is below the window's, eight points for every window pixel a render pixel
 * covers, so every window pixel still gets about eight samples per cycle.
 *
 * <p>Unlike TAA's eight points ({@code TaaJitter}), the sequence is not shifted to average to the
 * pixel's centre: FSR is told each frame's jitter and undoes it exactly.
 */
public final class FsrJitter {
    private static final float BASE_PHASE_COUNT = 8.0f;

    private FsrJitter() {
    }

    /** How many points the sequence has for this render and window width (AMD's phase count). */
    public static int phaseCount(int renderWidth, int windowWidth) {
        float ratio = (float) windowWidth / renderWidth;
        return (int) (BASE_PHASE_COUNT * ratio * ratio);
    }

    /** The jitter of a frame across, in render pixels from -0.5 to 0.5; frames count up from any number. */
    public static float x(int frame, int phaseCount) {
        return halton(Math.floorMod(frame, phaseCount) + 1, 2) - 0.5f;
    }

    /** The jitter of a frame down, in render pixels from -0.5 to 0.5. */
    public static float y(int frame, int phaseCount) {
        return halton(Math.floorMod(frame, phaseCount) + 1, 3) - 0.5f;
    }

    /** The index-th point of the van der Corput sequence in this base (0..1), computed as AMD's {@code halton} is. */
    static float halton(int index, int base) {
        float fraction = 1.0f;
        float result = 0.0f;
        for (int remaining = index; remaining > 0; ) {
            fraction /= base;
            result += fraction * (remaining % base);
            remaining = (int) Math.floor((float) remaining / (float) base);
        }
        return result;
    }
}
