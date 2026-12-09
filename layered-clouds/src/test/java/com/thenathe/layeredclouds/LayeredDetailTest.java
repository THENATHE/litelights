package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.ForkJoinPool;
import org.junit.jupiter.api.Test;

/**
 * The detail (since 1.4.0): how far the full-size boxes reach before they widen with the distance. 100 % chooses exactly
 * the chunks every earlier version chose; more keeps full-size boxes further out, less widens them sooner; either way
 * the reach is the same, and a change fades rather than starting afresh.
 */
class LayeredDetailTest {
    private static final double REACH = 8_192.0;

    @Test
    void oneHundredPercentIsWhatEarlierVersionsChose() {
        for (int grid = 0; grid < LayeredLevels.MOST_LEVELS; grid++) {
            assertEquals(keys(LayeredChunks.select(grid, 300.0, -200.0, REACH)),
                keys(LayeredChunks.select(grid, 300.0, -200.0, REACH, LayeredChunks.DEFAULT_DETAIL)));
        }
        LayeredBuilder.Request old = new LayeredBuilder.Request(1L, 4, LayeredWeather.CLEAR, 0.0, 0.0, REACH, 1, true, false,
            FairClouds.ONE_THREE_DEFAULTS);
        assertEquals(LayeredChunks.DEFAULT_DETAIL, old.detail());
    }

    @Test
    void moreDetailKeepsFullSizeBoxesFurtherOutOverTheSameReach() {
        int fewest = fineDistance(LayeredChunks.LEAST_DETAIL);
        int usual = fineDistance(LayeredChunks.DEFAULT_DETAIL);
        int most = fineDistance(LayeredChunks.MOST_DETAIL);
        assertTrue(fewest < usual && usual < most, fewest + ", " + usual + ", " + most);
        assertEquals(LayeredChunks.FINE_CELLS * LayeredLevels.grid(0).cell(), usual, ChunkKey.CELLS * LayeredLevels.grid(0).cell());
        assertEquals(farthest(LayeredChunks.LEAST_DETAIL), farthest(LayeredChunks.MOST_DETAIL), ChunkKey.CELLS * 16.0 * 8.0,
            "the reach is the same");
        // Out of range, the nearest allowed.
        assertEquals(keys(LayeredChunks.select(0, 0.0, 0.0, REACH, LayeredChunks.MOST_DETAIL)), keys(LayeredChunks.select(0, 0.0, 0.0, REACH, 10_000)));
    }

    @Test
    void aChangeOfDetailFadesRatherThanStartingAfresh() {
        LayeredBuilder builder = new LayeredBuilder(ForkJoinPool.commonPool());
        builder.build(new LayeredBuilder.Request(3L, 4, LayeredWeather.CLEAR, 0.0, 0.0, 2_000.0, 1, true, false, FairClouds.ONE_FOUR_DEFAULTS,
            LayeredChunks.DEFAULT_DETAIL));
        LayeredBuild finer = builder.build(new LayeredBuilder.Request(3L, 4, LayeredWeather.CLEAR, 0.0, 0.0, 2_000.0, 2, false, false,
            FairClouds.ONE_FOUR_DEFAULTS, LayeredChunks.MOST_DETAIL));
        assertTrue(finer.changed());
        int appearing = 0;
        int going = 0;
        for (int face = 0; face < finer.faceCount(); face++) {
            int change = LayeredFaces.change(finer.faces()[face * 2 + 1]);
            appearing += change == LayeredFaces.APPEARING ? 1 : 0;
            going += change == LayeredFaces.GOING ? 1 : 0;
        }
        assertTrue(appearing > 0 && going > 0, appearing + " appearing, " + going + " going");
        // The chunks that went are drawn going over one more build, then the sky is quiet.
        builder.build(new LayeredBuilder.Request(3L, 4, LayeredWeather.CLEAR, 0.0, 0.0, 2_000.0, 3, false, false,
            FairClouds.ONE_FOUR_DEFAULTS, LayeredChunks.MOST_DETAIL));
        LayeredBuild same = builder.build(new LayeredBuilder.Request(3L, 4, LayeredWeather.CLEAR, 0.0, 0.0, 2_000.0, 4, false, false,
            FairClouds.ONE_FOUR_DEFAULTS, LayeredChunks.MOST_DETAIL));
        assertFalse(same.changed());
    }

    /** How far from the camera the low grid's full-size boxes reach, in blocks: the nearest chunk of wider boxes. */
    private static int fineDistance(int detail) {
        double nearest = Double.MAX_VALUE;
        for (LayeredChunks.Chosen chosen : LayeredChunks.select(0, 0.0, 0.0, REACH, detail)) {
            if (chosen.key().shift() > 0) {
                nearest = Math.min(nearest, LayeredChunks.distanceTo(chosen.key(), 0.0, 0.0));
            }
        }
        return (int) nearest;
    }

    private static double farthest(int detail) {
        double farthest = 0.0;
        for (LayeredChunks.Chosen chosen : LayeredChunks.select(0, 0.0, 0.0, REACH, detail)) {
            farthest = Math.max(farthest, LayeredChunks.distanceTo(chosen.key(), 0.0, 0.0));
        }
        return farthest;
    }

    private static List<ChunkKey> keys(List<LayeredChunks.Chosen> chosen) {
        return chosen.stream().map(LayeredChunks.Chosen::key).sorted((a, b) -> a.toString().compareTo(b.toString())).toList();
    }
}
