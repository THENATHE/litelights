package com.thenathe.litelights.render.feature.farterrain.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.registries.Registries;
import org.junit.jupiter.api.Test;

/** Without C2ME the game's structures take turns; the game's own features don't; waiting work never overlaps. */
class OneAtATimeTest {
    private static final long SEED = 20261125L;

    @Test
    void theGamesStructuresWaitAndItsFeaturesDont() {
        PredictionInputs inputs = VanillaGenerationData.get().inputsFor("minecraft:overworld", SEED).orElseThrow();
        inputs.access().lookupOrThrow(Registries.STRUCTURE).stream().forEach(structure -> assertTrue(OneAtATime.waits(structure)));
        inputs.access().lookupOrThrow(Registries.PLACED_FEATURE).stream().forEach(feature -> assertFalse(OneAtATime.waits(feature)));
    }

    @Test
    void waitingWorkNeverOverlaps() throws Exception {
        AtomicInteger inside = new AtomicInteger();
        AtomicInteger most = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService workers = Executors.newFixedThreadPool(4);
        try {
            Future<?>[] done = new Future<?>[4];
            for (int i = 0; i < done.length; i++) {
                done[i] = workers.submit(() -> {
                    start.await();
                    for (int round = 0; round < 200; round++) {
                        OneAtATime.run(true, () -> {
                            most.accumulateAndGet(inside.incrementAndGet(), Math::max);
                            Thread.onSpinWait();
                            inside.decrementAndGet();
                        });
                    }
                    return null;
                });
            }
            start.countDown();
            for (Future<?> future : done) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            workers.shutdownNow();
        }
        assertEquals(1, most.get());
    }
}
