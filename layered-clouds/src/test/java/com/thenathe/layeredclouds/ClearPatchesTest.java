package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The clear patches (1.3.0): none at 0 %, so the sky is exactly what it was; at the defaults a bounded part of the
 * sky's cover goes, some broad stretches are open through every level, their edges thin out rather than cut, and
 * storms take no notice.
 */
class ClearPatchesTest {
    private static final long SEED = LayeredField.skySeed(42L);
    /** The stretch of sky looked over: 16 km, in squares of this many blocks. */
    private static final int SQUARE = 384;
    private static final int SQUARES = 42;

    @Test
    void noPatchesChangeNothing() {
        assertEquals(ClearPatches.NONE, ClearPatches.of(SEED, FairClouds.ONE_THREE_DEFAULTS.withClearPatches(0)));
        for (int i = 0; i < 1_000; i++) {
            assertEquals(1.0, ClearPatches.NONE.keep(i * 137.0, i * -71.0));
        }
        FairClouds without = FairClouds.ONE_THREE_DEFAULTS.withClearPatches(0);
        FairClouds with = FairClouds.ONE_THREE_DEFAULTS;
        List<LayeredWeather> skies = List.of(LayeredWeather.CLEAR);
        assertEquals(OneZeroSkyTest.fingerprint(skies, without), OneZeroSkyTest.fingerprint(skies, without.withClearPatches(0)));
        assertTrue(OneZeroSkyTest.fingerprint(skies, without) != OneZeroSkyTest.fingerprint(skies, with), "the patches change the sky");
    }

    @Test
    void atTheDefaultsSomeOfTheSkyOpensUp() {
        Sky without = sky(FairClouds.ONE_THREE_DEFAULTS.withClearPatches(0));
        Sky with = sky(FairClouds.ONE_THREE_DEFAULTS);
        double drop = 1.0 - with.cover / without.cover;
        assertTrue(drop > 0.05 && drop < 0.3, "the cover drops by " + drop);
        assertTrue(with.emptySquares > SQUARES * SQUARES / 50, with.emptySquares + " squares open through every level");
        assertTrue(with.emptySquares > without.emptySquares * 3 + 5, without.emptySquares + " then " + with.emptySquares);
        Sky most = sky(FairClouds.ONE_THREE_DEFAULTS.withClearPatches(FairClouds.MOST_CLEAR_PATCHES));
        double mostDrop = 1.0 - most.cover / without.cover;
        if (Boolean.getBoolean("layeredclouds.probe")) {
            System.out.printf("Clear patches: the low level's cover drops by %.3f at the defaults, %.3f at the most; squares open through "
                + "every level %d without, %d at the defaults, %d at the most, of %d%n", drop, mostDrop, without.emptySquares,
                with.emptySquares, most.emptySquares, SQUARES * SQUARES);
        }
        assertTrue(mostDrop > drop && mostDrop < 0.6, "at the most the cover drops by " + mostDrop);
    }

    @Test
    void aPatchThinsOutTowardItsMiddle() {
        ClearPatches patches = ClearPatches.of(SEED, FairClouds.ONE_THREE_DEFAULTS);
        int open = 0;
        int edge = 0;
        int whole = 0;
        for (int i = 0; i < 40_000; i++) {
            double keep = patches.keep((i % 200) * 80.0, (i / 200) * 80.0);
            open += keep == 0.0 ? 1 : 0;
            whole += keep == 1.0 ? 1 : 0;
            edge += keep > 0.0 && keep < 1.0 ? 1 : 0;
        }
        assertTrue(open > 400 && whole > 30_000, open + " open, " + whole + " untouched");
        // The edge is a band, not a line: about as much of the sky lies on it as in the patches' open middles.
        assertTrue(edge > open / 2, edge + " points on an edge");
    }

    @Test
    void stormsTakeNoNotice() {
        LayeredWeather storm = LayeredFieldTest.storm(0.0, 0.0, 1_500.0, true);
        for (int chunk = 0; chunk < 9; chunk++) {
            ChunkKey key = new ChunkKey(0, 0, chunk % 3 - 1, chunk / 3 - 1);
            ChunkVoxels without = new ChunkVoxels();
            ChunkVoxels with = new ChunkVoxels();
            new LayeredField(SEED, 4, storm, new LayeredBodies(), 1, FairClouds.ONE_THREE_DEFAULTS.withClearPatches(0)).sample(key, without);
            new LayeredField(SEED, 4, storm, new LayeredBodies(), 1, FairClouds.ONE_THREE_DEFAULTS.withClearPatches(100)).sample(key, with);
            assertArrayEquals(without.low, with.low, "chunk " + key + " under the storm");
            assertArrayEquals(without.high, with.high);
        }
    }

    private record Sky(double cover, int emptySquares) {
    }

    /**
     * Over 16 km of clear sky, four levels shown: the share of the low level's columns with cloud, and how many squares
     * have no cloud on any level.
     */
    private static Sky sky(FairClouds fair) {
        LayeredField field = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1, fair);
        int blocks = SQUARE * SQUARES;
        boolean[][] clouded = new boolean[SQUARES][SQUARES];
        long columns = 0;
        long lowClouded = 0;
        for (int grid = 0; grid < LayeredLevels.MOST_LEVELS; grid++) {
            int cell = LayeredLevels.grid(grid).cell();
            // Boxes of about 16 blocks, as far chunks have.
            int shift = Integer.numberOfTrailingZeros(Integer.highestOneBit(Math.max(1, 16 / cell)));
            int box = cell << shift;
            int chunks = (int) Math.ceil(blocks / (double) (ChunkKey.CELLS * box));
            for (int cz = 0; cz < chunks; cz++) {
                for (int cx = 0; cx < chunks; cx++) {
                    ChunkKey key = new ChunkKey(grid, shift, cx - chunks / 2, cz - chunks / 2);
                    ChunkVoxels voxels = new ChunkVoxels();
                    field.sample(key, voxels);
                    for (int z = 0; z < ChunkKey.CELLS; z++) {
                        for (int x = 0; x < ChunkKey.CELLS; x++) {
                            int squareX = (int) Math.floor((key.minX() + (x + 0.5) * box + blocks / 2.0) / SQUARE);
                            int squareZ = (int) Math.floor((key.minZ() + (z + 0.5) * box + blocks / 2.0) / SQUARE);
                            if (squareX < 0 || squareZ < 0 || squareX >= SQUARES || squareZ >= SQUARES) {
                                continue;
                            }
                            boolean cloud = voxels.anyIn(x, z);
                            if (grid == 0) {
                                columns++;
                                lowClouded += cloud ? 1 : 0;
                            }
                            clouded[squareX][squareZ] |= cloud;
                        }
                    }
                }
            }
        }
        int empty = 0;
        for (boolean[] row : clouded) {
            for (boolean cloud : row) {
                empty += cloud ? 0 : 1;
            }
        }
        return new Sky(lowClouded / (double) columns, empty);
    }
}
