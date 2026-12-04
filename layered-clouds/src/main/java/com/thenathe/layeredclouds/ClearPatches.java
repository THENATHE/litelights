package com.thenathe.layeredclouds;

/**
 * The fair-weather sky's clear patches ({@link FairClouds#clearPatches}, since 1.3.0): broad, irregular stretches of
 * open sky, several hundred blocks to a couple of kilometres across, where every level's fair-weather clouds thin out
 * together toward a middle with none. They lie in cloud space, so they drift with the clouds and keep their shape.
 *
 * <p>A noise far larger than any cloud is cut at a low share: under the cut there is no fair-weather cloud, and over a
 * band above it the clouds come back gradually, so a patch's edge is a thinning, not a line. A larger setting cuts
 * higher, so the patches grow round the same places and new ones open. Storm decks and the bodies a storm raises take
 * no notice: as the weather closes in, the fair-weather amounts go back to the weather's own.
 *
 * @param seed  the patches' own noise seed
 * @param clear the share of the sky with no fair-weather cloud at all
 * @param edge  the share of the sky over that where the clouds thin out toward a patch
 */
record ClearPatches(long seed, double clear, double edge) {
    static final ClearPatches NONE = new ClearPatches(0L, 0.0, 0.0);

    /** The size of the patches' noise, in blocks. */
    static final double SIZE = 2_400.0;
    /** Octaves of the patches' noise: enough for an irregular outline, the same in every chunk whatever its boxes. */
    private static final int OCTAVES = 3;
    /** At the most, the share of the sky with no fair-weather cloud. */
    private static final double MOST_CLEAR = 0.3;
    /** The thinning band's share of the sky: at the least, and how much it widens at the most. */
    private static final double LEAST_EDGE = 0.08;
    private static final double MORE_EDGE = 0.1;

    static ClearPatches of(long skySeed, FairClouds fair) {
        if (fair.clearPatches() <= 0) {
            return NONE;
        }
        double setting = fair.clearPatches() / (double) FairClouds.MOST_CLEAR_PATCHES;
        return new ClearPatches(LayeredNoise.hash(skySeed, 0xC1EA2L), MOST_CLEAR * setting, LEAST_EDGE + MORE_EDGE * setting);
    }

    /**
     * How much of its fair-weather cloud a point of cloud space keeps: exactly 1 away from every patch (and always,
     * with none asked for), 0 in a patch's open middle, in between on its edge.
     */
    double keep(double x, double z) {
        if (clear <= 0.0) {
            return 1.0;
        }
        double share = LayeredNoise.evenFractal(seed, x / SIZE, z / SIZE, OCTAVES);
        if (share >= clear + edge) {
            return 1.0;
        }
        if (share <= clear) {
            return 0.0;
        }
        double across = (share - clear) / edge;
        return across * across * (3.0 - 2.0 * across);
    }
}
