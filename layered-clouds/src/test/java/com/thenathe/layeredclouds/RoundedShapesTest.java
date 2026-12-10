package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * 1.4.0's rounded shapes ({@link FairClouds.Shapes#ONE_FOUR}): fair-weather bodies dome on top, round over at their rim
 * and step in small, uneven steps rather than a few tall walls, at the sizes and in the places 1.3.0's stood; flat clouds
 * lose their lone boxes and square corners and keep their amount; and neighbouring chunks agree where they meet.
 */
class RoundedShapesTest {
    private static final long SEED = LayeredField.skySeed(42L);
    private static final FairClouds STEPPED = FairClouds.ONE_THREE_DEFAULTS;
    private static final FairClouds ROUNDED = FairClouds.ONE_FOUR_DEFAULTS;

    @Test
    void theRoundedMeaningIsChosenOnlyAwayFromOneZerosSizes() {
        assertTrue(ROUNDED.rounded());
        assertTrue(!STEPPED.rounded() && !FairClouds.DEFAULTS.rounded());
        FairClouds oneTwoOne = new FairClouds(50, false, 100, 0, 20, 0).withShapes(FairClouds.Shapes.ONE_FOUR);
        assertTrue(!oneTwoOne.rounded(), "1.2.1's sky is still 1.2.1's with the newest meaning");
        assertTrue(!oneTwoOne.withDensity(120).rounded(), "the density alone never rounds 1.0.0's shapes");
        assertTrue(oneTwoOne.withTall(21).rounded());
        assertEquals(FairClouds.ONE_THREE_DEFAULTS.withShapes(FairClouds.Shapes.ONE_FOUR), FairClouds.ONE_FOUR_DEFAULTS);
        assertTrue(ROUNDED.keepsClearPatches());
    }

    @Test
    void roundedBodiesKeepTheirSizesAndPlaces() {
        Shapes stepped = shapes(STEPPED);
        Shapes rounded = shapes(ROUNDED);
        assertEquals(stepped.tallest, rounded.tallest, "the tallest body stands as tall");
        // Since 1.6.0 the clumps and middling bodies are broader (CloudSizesTest); the tall clouds keep their size.
        double[] steppedTall = ground(STEPPED, true);
        double[] roundedTall = ground(ROUNDED, true);
        assertEquals(1.0, roundedTall[0] / steppedTall[0], 0.05, "a tall body covers as much ground");
        assertEquals(1.0, roundedTall[1] / steppedTall[1], 0.05, "and reaches as far");
        assertTrue(ground(ROUNDED, false)[0] > ground(STEPPED, false)[0] * 1.2, "the smaller bodies are broader");
    }

    /** The mean ground (columns) and reach (blocks) of the tall bodies among 600, or of the others. */
    private static double[] ground(FairClouds fair, boolean tall) {
        double columns = 0.0;
        double reach = 0.0;
        int count = 0;
        for (int i = 0; i < 600; i++) {
            long hash = LayeredNoise.hash(SEED, i);
            double rank = LayeredNoise.unit(LayeredNoise.mix(hash + 0x9E3779B97F4A7C15L));
            if ((rank >= LayeredBodies.TALL_FROM) != tall) {
                continue;
            }
            LayeredBodies.Body body = LayeredBodies.make(hash, false, 0.0, 0.0, 0.0f, 0.0f, 4, fair);
            for (int column = 0; column < body.low().length; column++) {
                columns += (body.low()[column] | body.high()[column]) != 0L ? 1 : 0;
            }
            reach += body.radiusBlocks();
            count++;
        }
        return new double[] {columns / count, reach / count};
    }

    @Test
    void roundedBodiesDomeAndRoundOverAtTheirRim() {
        Shapes stepped = shapes(STEPPED);
        Shapes rounded = shapes(ROUNDED);
        if (Boolean.getBoolean("layeredclouds.probe")) {
            System.out.printf(Locale.ROOT, "stepped %s%nrounded %s%n", stepped, rounded);
        }
        // A flat top is many columns at the full height; a dome has few.
        assertTrue(rounded.atFullHeight < 0.1 && rounded.atFullHeight < stepped.atFullHeight / 3, stepped + " then " + rounded);
        // Its rim stands lower against its height: the side rounds over rather than standing as a wall.
        assertTrue(rounded.rimHeight < stepped.rimHeight * 0.8, stepped + " then " + rounded);
        // Fewer tall walls between neighbouring columns: steps of three or more (twelve blocks) are rarer.
        assertTrue(rounded.tallSteps < stepped.tallSteps * 0.7, stepped + " then " + rounded);
    }

    @Test
    void everyRoundedBodyIsOnePieceWithinItsReach() {
        FairClouds largest = ROUNDED.withLargest(FairClouds.MOST_LARGEST).withVariation(100);
        for (int i = 0; i < 160; i++) {
            LayeredBodies.Body body = LayeredBodies.make(LayeredNoise.hash(SEED, i), false, i * 300.0, 0.0, (i % 3) / 2.0f, 0.0f,
                1 + i % 4, largest);
            assertEquals(1, LayeredFieldTest.pieces(body), "body " + i + " falls apart");
            double middle = i * 300.0;
            int cell = LayeredLevels.grid(0).cell();
            assertTrue(body.minX() * cell >= middle - LayeredBodies.mostExtent(largest) - cell
                && (body.minX() + body.width()) * cell <= middle + LayeredBodies.mostExtent(largest) + cell, "body " + i + " reaches too far");
            for (int column = 0; column < body.low().length; column++) {
                assertTrue(StepBits.highest(body.low()[column], body.high()[column]) < LayeredLevels.topSteps(1 + i % 4),
                    "body " + i + " stands over the levels' top");
            }
        }
    }

    /**
     * Without lone boxes. The amount each level covers was checked against 1.3.0's shapes here up to 1.5.0; since 1.6.0's
     * broader clouds a sample this size varies too much for that, and CloudSizesTest holds it to 1.5.0's over a wider one.
     */
    @Test
    void roundedFlatCloudsHaveNoLoneBoxes() {
        LayeredField field = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1, ROUNDED);
        for (int grid = 1; grid < LayeredLevels.MOST_LEVELS; grid++) {
            for (int chunk = 0; chunk < 25; chunk++) {
                ChunkVoxels voxels = new ChunkVoxels();
                field.sample(new ChunkKey(grid, 0, chunk % 5 - 2, chunk / 5 - 2), voxels);
                for (int z = 0; z < ChunkKey.CELLS; z++) {
                    for (int x = 0; x < ChunkKey.CELLS; x++) {
                        if (!voxels.anyIn(x, z)) {
                            continue;
                        }
                        int neighbours = 0;
                        for (int dz = -1; dz <= 1; dz++) {
                            for (int dx = -1; dx <= 1; dx++) {
                                neighbours += (dx != 0 || dz != 0) && voxels.anyIn(x + dx, z + dz) ? 1 : 0;
                            }
                        }
                        assertTrue(neighbours > 0, "a lone box on level " + (grid + 1));
                    }
                }
            }
        }
    }

    @Test
    void neighbouringChunksAgreeWhereTheyMeet() {
        LayeredWeather storm = LayeredFieldTest.storm(0.0, 0.0, 900.0, true);
        for (LayeredWeather weather : new LayeredWeather[] {LayeredWeather.CLEAR, storm}) {
            LayeredField field = new LayeredField(SEED, 4, weather, new LayeredBodies(), 1, ROUNDED);
            for (int grid = 0; grid < LayeredLevels.MOST_LEVELS; grid++) {
                for (int shift = 0; shift <= 2; shift += 2) {
                    ChunkVoxels west = new ChunkVoxels();
                    ChunkVoxels east = new ChunkVoxels();
                    field.sample(new ChunkKey(grid, shift, 0, 0), west);
                    field.sample(new ChunkKey(grid, shift, 1, 0), east);
                    for (int z = -1; z <= ChunkKey.CELLS; z++) {
                        for (int step = 0; step < StepBits.STEPS; step++) {
                            assertEquals(west.solid(ChunkKey.CELLS - 1, step, z), east.solid(-1, step, z), "level " + (grid + 1) + " row " + z);
                            assertEquals(west.solid(ChunkKey.CELLS, step, z), east.solid(0, step, z), "level " + (grid + 1) + " row " + z);
                        }
                    }
                }
            }
        }
    }

    /** What 600 fair-weather bodies come to, four levels shown; the shape readings over those at least 8 steps tall. */
    private record Shapes(int tallest, double footprint, double radius, double atFullHeight, double rimHeight, double tallSteps) {
        @Override
        public String toString() {
            return String.format(Locale.ROOT, "tallest %d steps, ground %.0f columns, radius %.1f, at full height %.3f, rim %.3f of the height, "
                + "steps of three or more %.3f", tallest, footprint, radius, atFullHeight, rimHeight, tallSteps);
        }
    }

    private static Shapes shapes(FairClouds fair) {
        int tallest = 0;
        double footprint = 0.0;
        double radius = 0.0;
        double atFullHeight = 0.0;
        double rimHeight = 0.0;
        double tallSteps = 0.0;
        int measured = 0;
        int count = 600;
        for (int i = 0; i < count; i++) {
            LayeredBodies.Body body = LayeredBodies.make(LayeredNoise.hash(SEED, i), false, 0.0, 0.0, 0.0f, 0.0f, 4, fair);
            int width = body.width();
            int[] heights = new int[body.low().length];
            int most = 0;
            int columns = 0;
            for (int column = 0; column < heights.length; column++) {
                heights[column] = StepBits.highest(body.low()[column], body.high()[column]) + 1;
                most = Math.max(most, heights[column]);
                columns += heights[column] > 0 ? 1 : 0;
            }
            tallest = Math.max(tallest, most);
            footprint += columns;
            radius += body.radiusBlocks();
            if (most < 8) {
                continue;
            }
            int full = 0;
            int rims = 0;
            double rimSum = 0.0;
            int pairs = 0;
            int tall = 0;
            for (int z = 0; z < body.depth(); z++) {
                for (int x = 0; x < width; x++) {
                    int column = x + z * width;
                    if (heights[column] == 0) {
                        continue;
                    }
                    full += heights[column] == most ? 1 : 0;
                    boolean rim = x == 0 || z == 0 || x == width - 1 || z == body.depth() - 1 || heights[column - 1] == 0
                        || heights[column + 1] == 0 || heights[column - width] == 0 || heights[column + width] == 0;
                    if (rim) {
                        rims++;
                        rimSum += heights[column];
                    }
                    if (x > 0 && heights[column - 1] > 0) {
                        pairs++;
                        tall += Math.abs(heights[column] - heights[column - 1]) >= 3 ? 1 : 0;
                    }
                }
            }
            atFullHeight += full / (double) columns;
            rimHeight += rimSum / rims / most;
            tallSteps += pairs == 0 ? 0.0 : tall / (double) pairs;
            measured++;
        }
        return new Shapes(tallest, footprint / count, radius / count, atFullHeight / measured, rimHeight / measured, tallSteps / measured);
    }
}
