package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Predicted land switched off and on (StoreCloser): the store being closed is written whole before
 * the next one on the same folder opens, so every tile and its revision is there afterwards, and
 * nothing stored has to be predicted again.
 */
class StoreCloserTest {
    private final TestLooks looks = new TestLooks();

    @Test
    void aStoreOpenedAfterAnotherClosesFindsEveryTileItWrote(@TempDir Path folder) throws Exception {
        FarStore first = new FarStore(folder);
        first.open();
        Map<Long, Long> written = new HashMap<>();
        for (int x = -20; x < 20; x++) {
            for (int z = -20; z < 20; z++) {
                long key = TileKey.of(0, x, z);
                written.put(key, first.write(key, TestLooks.flatLand(384, 60 + Math.floorMod(x + z, 9)), looks).revision());
            }
        }
        // As in 1.3.2's worst case: the old store is still being written when the new one is asked to open.
        StoreCloser closer = new StoreCloser();
        closer.then(() -> {
            try {
                Thread.sleep(200L);
                first.flush();
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        });
        assertTrue(closer.busy());
        FarStore second = new FarStore(folder);
        CompletableFuture<Void> opened = closer.done().thenRun(() -> {
            try {
                second.open();
            } catch (IOException failure) {
                throw new UncheckedIOException(failure);
            }
        });
        opened.get(10, TimeUnit.SECONDS);
        assertFalse(closer.busy());

        assertEquals(written.size(), second.tileCount(), "no tile lost");
        for (Map.Entry<Long, Long> tile : written.entrySet()) {
            TileMeta meta = second.meta(tile.getKey());
            assertNotNull(meta, "tile " + TileKey.describe(tile.getKey()) + " still stored");
            assertEquals(tile.getValue(), meta.revision(), "and as it was written, not written again");
            assertNotNull(second.read(tile.getKey()));
        }
        assertTrue(closer.finish(5));
    }

    @Test
    void storedTilesAreNeverPlannedAgain() {
        // Every tile a fill at 4 km, Medium, makes, stored; a later plan from anywhere near wants none of them.
        it.unimi.dsi.fastutil.longs.LongOpenHashSet stored = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        for (int round = 0; round < 3000; round++) {
            FillPlan.Result plan = FillPlan.plan(stored::contains, 150.0, -100.0, 4096.0f, 4096.0f, 256.0f, 256.0f, 320.0);
            if (plan.tasks().isEmpty()) {
                break;
            }
            for (FillPlan.Task task : plan.tasks().subList(0, Math.min(4, plan.tasks().size()))) {
                assertPlannedOnlyWhereMissing(task, stored);
                if (task.children()) {
                    for (int quadrant = 0; quadrant < 4; quadrant++) {
                        stored.add(TileKey.child(task.key(), quadrant));
                    }
                } else {
                    stored.add(task.key());
                }
            }
        }
        for (double[] camera : new double[][] {{150.0, -100.0}, {400.0, 300.0}, {-900.0, 0.0}}) {
            FillPlan.Result again = FillPlan.plan(stored::contains, camera[0], camera[1], 4096.0f, 4096.0f, 256.0f, 256.0f, 320.0);
            for (FillPlan.Task task : again.tasks()) {
                assertPlannedOnlyWhereMissing(task, stored);
            }
        }
    }

    private static void assertPlannedOnlyWhereMissing(FillPlan.Task task, it.unimi.dsi.fastutil.longs.LongSet stored) {
        if (!task.children()) {
            assertFalse(stored.contains(task.key()), "a stored tile planned again: " + TileKey.describe(task.key()));
            return;
        }
        boolean anyMissing = false;
        for (int quadrant = 0; quadrant < 4; quadrant++) {
            anyMissing |= !stored.contains(TileKey.child(task.key(), quadrant));
        }
        assertTrue(anyMissing, "children planned again that are all stored: " + TileKey.describe(task.key()));
    }
}
