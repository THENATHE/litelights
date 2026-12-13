package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * 1.6.0's cloud sizes in the rounded sky ({@link FairClouds.Shapes#ONE_FOUR}), against readings taken on 1.5.0 with these
 * same measures: fewer tiny clouds and more large ones, everything but the tall clouds broader, medium and large clouds
 * heaped a step or two in their middle while staying flat, a level's clouds a little less likely under the level above's,
 * and each level covering what it did. The tall clouds (the largest bodies) stand where 1.5.0's did, as many, as large and
 * as high; since 1.7.0 their surfaces and undersides differ ({@link BodyReliefTest}).
 */
class CloudSizesTest {
    private static final long SEED = LayeredField.skySeed(42L);
    private static final FairClouds ROUNDED = FairClouds.ONE_FOUR_DEFAULTS;
    /**
     * The covers are read over this many skies, each this many chunks spread over 40 km or more: broad clouds and the
     * stretches of busier and clearer sky make a smaller sample vary by several percent.
     */
    private static final int SKIES = 24;
    private static final int CHUNKS = 600;
    private static final LayeredWeather OVERCAST = LayeredWeather.of(0.5f, 0.5f, List.of());

    /** 1.5.0's readings (tag v1.5.0, these measures): each level's flat cover, the low level's with its bodies, under the overcast. */
    private static final double[] ONE_FIVE_FLAT_COVER = {0.02898, 0.08720, 0.06662, 0.05047};
    private static final double ONE_FIVE_LOW_COVER = 0.07170;
    private static final double[] ONE_FIVE_OVERCAST_COVER = {0.53467, 0.19132, 0.08422, 0.05922};
    /**
     * 1.5.0's and 1.6.0's tall bodies on 2,500 lattice cells (v1.6.0, {@link BodySurfaces#outlines}): how many, and a checksum
     * of each one's place, box, reach, footprint and height. 1.6.0's were exactly 1.5.0's, box for box.
     */
    static final String ONE_SIX_TALL_OUTLINES = "79 4d1a44a30f35227d";
    /**
     * 1.5.0's census of two 6 km squares (SkyCensus): the sky clouded through any level, the low level's share of clouds in
     * each size class, and each level's share of tiny clouds.
     */
    private static final double ONE_FIVE_SKY_COVER = 0.2094;
    private static final double[] ONE_FIVE_LOW_SHARES = {0.366, 0.294, 0.237, 0.080, 0.023};
    private static final double[] ONE_FIVE_TINY_SHARES = {0.366, 0.217, 0.569, 0.644};
    private static final double ONE_FIVE_SMALL_THREE_STEPS = 0.031;
    private static final double[] ONE_FIVE_UNDER_THE_LEVEL_ABOVE = {1.329, 1.276, 1.213};
    /** 1.5.0's clumps and middling bodies: mean reach, height (blocks) and width over height. */
    private static final double[] ONE_FIVE_CLUMPS = {45.58, 9.68, 10.728};
    private static final double[] ONE_FIVE_MIDDLING = {135.66, 26.49, 10.898};

    private static SkyCensus census;

    private static synchronized SkyCensus census() {
        if (census == null) {
            census = SkyCensus.of(ROUNDED, LayeredWeather.CLEAR, 2, 6_144);
        }
        return census;
    }

    @Test
    void theTallCloudsStandWhereOneFivesDidAndAsCommon() {
        assertEquals(ONE_SIX_TALL_OUTLINES, BodySurfaces.outlines(BodySurfaces.bodies(ROUNDED, BodySurfaces.Kind.TALL)));
    }

    @Test
    void eachLevelCoversAboutWhatItDid() {
        for (int grid = 0; grid < LayeredLevels.MOST_LEVELS; grid++) {
            assertEquals(1.0, flatCover(ROUNDED, grid) / ONE_FIVE_FLAT_COVER[grid], COVER_TOLERANCE, "level " + (grid + 1));
            assertEquals(1.0, cover(ROUNDED, grid, OVERCAST) / ONE_FIVE_OVERCAST_COVER[grid], COVER_TOLERANCE,
                "level " + (grid + 1) + " under an overcast");
        }
        assertEquals(1.0, lowCover(ROUNDED) / ONE_FIVE_LOW_COVER, COVER_TOLERANCE, "the low level with its bodies");
        assertEquals(1.0, census().skyCover() / ONE_FIVE_SKY_COVER, COVER_TOLERANCE, "the sky through every level");
    }

    /** Broader clouds make even a wide sample of sky vary a little from one version to the next: this much either way. */
    private static final double COVER_TOLERANCE = 0.05;

    @Test
    void tinyCloudsAreRarerAndLargeOnesMoreCommon() {
        SkyCensus now = census();
        assertTrue(now.share(0, 0) < ONE_FIVE_LOW_SHARES[0] * 0.5, "tiny: " + now.share(0, 0));
        assertTrue(now.share(0, 3) + now.share(0, 4) > (ONE_FIVE_LOW_SHARES[3] + ONE_FIVE_LOW_SHARES[4]) * 2.0,
            "large and huge: " + (now.share(0, 3) + now.share(0, 4)));
        // The ordinary one- and two-step clouds of a decent size are the common case.
        assertTrue(now.share(0, 1) + now.share(0, 2) > 3.0 * now.share(0, 0));
        for (int grid = 1; grid < LayeredLevels.MOST_LEVELS; grid++) {
            assertTrue(now.share(grid, 0) < ONE_FIVE_TINY_SHARES[grid] * 0.75, "level " + (grid + 1) + " tiny: " + now.share(grid, 0));
        }
    }

    @Test
    void clumpsAndMiddlingBodiesAreBroaderAndNoTallerForTheirWidth() {
        double[] clumps = bodyShapes(ROUNDED, false);
        double[] middling = bodyShapes(ROUNDED, true);
        assertTrue(clumps[0] > ONE_FIVE_CLUMPS[0] * 1.15 && middling[0] > ONE_FIVE_MIDDLING[0] * 1.1, "broader");
        // Small clouds stand no taller; middling ones a little, less than they widen.
        assertEquals(ONE_FIVE_CLUMPS[1], clumps[1], 1.0, "a clump's height");
        assertTrue(clumps[2] >= ONE_FIVE_CLUMPS[2] && middling[2] >= ONE_FIVE_MIDDLING[2] * 0.98, "as flat or flatter");
    }

    @Test
    void mediumAndLargeCloudsHeapUpMoreOftenAndStayFlat() {
        SkyCensus now = census();
        // Three steps or more: the medium clouds often, the large mostly; the small no more often than before.
        double medium = now.atLeast(0, 2, 2);
        double large = now.atLeast(0, 3, 2);
        assertTrue(medium > 0.25 && medium < 0.75, "medium: " + medium);
        assertTrue(large > 0.6, "large: " + large);
        assertTrue(now.atLeast(0, 1, 2) < ONE_FIVE_SMALL_THREE_STEPS + 0.03, "small: " + now.atLeast(0, 1, 2));
        // Flat clouds heap up by two steps at most, so a medium cloud is still several times wider than tall.
        assertTrue(now.atLeast(0, 2, 4) < 0.03, "medium clouds seven steps or more: " + now.atLeast(0, 2, 4));
    }

    @Test
    void aLevelsCloudsAreALittleLessLikelyUnderTheLevelAbove() {
        SkyCensus now = census();
        for (int grid = 0; grid < LayeredLevels.MOST_LEVELS - 1; grid++) {
            double change = now.crowding(grid) / ONE_FIVE_UNDER_THE_LEVEL_ABOVE[grid];
            assertTrue(change > 0.6 && change < 0.92, "level " + (grid + 1) + ": " + change);
        }
    }

    @Test
    void theCrowdingOnlyMovesCloudAndIsMild() {
        LayeredField field = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1, ROUNDED);
        LayeredField oneLevel = new LayeredField(SEED, 1, LayeredWeather.CLEAR, new LayeredBodies(), 1, ROUNDED);
        LayeredField older = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1, FairClouds.ONE_THREE_DEFAULTS);
        double least = Double.MAX_VALUE;
        double most = 0.0;
        for (int i = 0; i < 4_000; i++) {
            double x = i * 97.0;
            double z = i * 53.0 - 90_000.0;
            for (int grid = 0; grid < LayeredLevels.MOST_LEVELS; grid++) {
                double crowding = field.crowding(LayeredLevels.grid(grid), x, z, 0.0f);
                least = Math.min(least, crowding);
                most = Math.max(most, crowding);
                if (grid == LayeredLevels.MOST_LEVELS - 1) {
                    assertEquals(1.0, crowding, "the highest level has nothing over it");
                }
            }
            assertEquals(1.0, oneLevel.crowding(LayeredLevels.grid(0), x, z, 0.0f), "one level shown");
            assertEquals(1.0, older.crowding(LayeredLevels.grid(0), x, z, 0.0f), "1.3.0's meaning");
            assertEquals(1.0, field.crowding(LayeredLevels.grid(0), x, z, 1.0f), "under a whole overcast");
        }
        // Under a cloud of the level above, never less than 1 - CROWDING of the cover; elsewhere a little more.
        assertTrue(least >= 1.0 - LayeredField.CROWDING - 1e-9 && least < 0.85, "least " + least);
        assertTrue(most > 1.0 && most < 1.0 / (1.0 - LayeredField.CROWDING), "most " + most);
    }

    @Test
    void printsTheReadings() {
        assumeTrue(Boolean.getBoolean("layeredclouds.probe"));
        for (int grid = 0; grid < LayeredLevels.MOST_LEVELS; grid++) {
            System.out.printf(Locale.ROOT, "flat cover level %d: %.5f%n", grid + 1, flatCover(ROUNDED, grid));
        }
        System.out.printf(Locale.ROOT, "low level cover with its bodies: %.5f%n", lowCover(ROUNDED));
        System.out.printf(Locale.ROOT, "tall bodies: %s%n", tallBodies(ROUNDED));
        System.out.printf(Locale.ROOT, "under an overcast, every level: %.5f %.5f %.5f %.5f%n", cover(ROUNDED, 0, OVERCAST),
            cover(ROUNDED, 1, OVERCAST), cover(ROUNDED, 2, OVERCAST), cover(ROUNDED, 3, OVERCAST));
        for (int kind = 0; kind < 2; kind++) {
            double[] reading = bodyShapes(ROUNDED, kind == 1);
            System.out.printf(Locale.ROOT, "%s: reach %.2f, height %.2f blocks, width over height %.3f%n", kind == 1 ? "middling" : "clumps",
                reading[0], reading[1], reading[2]);
        }
        System.out.print(census());
    }

    /** The share of a level's columns with flat cloud, bodies left out, over {@link #CHUNKS} chunks on each of {@link #SKIES} skies. */
    static double flatCover(FairClouds fair, int grid) {
        FairAmounts amounts = FairAmounts.of(fair, 4);
        return cover(fair, grid, new FairAmounts(amounts.flat(), amounts.lowFlat(), 0.0, 0.0));
    }

    /** The share of the low level's columns with cloud, flat or body. */
    static double lowCover(FairClouds fair) {
        return cover(fair, 0, FairAmounts.of(fair, 4));
    }

    /** A level's cover with all its clouds under this weather. */
    static double cover(FairClouds fair, int grid, LayeredWeather weather) {
        return cover(fair, grid, FairAmounts.of(fair, 4), weather);
    }

    /**
     * The mean reach and height of 2,000 fair-weather bodies of the clump ranks (or the middling), in blocks, and the mean
     * of each one's width over its height.
     */
    static double[] bodyShapes(FairClouds fair, boolean middling) {
        double radius = 0.0;
        double height = 0.0;
        double flatness = 0.0;
        int count = 0;
        for (int i = 0; count < 2_000; i++) {
            long hash = LayeredNoise.hash(SEED, 0x5123, i);
            double rank = LayeredNoise.unit(LayeredNoise.mix(hash + 0x9E3779B97F4A7C15L));
            boolean clump = rank < 0.25;
            if (rank >= LayeredBodies.TALL_FROM || (middling ? rank < 0.5 : !clump)) {
                continue;
            }
            LayeredBodies.Body body = LayeredBodies.make(hash, false, 0.0, 0.0, 0.0f, 0.0f, 4, fair);
            int top = 0;
            for (int column = 0; column < body.low().length; column++) {
                top = Math.max(top, StepBits.highest(body.low()[column], body.high()[column]) + 1);
            }
            radius += body.radiusBlocks();
            height += top * LayeredLevels.STEP;
            flatness += 2.0 * body.radiusBlocks() / (top * LayeredLevels.STEP);
            count++;
        }
        return new double[] {radius / count, height / count, flatness / count};
    }

    private static double cover(FairClouds fair, int grid, FairAmounts amounts) {
        return cover(fair, grid, amounts, LayeredWeather.CLEAR);
    }

    private static double cover(FairClouds fair, int grid, FairAmounts amounts, LayeredWeather weather) {
        long columns = 0;
        long clouded = 0;
        for (int sky = 0; sky < SKIES; sky++) {
            LayeredField field = new LayeredField(LayeredNoise.hash(SEED, sky), 4, weather, new LayeredBodies(), 1, fair, amounts);
            for (int chunk = 0; chunk < CHUNKS; chunk++) {
                ChunkVoxels voxels = new ChunkVoxels();
                field.sample(new ChunkKey(grid, 0, chunk % 25 * 7 - 87, chunk / 25 * 7 - 84), voxels);
                for (int z = 0; z < ChunkKey.CELLS; z++) {
                    for (int x = 0; x < ChunkKey.CELLS; x++) {
                        columns++;
                        clouded += voxels.anyIn(x, z) ? 1 : 0;
                    }
                }
            }
        }
        return clouded / (double) columns;
    }

    /** How many tall bodies stand on 2,500 lattice cells in fair weather, and a checksum of every box of them. */
    static String tallBodies(FairClouds fair) {
        FairAmounts amounts = FairAmounts.of(fair, 4);
        ClearPatches clear = ClearPatches.of(SEED, fair);
        LayeredBodies bodies = new LayeredBodies();
        LayeredWeather.Sample scratch = new LayeredWeather.Sample();
        int count = 0;
        long sum = 0;
        for (int cell = 0; cell < 2_500; cell++) {
            int x = cell % 50 - 25;
            int z = cell / 50 - 25;
            long cellHash = LayeredNoise.hash(SEED, 0xFA14L, LayeredNoise.hash(x, z));
            if (LayeredNoise.unit(LayeredNoise.mix(cellHash + 0x9E3779B97F4A7C15L)) < LayeredBodies.TALL_FROM) {
                continue;
            }
            LayeredBodies.Body body = bodies.get(SEED, false, x, z, LayeredWeather.CLEAR, 4, 1, scratch, fair, amounts, clear,
                HorizonThinning.NONE);
            if (body == null) {
                continue;
            }
            count++;
            sum = sum * 31 + Arrays.hashCode(body.low()) * 17L + Arrays.hashCode(body.high()) + body.minX() * 7L + body.minZ()
                + body.width() * 3L + body.radiusBlocks();
        }
        return count + " " + Long.toHexString(sum);
    }
}
