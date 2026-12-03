package com.thenathe.litelights.render.feature.upscale;

import java.nio.ByteBuffer;

/**
 * The push constants of the FSR 1 passes and RCAS, worked out as AMD's FidelityFX SDK 1.1.4 (MIT)
 * works them out on the CPU ({@code ffxFsrPopulateEasuConstants} and {@code FsrRcasCon} in
 * {@code ffx_fsr1.h}). AMD packs floats into uints; the shaders here take the floats themselves.
 */
public final class FsrConstants {
    /** Bytes of EASU's push constants ({@code post/upscale/fsr1_easu.fsh}: Con0). */
    public static final int EASU_BYTES = 16;
    /** Bytes of RCAS's push constants ({@code post/upscale/fsr_rcas.fsh}: Config). */
    public static final int RCAS_BYTES = 16;

    private FsrConstants() {
    }

    /**
     * EASU's con0: input pixels per output pixel across and down, and the offset that puts an output
     * pixel's centre on the input's pixel grid (AMD multiplies by the reciprocal, so this does too).
     */
    public static void writeEasu(ByteBuffer buffer, int inputWidth, int inputHeight, int outputWidth, int outputHeight) {
        float scaleX = inputWidth * (1.0f / outputWidth);
        float scaleY = inputHeight * (1.0f / outputHeight);
        buffer.putFloat(0, scaleX);
        buffer.putFloat(4, scaleY);
        buffer.putFloat(8, 0.5f * inputWidth * (1.0f / outputWidth) - 0.5f);
        buffer.putFloat(12, 0.5f * inputHeight * (1.0f / outputHeight) - 0.5f);
    }

    /**
     * RCAS's sharpness as the lobe's linear scale, from the Sharpness row's 0 to 1. AMD's FSR 1 and
     * FSR 3 both map their 0..1 sharpness to stops of reduction as 2 - 2 x sharpness, and RCAS takes
     * 2^-stops: 1 is the most RCAS gives, 0 a quarter of it.
     */
    public static float rcasSharpness(float sharpness) {
        float stops = -2.0f * Math.clamp(sharpness, 0.0f, 1.0f) + 2.0f;
        return (float) Math.pow(2.0, -stops);
    }

    public static void writeRcas(ByteBuffer buffer, float sharpness) {
        buffer.putFloat(0, rcasSharpness(sharpness));
        buffer.putFloat(4, 0.0f);
        buffer.putFloat(8, 0.0f);
        buffer.putFloat(12, 0.0f);
    }
}
