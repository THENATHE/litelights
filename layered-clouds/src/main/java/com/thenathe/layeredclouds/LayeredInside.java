package com.thenathe.layeredclouds;

import org.jspecify.annotations.Nullable;

/**
 * How far the view closes in inside the Layered clouds, for the mods that draw them: 0 out in the open to 1 inside.
 * The boxes have hard faces, so the veil follows the face. A step outside a cloud the view is clear; it closes in as
 * the camera crosses the face and is full a step in, the height of a box, rather than thickening over tens of blocks
 * as the Dynamic clouds' soft edges do. It counts every level's cloud ({@link LayeredBuild#faceDistance}).
 *
 * <p>While a build takes over from another the veil crosses between the two with the fade ({@link LayeredFade}), as
 * the boxes on screen do, so a box appearing or going round the camera closes or clears the view with it, not at the
 * moment the new build is shown.
 *
 * @since 1.4.0
 */
public final class LayeredInside {
    /** The veil is full this far inside a cloud's face, in blocks: a step, the height of every level's boxes. */
    public static final double FULL_INSIDE = LayeredLevels.STEP;
    /** The veil begins this far outside a face, in blocks, so the view is clear a step out and crossing it doesn't jump. */
    public static final double CLEAR_OUTSIDE = LayeredLevels.STEP * 0.5;

    private LayeredInside() {
    }

    /** The veil at a point of cloud space, at a height over the floor, in one build's clouds. */
    public static float amount(LayeredBuild build, double cloudX, double overFloor, double cloudZ) {
        double distance = build.faceDistance(cloudX, overFloor, cloudZ, Math.max(FULL_INSIDE, CLEAR_OUTSIDE));
        return LayeredFade.ease((distance + CLEAR_OUTSIDE) / (FULL_INSIDE + CLEAR_OUTSIDE));
    }

    /**
     * The veil while a build takes over: {@code before}'s (the build it took over from, null for none: an empty sky)
     * giving way to {@code shown}'s by {@code shownShare}, the share of the shown build on screen.
     */
    public static float between(float before, float shown, float shownShare) {
        return before + (shown - before) * Math.clamp(shownShare, 0.0f, 1.0f);
    }

    /** {@link #between} for a build taken over from, or from an empty sky when there was none. */
    public static float amount(@Nullable LayeredBuild before, LayeredBuild shown, float shownShare, double cloudX, double overFloor,
                               double cloudZ) {
        float from = before == null || shownShare >= 1.0f ? 0.0f : amount(before, cloudX, overFloor, cloudZ);
        return between(from, amount(shown, cloudX, overFloor, cloudZ), shownShare);
    }
}
