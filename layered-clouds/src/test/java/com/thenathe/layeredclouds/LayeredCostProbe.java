package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import org.junit.jupiter.api.Test;

/**
 * What a Layered build costs and how many faces it makes, printed when asked for
 * ({@code -Playeredclouds.probe=true}): the first build, a quiet one after it, and the same
 * under a thunderstorm, at the default reach on three workers; each time the median of a few tries.
 */
class LayeredCostProbe {
    @Test
    void costs() {
        assumeTrue(Boolean.getBoolean("layeredclouds.probe"));
        ForkJoinPool pool = new ForkJoinPool(3);
        for (int levels = 1; levels <= 4; levels += 3) {
            probe("clear, " + levels + " levels", pool, LayeredWeather.CLEAR, levels, FairClouds.AS_ONE_ZERO);
            probe("thunderstorm 2 km, " + levels + " levels", pool, LayeredFieldTest.storm(600.0, 400.0, 2_000.0, true), levels,
                FairClouds.AS_ONE_ZERO);
        }
        probe("clear, 4 levels, the defaults", pool, LayeredWeather.CLEAR, 4, FairClouds.DEFAULTS);
        probe("thunderstorm 2 km, 4 levels, the defaults", pool, LayeredFieldTest.storm(600.0, 400.0, 2_000.0, true), 4,
            FairClouds.DEFAULTS);
        FairClouds largest = FairClouds.DEFAULTS.withLargest(FairClouds.MOST_LARGEST).withVariation(FairClouds.MOST_VARIATION)
            .withDensity(FairClouds.MOST_DENSITY).withShareDensity(false);
        probe("clear, 4 levels, everything at its most", pool, LayeredWeather.CLEAR, 4, largest);
        probe("clear, 4 levels, 1.3.0's defaults", pool, LayeredWeather.CLEAR, 4, FairClouds.ONE_THREE_DEFAULTS);
        probe("thunderstorm 2 km, 4 levels, 1.3.0's defaults", pool, LayeredFieldTest.storm(600.0, 400.0, 2_000.0, true), 4,
            FairClouds.ONE_THREE_DEFAULTS);
        FairClouds oneThreeLargest = largest.withShapes(FairClouds.Shapes.ONE_THREE);
        probe("clear, 4 levels, everything at its most with 1.3.0's meaning, no clear patches", pool, LayeredWeather.CLEAR, 4,
            oneThreeLargest);
        probe("clear, 4 levels, every row at its most with 1.3.0's meaning", pool, LayeredWeather.CLEAR, 4,
            oneThreeLargest.withTall(FairClouds.MOST_TALL).withClearPatches(FairClouds.MOST_CLEAR_PATCHES));
        probe("clear, 4 levels, 1.4.0's defaults", pool, LayeredWeather.CLEAR, 4, FairClouds.ONE_FOUR_DEFAULTS);
        probe("thunderstorm 2 km, 4 levels, 1.4.0's defaults", pool, LayeredFieldTest.storm(600.0, 400.0, 2_000.0, true), 4,
            FairClouds.ONE_FOUR_DEFAULTS);
        probe("overcast, 4 levels, 1.4.0's defaults", pool, LayeredWeather.of(1.0f, 1.0f, List.of()), 4,
            FairClouds.ONE_FOUR_DEFAULTS);
        for (int detail : new int[] {LayeredChunks.LEAST_DETAIL, 200, LayeredChunks.MOST_DETAIL}) {
            probe("clear, 4 levels, 1.4.0's defaults, detail " + detail + " %", pool, LayeredWeather.CLEAR, 4, FairClouds.ONE_FOUR_DEFAULTS, detail);
        }
        probe("clear, 4 levels, every row at its most with 1.4.0's meaning", pool, LayeredWeather.CLEAR, 4,
            oneThreeLargest.withTall(FairClouds.MOST_TALL).withClearPatches(FairClouds.MOST_CLEAR_PATCHES).withShapes(FairClouds.Shapes.ONE_FOUR));
        pool.shutdown();
    }

    /** Each reading is the median of this many tries, each on a builder of its own, as the machine may be busy. */
    private static final int TRIES = 5;

    private static void probe(String name, ForkJoinPool pool, LayeredWeather weather, int levels, FairClouds fair) {
        probe(name, pool, weather, levels, fair, LayeredChunks.DEFAULT_DETAIL);
    }

    private static void probe(String name, ForkJoinPool pool, LayeredWeather weather, int levels, FairClouds fair, int detail) {
        long[] firstNanos = new long[TRIES];
        long[] secondNanos = new long[TRIES];
        LayeredBuilder builder = null;
        LayeredBuild first = null;
        LayeredBuild second = null;
        for (int trial = 0; trial < TRIES; trial++) {
            builder = new LayeredBuilder(pool);
            // Warm up on another place, so the JIT has compiled the field before timing.
            builder.build(new LayeredBuilder.Request(9L, levels, weather, 50_000.0, 0.0, 8_192.0, 0, true, true, fair, detail));
            long started = System.nanoTime();
            first = builder.build(new LayeredBuilder.Request(9L, levels, weather, 0.0, 0.0, 8_192.0, 1, true, true, fair, detail));
            firstNanos[trial] = System.nanoTime() - started;
            started = System.nanoTime();
            second = builder.build(new LayeredBuilder.Request(9L, levels, weather, 40.0, 0.0, 8_192.0, 2, false, true, fair, detail));
            secondNanos[trial] = System.nanoTime() - started;
        }
        Arrays.sort(firstNanos);
        Arrays.sort(secondNanos);
        int[] perGrid = new int[4];
        int[] chunks = new int[4];
        for (LayeredBuild.Chunk chunk : first.chunks()) {
            perGrid[chunk.key().grid()] += chunk.faceCount();
            chunks[chunk.key().grid()]++;
        }
        System.out.printf("%s: first build %.1f ms, %d faces (by grid %d, %d, %d, %d; chunks %d, %d, %d, %d); next %.1f ms, %d faces, "
                + "bodies kept %d (%.1f MB)%n", name, firstNanos[TRIES / 2] / 1e6, first.faceCount(), perGrid[0], perGrid[1], perGrid[2],
            perGrid[3], chunks[0], chunks[1], chunks[2], chunks[3], secondNanos[TRIES / 2] / 1e6, second.faceCount(), builder.bodiesKept(),
            builder.bodyBytes() / 1.0e6);
    }
}
