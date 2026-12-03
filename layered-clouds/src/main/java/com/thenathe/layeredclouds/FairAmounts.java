package com.thenathe.layeredclouds;

/**
 * What the fair-weather settings ({@link FairClouds}) come to for one field: how much of each kind of fair-weather
 * cloud there is, each as a multiple of 1.0.0's. Exactly 1 everywhere for {@link FairClouds#AS_ONE_ZERO}.
 *
 * <p>The low level's cover is shared between its tall clouds and the rest (its flat clouds, clumps and middling
 * bodies) by the Tall clouds setting; whatever the tall clouds gain, the rest gives up, so the level covers what the
 * density asks for. Bodies grown larger by the size settings are made fewer by as much as their ground grew.
 *
 * @param flat       the flat clouds of the levels above the low one
 * @param lowFlat    the low level's flat clouds
 * @param bodies     the chance of a clump or middling body on its lattice cell
 * @param tallBodies the chance of a tall cloud on its lattice cell
 */
record FairAmounts(double flat, double lowFlat, double bodies, double tallBodies) {
    /**
     * The share of the low level's fair-weather cover that 1.0.0's tall clouds made, which the Tall clouds setting
     * calls 20 %. Measured from 1.0.0's field (FairAmountsTest prints it with {@code -Playeredclouds.probe=true}).
     */
    static final double ONE_ZERO_TALL_SHARE = 0.18;
    /** The most of the low level's cover that tall clouds may take; the rest always keeps a little. */
    private static final double MOST_TALL_SHARE = 0.95;

    static FairAmounts of(FairClouds fair, int levels) {
        double levelShare = fair.levelShare(levels);
        double tallShare = Math.min(ONE_ZERO_TALL_SHARE * fair.tall() / 20.0, MOST_TALL_SHARE);
        double tall = tallShare / ONE_ZERO_TALL_SHARE;
        double rest = (1.0 - tallShare) / (1.0 - ONE_ZERO_TALL_SHARE);
        return new FairAmounts(levelShare, levelShare * rest, levelShare * rest * LayeredBodies.sizeRatio(fair, false),
            levelShare * tall * LayeredBodies.sizeRatio(fair, true));
    }
}
