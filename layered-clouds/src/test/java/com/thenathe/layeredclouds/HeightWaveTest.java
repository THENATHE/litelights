package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import org.junit.jupiter.api.Test;

/**
 * The height wave under the rounded sky's flat clouds (since 1.5.0): the low and middle levels' flat clouds stand 0, 1 or
 * 2 steps over their floor, each cloud whole at one height and inside its level's room; the high levels' wisps stay on
 * their floor; and the same every time.
 */
class HeightWaveTest {
    private static final long SEED = LayeredField.skySeed(42L);
    private static final FairClouds ROUNDED = FairClouds.ONE_FOUR_DEFAULTS;
    private static final int NONE = -1;

    @Test
    void theWaveStaysInsideEachLevelsRoom() {
        for (int grid = 0; grid < LayeredLevels.MOST_LEVELS; grid++) {
            LayeredLevels.Grid level = LayeredLevels.grid(grid);
            int room = grid == 0 ? LayeredLevels.LOW_LEVEL_STEPS : level.steps();
            int[] counts = new int[LayeredField.WAVE_STEPS];
            for (int seed = 0; seed < 3; seed++) {
                int[][] undersides = flatUndersides(LayeredField.skySeed(seed), grid, 4);
                for (int[] row : undersides) {
                    for (int underside : row) {
                        if (underside != NONE) {
                            assertTrue(underside < LayeredField.WAVE_STEPS, "level " + (grid + 1) + " lifted " + underside);
                            counts[underside]++;
                        }
                    }
                }
                int[][] tops = flatTops(LayeredField.skySeed(seed), grid, 4);
                for (int[] row : tops) {
                    for (int top : row) {
                        assertTrue(top <= room, "level " + (grid + 1) + " reaches step " + top + " of " + room);
                    }
                }
            }
            if (LayeredField.waves(level)) {
                // Every step of the wave is used.
                for (int step = 0; step < LayeredField.WAVE_STEPS; step++) {
                    assertTrue(counts[step] > 0, "level " + (grid + 1) + " has no cloud " + step + " steps up");
                }
            } else {
                assertEquals(0, counts[1] + counts[2], "level " + (grid + 1) + "'s wisps are lifted");
            }
        }
    }

    @Test
    void everyFlatCloudIsLiftedWhole() {
        for (int grid = 0; grid <= 1; grid++) {
            for (int seed = 0; seed < 3; seed++) {
                int[][] undersides = flatUndersides(LayeredField.skySeed(seed), grid, 5);
                int split = 0;
                int clouds = 0;
                int span = undersides.length;
                boolean[][] seen = new boolean[span][span];
                for (int z = 0; z < span; z++) {
                    for (int x = 0; x < span; x++) {
                        if (undersides[z][x] == NONE || seen[z][x]) {
                            continue;
                        }
                        clouds++;
                        // One cloud: the boxes joined to this one through their sides, all at one height.
                        int height = undersides[z][x];
                        boolean whole = true;
                        ArrayDeque<int[]> open = new ArrayDeque<>();
                        open.add(new int[] {x, z});
                        seen[z][x] = true;
                        while (!open.isEmpty()) {
                            int[] at = open.poll();
                            whole &= undersides[at[1]][at[0]] == height;
                            int[][] beside = {{at[0] + 1, at[1]}, {at[0] - 1, at[1]}, {at[0], at[1] + 1}, {at[0], at[1] - 1}};
                            for (int[] next : beside) {
                                if (next[0] >= 0 && next[1] >= 0 && next[0] < span && next[1] < span && !seen[next[1]][next[0]]
                                    && undersides[next[1]][next[0]] != NONE) {
                                    seen[next[1]][next[0]] = true;
                                    open.add(next);
                                }
                            }
                        }
                        split += whole ? 0 : 1;
                    }
                }
                assertTrue(clouds > 8, clouds + " clouds on level " + (grid + 1));
                assertEquals(0, split, "of " + clouds + " clouds on level " + (grid + 1) + ", seed " + seed);
            }
        }
    }

    @Test
    void theWaveIsTheSameEveryTime() {
        LayeredField first = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1, ROUNDED);
        LayeredField again = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 7, ROUNDED);
        for (int grid = 0; grid <= 1; grid++) {
            for (int shift = 0; shift <= LayeredChunks.WIDEST_SHIFT; shift++) {
                ChunkVoxels one = new ChunkVoxels();
                ChunkVoxels two = new ChunkVoxels();
                first.sample(new ChunkKey(grid, shift, 3, -2), one);
                again.sample(new ChunkKey(grid, shift, 3, -2), two);
                assertTrue(one.sameAs(two), "level " + (grid + 1) + " shift " + shift);
            }
            for (double x = -5_000.0; x < 5_000.0; x += 37.0) {
                LayeredField.Wave wave = first.wave(LayeredLevels.grid(grid), x, x * 0.3);
                assertEquals(wave, again.wave(LayeredLevels.grid(grid), x, x * 0.3));
                assertTrue(wave.steps() >= 0 && wave.steps() < LayeredField.WAVE_STEPS && wave.keep() >= 0.0);
            }
        }
    }

    /** The lowest step of each column's flat cloud over a square of near chunks, or {@link #NONE}; bodies left out. */
    private static int[][] flatUndersides(long seed, int grid, int chunks) {
        return columns(seed, grid, chunks, true);
    }

    /** The step over each column's highest box, 0 for none. */
    private static int[][] flatTops(long seed, int grid, int chunks) {
        return columns(seed, grid, chunks, false);
    }

    private static int[][] columns(long seed, int grid, int chunks, boolean undersides) {
        FairAmounts amounts = FairAmounts.of(ROUNDED, 4);
        FairAmounts flatOnly = new FairAmounts(amounts.flat(), amounts.lowFlat(), 0.0, 0.0);
        LayeredField field = new LayeredField(seed, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1, ROUNDED, flatOnly);
        int span = chunks * ChunkKey.CELLS;
        int[][] found = new int[span][span];
        for (int chunk = 0; chunk < chunks * chunks; chunk++) {
            ChunkVoxels voxels = new ChunkVoxels();
            field.sample(new ChunkKey(grid, 0, chunk % chunks, chunk / chunks), voxels);
            for (int z = 0; z < ChunkKey.CELLS; z++) {
                for (int x = 0; x < ChunkKey.CELLS; x++) {
                    int lowest = NONE;
                    int top = 0;
                    for (int step = 0; step < StepBits.STEPS; step++) {
                        if (voxels.solid(x, step, z)) {
                            lowest = lowest == NONE ? step : lowest;
                            top = step + 1;
                        }
                    }
                    found[(chunk / chunks) * ChunkKey.CELLS + z][(chunk % chunks) * ChunkKey.CELLS + x] = undersides ? lowest : top;
                }
            }
        }
        return found;
    }
}
