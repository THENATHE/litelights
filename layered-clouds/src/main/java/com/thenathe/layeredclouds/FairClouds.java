package com.thenathe.layeredclouds;

import java.util.Objects;

/**
 * The player's settings for the ordinary, fair-weather clouds: how much of the sky they cover, how big and tall they
 * grow and how often the sky opens into clear patches. Storm decks and the bodies a storm raises keep their own shapes
 * and amounts whatever these say, and where the weather closes in, the fair-weather clouds under it go back to the
 * amounts the weather asks for.
 *
 * <p>Every value is a whole percentage, so two settings are equal exactly when a player would call them equal.
 *
 * <p>The five values of 1.1.0 keep their meaning for a mod built before 1.3.0: settings made with the five-value
 * constructor have {@link Shapes#ONE_ONE} and no clear patches, so such a mod draws the same fair-weather sky on this
 * library as on its own. Settings made with the six-value constructor (since 1.3.0) have {@link Shapes#ONE_THREE}, which
 * a mod built against 1.3.0 keeps; a mod asks for 1.4.0's rounded shapes with {@link Shapes#ONE_FOUR}
 * ({@link #withShapes}, {@link #ONE_FOUR_DEFAULTS}). Every meaning draws 1.0.0's sky exactly at {@link #AS_ONE_ZERO}'s
 * values with no clear patches.
 *
 * @param density      how much of the sky a level's fair-weather clouds cover: 100 is twice what one level covered in
 *                     1.0.0, so with four levels sharing it each level has half of its 1.0.0 cover
 * @param shareDensity whether {@code density} is shared out over the levels shown (four levels: a quarter each), or
 *                     every level takes all of it
 * @param largest      how large the largest clouds grow, as a share of the largest in 1.0.0; with {@link Shapes#ONE_THREE}
 *                     the very largest grow further still past 100, and the tall clouds stand taller for their width
 * @param variation    how much sizes vary, from 0 (every cloud scaled alike) to 100 (small puffs, middling clouds and
 *                     a few as large as {@code largest} in the same sky)
 * @param tall         the share of the low level's cover that is tall clouds, reaching up through the levels; about
 *                     20 in 1.0.0. Whatever they gain, the level's other clouds give up. With {@link Shapes#ONE_THREE}
 *                     every step past 20 counts a little more
 * @param clearPatches how much of the sky opens into broad clear patches, 0 (none) to 100, every level at once and
 *                     thinning toward them (since 1.3.0)
 * @param shapes       which library's meaning the other values have
 * @since 1.1.0
 */
public record FairClouds(int density, boolean shareDensity, int largest, int variation, int tall, int clearPatches, Shapes shapes) {
    public static final int LEAST_DENSITY = 10;
    public static final int MOST_DENSITY = 200;
    public static final int LEAST_LARGEST = 50;
    public static final int MOST_LARGEST = 300;
    public static final int MOST_VARIATION = 100;
    public static final int MOST_TALL = 80;
    /** @since 1.3.0 */
    public static final int MOST_CLEAR_PATCHES = 100;

    /** The density at which one level covers what it did in 1.0.0. */
    static final int ONE_ZERO_DENSITY = 50;

    /**
     * What the size and tall values mean.
     *
     * @since 1.3.0
     */
    public enum Shapes {
        /** As 1.1.0 to 1.2.x drew them: what a mod built before 1.3.0 asks for. */
        ONE_ONE,
        /**
         * Since 1.3.0: past 100 % the very largest clouds grow larger than their rank's scale and every tall cloud stands
         * taller for its width, and Tall clouds past 20 % makes them a little more common than before.
         */
        ONE_THREE,
        /**
         * Since 1.4.0: 1.3.0's meaning, with every fair-weather shape rounded: bodies dome on top and bulge and taper at
         * their sides, and flat clouds lose their lone boxes and notches. At 1.0.0's sizes ({@link #oneZeroSizes}) the
         * shapes stay 1.0.0's, so 1.2.1's sky can still be chosen exactly.
         */
        ONE_FOUR
    }

    /**
     * The settings a new player started with from 1.1.0 to 1.2.x: shared over four levels, each level half its 1.0.0
     * cover; the largest clouds twice 1.0.0's, sizes well mixed, and two and a half times the share of tall clouds.
     * A mod built before 1.3.0 may read them, so they keep 1.1.0's meaning.
     */
    public static final FairClouds DEFAULTS = new FairClouds(100, true, 200, 60, 50);

    /**
     * The settings a new player starts with since 1.3.0: {@link #DEFAULTS}' values with 1.3.0's larger and taller
     * largest clouds, a few more tall ones, and now and then a clear patch.
     *
     * @since 1.3.0
     */
    public static final FairClouds ONE_THREE_DEFAULTS = new FairClouds(100, true, 200, 60, 50, 30);

    /**
     * {@link #ONE_THREE_DEFAULTS}' values with 1.4.0's rounded shapes.
     *
     * @since 1.4.0
     */
    public static final FairClouds ONE_FOUR_DEFAULTS = ONE_THREE_DEFAULTS.withShapes(Shapes.ONE_FOUR);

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
        clearPatches = Math.clamp(clearPatches, 0, MOST_CLEAR_PATCHES);
        Objects.requireNonNull(shapes, "shapes");
    }

    /** Settings as a mod built before 1.3.0 makes them: 1.1.0's meaning, no clear patches. */
    public FairClouds(int density, boolean shareDensity, int largest, int variation, int tall) {
        this(density, shareDensity, largest, variation, tall, 0, Shapes.ONE_ONE);
    }

    /**
     * Settings with 1.3.0's meaning.
     *
     * @since 1.3.0
     */
    public FairClouds(int density, boolean shareDensity, int largest, int variation, int tall, int clearPatches) {
        this(density, shareDensity, largest, variation, tall, clearPatches, Shapes.ONE_THREE);
    }

    public FairClouds withDensity(int density) {
        return new FairClouds(density, shareDensity, largest, variation, tall, clearPatches, shapes);
    }

    public FairClouds withShareDensity(boolean shareDensity) {
        return new FairClouds(density, shareDensity, largest, variation, tall, clearPatches, shapes);
    }

    public FairClouds withLargest(int largest) {
        return new FairClouds(density, shareDensity, largest, variation, tall, clearPatches, shapes);
    }

    public FairClouds withVariation(int variation) {
        return new FairClouds(density, shareDensity, largest, variation, tall, clearPatches, shapes);
    }

    public FairClouds withTall(int tall) {
        return new FairClouds(density, shareDensity, largest, variation, tall, clearPatches, shapes);
    }

    /** @since 1.3.0 */
    public FairClouds withClearPatches(int clearPatches) {
        return new FairClouds(density, shareDensity, largest, variation, tall, clearPatches, shapes);
    }

    /** @since 1.3.0 */
    public FairClouds withShapes(Shapes shapes) {
        return new FairClouds(density, shareDensity, largest, variation, tall, clearPatches, shapes);
    }

    /**
     * Whether a holder with these settings keeps a Clear patches value: settings made the 1.1.0 way come from a mod
     * that has none, so a screen leaves that row out.
     *
     * @since 1.3.0
     */
    public boolean keepsClearPatches() {
        return shapes != Shapes.ONE_ONE;
    }

    /**
     * Whether these settings draw 1.4.0's rounded shapes: {@link Shapes#ONE_FOUR}, away from 1.0.0's sizes.
     *
     * @since 1.4.0
     */
    public boolean rounded() {
        return shapes == Shapes.ONE_FOUR && !oneZeroSizes();
    }

    /**
     * Whether the sizes and clear patches are 1.0.0's (largest 100 %, no variation, tall 20 %, no clear patches): every
     * meaning draws 1.0.0's shapes there, whatever the density.
     */
    boolean oneZeroSizes() {
        return largest == AS_ONE_ZERO.largest && variation == AS_ONE_ZERO.variation && tall == AS_ONE_ZERO.tall && clearPatches == 0;
    }

    /** Whether the sizes and tall clouds have 1.3.0's meaning or a later one. */
    boolean sinceOneThree() {
        return shapes != Shapes.ONE_ONE;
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
            && tall == other.tall && clearPatches == other.clearPatches && shapes == other.shapes;
    }
}
