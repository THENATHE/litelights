package com.thenathe.layeredclouds;

/**
 * The player's settings for the ordinary, fair-weather clouds: how much of the sky they cover and how big and tall
 * they grow. Storm decks and the bodies a storm raises keep their own shapes and amounts whatever these say, and where
 * the weather closes in, the fair-weather clouds under it go back to the amounts the weather asks for.
 *
 * <p>Every value is a whole percentage, so two settings are equal exactly when a player would call them equal.
 *
 * @param density      how much of the sky a level's fair-weather clouds cover: 100 is twice what one level covered in
 *                     1.0.0, so with four levels sharing it each level has half of its 1.0.0 cover
 * @param shareDensity whether {@code density} is shared out over the levels shown (four levels: a quarter each), or
 *                     every level takes all of it
 * @param largest      how large the largest clouds grow, as a share of the largest in 1.0.0
 * @param variation    how much sizes vary, from 0 (every cloud scaled alike) to 100 (small puffs, middling clouds and
 *                     a few as large as {@code largest} in the same sky)
 * @param tall         the share of the low level's cover that is tall clouds, reaching up through the levels; about
 *                     20 in 1.0.0. Whatever they gain, the level's other clouds give up
 * @since 1.1.0
 */
public record FairClouds(int density, boolean shareDensity, int largest, int variation, int tall) {
    public static final int LEAST_DENSITY = 10;
    public static final int MOST_DENSITY = 200;
    public static final int LEAST_LARGEST = 50;
    public static final int MOST_LARGEST = 300;
    public static final int MOST_VARIATION = 100;
    public static final int MOST_TALL = 80;

    /** The density at which one level covers what it did in 1.0.0. */
    static final int ONE_ZERO_DENSITY = 50;

    /**
     * The settings a new player starts with: shared over four levels, each level half its 1.0.0 cover; the largest
     * clouds twice 1.0.0's, sizes well mixed, and two and a half times the share of tall clouds.
     */
    public static final FairClouds DEFAULTS = new FairClouds(100, true, 200, 60, 50);

    /**
     * The sky exactly as 1.0.0 drew it: every level its own 1.0.0 cover, sizes as they were, tall clouds as common.
     * What a request made the 1.0.0 way gets, so a mod built against 1.0.0 looks the same on this library.
     */
    public static final FairClouds AS_ONE_ZERO = new FairClouds(ONE_ZERO_DENSITY, false, 100, 0, 20);

    public FairClouds {
        density = Math.clamp(density, LEAST_DENSITY, MOST_DENSITY);
        largest = Math.clamp(largest, LEAST_LARGEST, MOST_LARGEST);
        variation = Math.clamp(variation, 0, MOST_VARIATION);
        tall = Math.clamp(tall, 0, MOST_TALL);
    }

    public FairClouds withDensity(int density) {
        return new FairClouds(density, shareDensity, largest, variation, tall);
    }

    public FairClouds withShareDensity(boolean shareDensity) {
        return new FairClouds(density, shareDensity, largest, variation, tall);
    }

    public FairClouds withLargest(int largest) {
        return new FairClouds(density, shareDensity, largest, variation, tall);
    }

    public FairClouds withVariation(int variation) {
        return new FairClouds(density, shareDensity, largest, variation, tall);
    }

    public FairClouds withTall(int tall) {
        return new FairClouds(density, shareDensity, largest, variation, tall);
    }

    /**
     * How much each level's fair-weather clouds cover with this many levels shown, as a multiple of a level's 1.0.0
     * cover: the density, divided between the levels when it is shared. With one level shown, sharing makes no
     * difference.
     */
    public double levelShare(int levels) {
        double share = density / (double) ONE_ZERO_DENSITY;
        return shareDensity ? share / Math.clamp(levels, 1, LayeredLevels.MOST_LEVELS) : share;
    }

    /** Whether two settings make the same clouds with this many levels shown (sharing aside, when it changes nothing). */
    public boolean sameSky(FairClouds other, int levels) {
        return levelShare(levels) == other.levelShare(levels) && largest == other.largest && variation == other.variation
            && tall == other.tall;
    }
}
