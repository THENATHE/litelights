package com.thenathe.litelights.render.feature.particles;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Falling leaves beside mods that tick particles on several threads at once (AsyncParticles' split
 * ticking, Particle Core's parallel ticking): each leaf gets its own steered move, and the tick's
 * allowance of extra leaves is never overspent.
 */
class FallingLeavesThreadsTest {
    private static final int THREADS = 8;

    @AfterEach
    void calm() {
        FallingLeaves.stop();
    }

    @Test
    void leavesSteeredAtOnceKeepTheirOwnMoves() throws Exception {
        FallingLeaves.blow(0.21f, -0.13f, 1.0f);
        int leaves = 64;
        double[][] expected = new double[leaves][];
        for (int leaf = 0; leaf < leaves; leaf++) {
            expected[leaf] = steerLeaf(leaf);
        }
        List<double[][]> answers = runAtOnce(() -> {
            double[][] mine = new double[leaves * 200][];
            for (int i = 0; i < mine.length; i++) {
                mine[i] = steerLeaf(i % leaves);
            }
            return mine;
        });
        for (double[][] mine : answers) {
            for (int i = 0; i < mine.length; i++) {
                assertArrayEquals(expected[i % leaves], mine[i], "leaf " + i % leaves);
            }
        }
    }

    @Test
    void theTicksExtraLeavesAreTakenOnceEach() throws Exception {
        FallingLeaves.blow(0.3f, 0.0f, 1.0f);
        List<Integer> taken = runAtOnce(() -> {
            int mine = 0;
            for (int i = 0; i < 1000; i++) {
                if (FallingLeaves.takeExtraLeaf()) {
                    mine++;
                }
            }
            return mine;
        });
        assertEquals(FallingLeaves.MOST_EXTRA_PER_TICK, taken.stream().mapToInt(Integer::intValue).sum());
    }

    @Test
    void stoppedLeavesFallAsVanillaMovesThem() {
        FallingLeaves.blow(0.3f, 0.0f, 1.0f);
        FallingLeaves.stop();
        assertFalse(FallingLeaves.steering());
        assertFalse(FallingLeaves.takeExtraLeaf());
        assertArrayEquals(new double[] {0.01, -0.04, 0.02}, FallingLeaves.steer(5.0, 7.0, 0.01, -0.04, 0.02, true, 100));
    }

    /** A leaf's move, different for every leaf: place, move, petal or not, and age all vary. */
    private static double[] steerLeaf(int leaf) {
        return FallingLeaves.steer(leaf * 3.7, leaf * -1.9, 0.001 * leaf, -0.03 - 0.0005 * leaf, -0.002 * leaf, leaf % 3 == 0, leaf % 40);
    }

    private static <T> List<T> runAtOnce(Callable<T> work) throws Exception {
        ExecutorService threads = Executors.newFixedThreadPool(THREADS);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<T>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(threads.submit(() -> {
                    start.await();
                    return work.call();
                }));
            }
            start.countDown();
            List<T> results = new ArrayList<>();
            for (Future<T> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            threads.shutdownNow();
        }
    }
}
