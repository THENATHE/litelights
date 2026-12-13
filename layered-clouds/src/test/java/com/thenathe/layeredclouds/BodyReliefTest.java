package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import org.junit.jupiter.api.Test;

/**
 * 1.7.0's rounded bodies ({@link RoundedSurface}): every body stands where 1.6.0's did, as large and as high, with the
 * same footprint; its surface is in small steps; the tall clouds' undersides have relief within bounds, lowest under the
 * thick middle, and the middling bodies' a lighter one, the clumps' none; and nothing opens through a body or hangs a lone
 * box under it. A storm's domes are in small steps too, still standing on the floor. Readings against 1.6.0's are from
 * v1.6.0 with these measures ({@link BodySurfaces}).
 */
class BodyReliefTest {
    private static final FairClouds ROUNDED = FairClouds.ONE_FOUR_DEFAULTS;
    private static final FairClouds LARGEST = ROUNDED.withLargest(FairClouds.MOST_LARGEST).withVariation(FairClouds.MOST_VARIATION);
    /** v1.6.0's outlines ({@link BodySurfaces#outlines}) of the clumps, middling bodies and tall clouds, at the defaults and the largest sizes. */
    private static final String[][] ONE_SIX_OUTLINES = {
        {"22 1b989441675617bf", "23 74f3e8a09faf5313"},
        {"50 cfa7e2d6e9278c9e", "52 7ae5309820c5a12f"},
        {CloudSizesTest.ONE_SIX_TALL_OUTLINES, "41 e9448117b19e8eb8"}};
    /** v1.6.0's tall clouds: the mean size of the flat tread a column of their tops stands in, and their rims' mean height in steps. */
    private static final double ONE_SIX_TALL_TREAD = 28.0;
    private static final double ONE_SIX_TALL_RIM = 4.60;
    private static final double ONE_SIX_MIDDLING_TREAD = 23.1;
    /** v1.6.0's rain storms' domes (40 at a rain core's lift): their mean tread and their share of risers over two steps. */
    private static final double ONE_SIX_DOME_TREAD = 13.1;
    private static final double ONE_SIX_DOME_RISERS_OVER_TWO = 0.091;

    @Test
    void everyBodyStandsWhereOneSixsDidAsLargeAndAsHigh() {
        for (BodySurfaces.Kind kind : BodySurfaces.Kind.values()) {
            assertEquals(ONE_SIX_OUTLINES[kind.ordinal()][0], BodySurfaces.outlines(BodySurfaces.bodies(ROUNDED, kind)), kind + " at the defaults");
            assertEquals(ONE_SIX_OUTLINES[kind.ordinal()][1], BodySurfaces.outlines(BodySurfaces.bodies(LARGEST, kind)), kind + " at the largest");
        }
    }

    @Test
    void aTallCloudsUndersideUndulatesByAFewSteps() {
        BodySurfaces.Reading tall = BodySurfaces.read(BodySurfaces.bodies(ROUNDED, BodySurfaces.Kind.TALL));
        // 1.6.0: no range at all, every column on the floor.
        assertTrue(tall.meanBaseRange() >= 2.5 && tall.meanBaseRange() <= 5.0, "range " + tall.meanBaseRange());
        assertTrue(tall.mostBaseRange() <= (int) Math.ceil(RoundedSurface.RIM_LIFT_STEPS + RoundedSurface.HOLLOW_STEPS) + 1,
            "most " + tall.mostBaseRange());
        assertTrue(tall.meanBaseSpread() >= 0.5 && tall.meanBaseSpread() <= 1.6, "spread " + tall.meanBaseSpread());
        // Broadly level: the lowest level is still the commonest, but far from all of it.
        assertTrue(tall.atLowest() >= 0.15 && tall.atLowest() <= 0.6, "at the lowest level " + tall.atLowest());
    }

    @Test
    void aTallCloudsUndersideIsLowestUnderItsThickMiddle() {
        double middle = 0.0;
        double rim = 0.0;
        long middleColumns = 0;
        long rimColumns = 0;
        for (LayeredBodies.Body body : BodySurfaces.bodies(ROUNDED, BodySurfaces.Kind.TALL)) {
            int[] tops = BodySurfaces.tops(body);
            int[] bottoms = BodySurfaces.bottoms(body);
            int thickest = 0;
            for (int top : tops) {
                thickest = Math.max(thickest, top);
            }
            for (int column = 0; column < tops.length; column++) {
                if (tops[column] == 0) {
                    continue;
                }
                if (tops[column] * 2 >= thickest) {
                    middle += bottoms[column];
                    middleColumns++;
                } else if (onOutline(tops, column, body.width(), body.depth())) {
                    rim += bottoms[column];
                    rimColumns++;
                }
            }
        }
        middle /= middleColumns;
        rim /= rimColumns;
        assertTrue(middle < 1.0 && rim > middle + 0.4, "middle " + middle + ", rim " + rim);
    }

    @Test
    void middlingBodiesHaveALighterReliefAndClumpsNone() {
        BodySurfaces.Reading middling = BodySurfaces.read(BodySurfaces.bodies(ROUNDED, BodySurfaces.Kind.MIDDLING));
        BodySurfaces.Reading tall = BodySurfaces.read(BodySurfaces.bodies(ROUNDED, BodySurfaces.Kind.TALL));
        assertTrue(middling.meanBaseRange() > 0.3 && middling.meanBaseRange() < tall.meanBaseRange() * 0.5,
            "range " + middling.meanBaseRange());
        assertTrue(middling.mostBaseRange() <= 2, "most " + middling.mostBaseRange());
        BodySurfaces.Reading clumps = BodySurfaces.read(BodySurfaces.bodies(ROUNDED, BodySurfaces.Kind.CLUMP));
        assertEquals(1.0, clumps.floorShare(), "clumps stand on the floor");
    }

    @Test
    void nothingOpensThroughABodyAndItStaysOnePiece() {
        for (FairClouds fair : List.of(ROUNDED, LARGEST)) {
            for (BodySurfaces.Kind kind : BodySurfaces.Kind.values()) {
                for (LayeredBodies.Body body : BodySurfaces.bodies(fair, kind)) {
                    int[] tops = BodySurfaces.tops(body);
                    int[] bottoms = BodySurfaces.bottoms(body);
                    int width = body.width();
                    for (int column = 0; column < tops.length; column++) {
                        if (tops[column] == 0) {
                            continue;
                        }
                        int boxes = Long.bitCount(body.low()[column]) + Long.bitCount(body.high()[column]);
                        // One run of boxes, about half the column's height or more.
                        assertEquals(tops[column] - bottoms[column], boxes, kind + ": a gap in a column");
                        assertTrue(boxes >= RoundedSurface.thinnest(tops[column]), kind + ": " + boxes + " boxes under a top of " + tops[column]);
                        // Each neighbour shares a face with it.
                        int x = column % width;
                        if (x + 1 < width && tops[column + 1] != 0) {
                            assertTrue(bottoms[column] < tops[column + 1] && bottoms[column + 1] < tops[column], kind + ": apart from a neighbour");
                        }
                        if (column + width < tops.length && tops[column + width] != 0) {
                            assertTrue(bottoms[column] < tops[column + width] && bottoms[column + width] < tops[column],
                                kind + ": apart from a neighbour");
                        }
                    }
                }
            }
        }
    }

    @Test
    void noLoneBoxHangsUnderAnUndersideOrIsCutIntoIt() {
        for (FairClouds fair : List.of(ROUNDED, LARGEST)) {
            for (BodySurfaces.Kind kind : BodySurfaces.Kind.values()) {
                int lone = 0;
                for (LayeredBodies.Body body : BodySurfaces.bodies(fair, kind)) {
                    lone += loneUndersides(BodySurfaces.bottoms(body), body.width(), body.depth());
                }
                assertEquals(0, lone, kind + " at " + fair);
            }
        }
    }

    @Test
    void theSurfaceIsInSmallSteps() {
        BodySurfaces.Reading tall = BodySurfaces.read(BodySurfaces.bodies(ROUNDED, BodySurfaces.Kind.TALL));
        BodySurfaces.Reading middling = BodySurfaces.read(BodySurfaces.bodies(ROUNDED, BodySurfaces.Kind.MIDDLING));
        // The broad terraces break into small heads, the wall round the rim into stairs; the bulging sides stay walls.
        assertTrue(tall.meanTread() < ONE_SIX_TALL_TREAD * 0.4, "tall tread " + tall.meanTread());
        assertTrue(middling.meanTread() < ONE_SIX_MIDDLING_TREAD * 0.9, "middling tread " + middling.meanTread());
        assertTrue(rimHeight(BodySurfaces.bodies(ROUNDED, BodySurfaces.Kind.TALL)) < ONE_SIX_TALL_RIM * 0.8, "the wall round the rim");
        assertTrue(tall.risersOverTwo() < 0.08 && middling.risersOverTwo() < 0.01, "risers over two steps");
    }

    @Test
    void aStormsDomesAreInSmallStepsAndStillStandOnTheFloor() {
        List<LayeredBodies.Body> domes = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            LayeredBodies.Body dome = LayeredBodies.makeDome(LayeredNoise.hash(BodySurfaces.SEED, i), (i % 7) * 500.0, (i / 7) * 500.0,
                0.5f, 0.5f, 4);
            if (dome != null) {
                domes.add(dome);
            }
        }
        BodySurfaces.Reading reading = BodySurfaces.read(domes);
        assertTrue(reading.meanTread() < ONE_SIX_DOME_TREAD * 0.6, "dome tread " + reading.meanTread());
        assertTrue(reading.risersOverTwo() <= ONE_SIX_DOME_RISERS_OVER_TWO, "dome risers over two steps " + reading.risersOverTwo());
        assertEquals(1.0, reading.floorShare(), "every column of a rain storm's dome on the floor, so it rises out of the deck");
    }

    @Test
    void theCloudBaseRoundAPointIsTheLowestUndersideThere() {
        ForkJoinPool pool = new ForkJoinPool(2);
        LayeredBuild build = new LayeredBuilder(pool).build(new LayeredBuilder.Request(BodySurfaces.SEED, 4, LayeredWeather.CLEAR, 0.0,
            0.0, 1_024.0, 1, true, false, ROUNDED));
        pool.shutdown();
        int clouded = 0;
        int lifted = 0;
        for (int z = -900; z <= 900; z += 12) {
            for (int x = -900; x <= 900; x += 12) {
                float base = build.cloudBaseAround(x, z, 6.0);
                boolean any = build.coverAround(x, z, 6.0) > 0.0f;
                assertEquals(any, base >= 0.0f, "a base wherever there is cloud, at " + x + ", " + z);
                if (any) {
                    clouded++;
                    lifted += base > 0.0f ? 1 : 0;
                    assertTrue(base < build.rainCloudTopAround(x, z, 6.0), "the base under the rain cloud's top");
                }
            }
        }
        assertTrue(clouded > 0 && lifted > 0, clouded + " clouded, " + lifted + " lifted");
    }

    /** The mean top of the columns on the bodies' outlines, in steps: how tall the wall round each body's rim stands. */
    private static double rimHeight(List<LayeredBodies.Body> bodies) {
        long sum = 0;
        long count = 0;
        for (LayeredBodies.Body body : bodies) {
            int[] tops = BodySurfaces.tops(body);
            for (int column = 0; column < tops.length; column++) {
                if (tops[column] != 0 && onOutline(tops, column, body.width(), body.depth())) {
                    sum += tops[column];
                    count++;
                }
            }
        }
        return sum / (double) count;
    }

    private static boolean onOutline(int[] tops, int column, int width, int depth) {
        int x = column % width;
        int z = column / width;
        return x == 0 || z == 0 || x == width - 1 || z == depth - 1 || tops[column - 1] == 0 || tops[column + 1] == 0
            || tops[column - width] == 0 || tops[column + width] == 0;
    }

    /** The columns with three or four side neighbours whose underside lies under every one's, or over every one's. */
    static int loneUndersides(int[] bottoms, int width, int depth) {
        return loneUndersides(bottoms, width, depth, 0);
    }

    /**
     * {@link #loneUndersides} leaving out the columns within {@code margin} of the area's edge, for an area cut out of a
     * wider sky, where what lies past the edge is unknown.
     */
    static int loneUndersides(int[] bottoms, int width, int depth, int margin) {
        int lone = 0;
        for (int column = 0; column < bottoms.length; column++) {
            int x = column % width;
            int z = column / width;
            if (bottoms[column] < 0 || x < margin || z < margin || x >= width - margin || z >= depth - margin) {
                continue;
            }
            int[] beside = {x > 0 ? column - 1 : -1, x < width - 1 ? column + 1 : -1, z > 0 ? column - width : -1,
                z < depth - 1 ? column + width : -1};
            int lower = 0;
            int higher = 0;
            int neighbours = 0;
            for (int next : beside) {
                if (next >= 0 && bottoms[next] >= 0) {
                    neighbours++;
                    lower += bottoms[next] < bottoms[column] ? 1 : 0;
                    higher += bottoms[next] > bottoms[column] ? 1 : 0;
                }
            }
            if (neighbours >= 3 && (lower == neighbours || higher == neighbours)) {
                lone++;
            }
        }
        return lone;
    }
}
