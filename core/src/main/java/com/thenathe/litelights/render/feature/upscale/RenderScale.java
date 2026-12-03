package com.thenathe.litelights.render.feature.upscale;

import org.jspecify.annotations.Nullable;

/**
 * The world's render scale for upscaling: a percentage of the window's size per side, 50 to 100,
 * and the render size it gives. AMD's named quality modes sit on the row as Quality (67 %, a
 * ratio of 1.5), Balanced (59 %, 1.7) and Performance (50 %, 2.0); at those points the exact
 * ratio is used, so the render size is AMD's to the pixel. Sizes are rounded down, as
 * {@code ffxFsr3UpscalerGetRenderResolutionFromQualityMode} rounds them (FidelityFX SDK 1.1.4, MIT).
 */
public final class RenderScale {
    public static final int MIN_PERCENT = 50;
    public static final int MAX_PERCENT = 100;
    public static final int QUALITY_PERCENT = 67;
    public static final int BALANCED_PERCENT = 59;
    public static final int PERFORMANCE_PERCENT = 50;

    private static final float QUALITY_RATIO = 1.5f;
    private static final float BALANCED_RATIO = 1.7f;
    private static final float PERFORMANCE_RATIO = 2.0f;

    private RenderScale() {
    }

    /** The row's value held to its range. */
    public static int clampPercent(int percent) {
        return Math.clamp(percent, MIN_PERCENT, MAX_PERCENT);
    }

    /** Window pixels per render pixel, per side (AMD's upscale ratio). */
    public static float ratio(int percent) {
        int clamped = clampPercent(percent);
        return switch (clamped) {
            case QUALITY_PERCENT -> QUALITY_RATIO;
            case BALANCED_PERCENT -> BALANCED_RATIO;
            case PERFORMANCE_PERCENT -> PERFORMANCE_RATIO;
            default -> 100.0f / clamped;
        };
    }

    /** The render size along one side for a window size along it, never below 1 or above the window. */
    public static int renderSize(int windowSize, int percent) {
        int size = (int) ((float) windowSize / ratio(percent));
        return Math.clamp(size, 1, Math.max(1, windowSize));
    }

    /** AMD's name for this point of the row, or null between them. */
    public static @Nullable String namedPoint(int percent) {
        return switch (clampPercent(percent)) {
            case QUALITY_PERCENT -> "Quality";
            case BALANCED_PERCENT -> "Balanced";
            case PERFORMANCE_PERCENT -> "Performance";
            case MAX_PERCENT -> "Native";
            default -> null;
        };
    }

    /**
     * The texture LOD bias a world drawn at this render size wants, so textures keep the detail
     * the window would show: log2(render / window), and one more step down for FSR 3, whose
     * accumulation over frames resolves the finer mip (AMD's recommended formula for FSR 3; FSR 1,
     * being spatial, gets the plain ratio).
     */
    public static float mipBias(int renderWidth, int windowWidth, boolean temporal) {
        float bias = (float) (Math.log((double) renderWidth / windowWidth) / Math.log(2.0));
        return temporal ? bias - 1.0f : bias;
    }
}
