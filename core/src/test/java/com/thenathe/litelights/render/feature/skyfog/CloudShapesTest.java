package com.thenathe.litelights.render.feature.skyfog;

import java.util.ArrayDeque;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CloudShapesTest {
    private static final int SIZE = 256;
    private static final CloudShapes.CoverMap CUMULUS = CloudShapes.cumulus(SIZE);
    private static final CloudShapes.CoverMap ALTOCUMULUS = CloudShapes.altocumulus(SIZE);
    private static final int OPEN_SIDES = CloudShapes.NORTH_OPEN | CloudShapes.EAST_OPEN | CloudShapes.SOUTH_OPEN | CloudShapes.WEST_OPEN;

    @Test
    void mapsAreTheSameEveryTime() {
        CloudShapes.CoverMap again = CloudShapes.cumulus(SIZE);
        for (int step = 0; step <= CloudShapes.COVER_STEPS; step += 6) {
            assertArrayEquals(CUMULUS.cells(step), again.cells(step));
        }
        assertArrayEquals(ALTOCUMULUS.cells(0), CloudShapes.altocumulus(SIZE).cells(0));
        assertSame(CUMULUS.cells(5), CUMULUS.cells(5), "a step is worked out once");
    }

    @Test
    void fairWeatherCoversWhatVanillasMapDoes() {
        assertEquals(CloudShapes.CUMULUS_FAIR, coverage(CUMULUS.cells(0)), 0.02);
        assertEquals(CloudShapes.ALTOCUMULUS_FAIR, coverage(ALTOCUMULUS.cells(0)), 0.02);
    }

    @Test
    void theCoverRisesStepByStepToTheWholeSkyInAStorm() {
        double previous = 0.0;
        for (int step = 0; step <= CloudShapes.COVER_STEPS; step++) {
            double cover = coverage(CUMULUS.cells(step));
            assertTrue(cover >= previous, "step " + step + " covers less than the one before");
            assertTrue(cover - previous < 0.06 || step == 0, "step " + step + " jumps by " + (cover - previous));
            previous = cover;
        }
        assertEquals(1.0, coverage(CUMULUS.cells(CloudShapes.COVER_STEPS)), 1.0e-9, "a storm's low layer is the whole sky");
        assertEquals(CloudShapes.ALTOCUMULUS_STORM, coverage(ALTOCUMULUS.cells(CloudShapes.COVER_STEPS)), 0.02);
    }

    @Test
    void cloudAlreadyThereStaysAsTheWeatherClosesIn() {
        for (int step = 0; step < CloudShapes.COVER_STEPS; step++) {
            byte[] before = CUMULUS.cells(step);
            byte[] after = CUMULUS.cells(step + 1);
            int lost = 0;
            int had = 0;
            for (int i = 0; i < before.length; i++) {
                if ((before[i] & CloudShapes.FILLED) != 0) {
                    had++;
                    lost += (after[i] & CloudShapes.FILLED) == 0 ? 1 : 0;
                }
            }
            assertTrue(lost < had * 0.005, "step " + (step + 1) + " lost " + lost + " of " + had + " cells");
        }
    }

    @Test
    void noSpecksOrPinholesAtAnyCover() {
        for (CloudShapes.CoverMap map : new CloudShapes.CoverMap[] {CUMULUS, ALTOCUMULUS}) {
            for (int step = 0; step <= CloudShapes.COVER_STEPS; step++) {
                byte[] cells = map.cells(step);
                for (int z = 0; z < SIZE; z++) {
                    for (int x = 0; x < SIZE; x++) {
                        byte flags = cells[x + z * SIZE];
                        if ((flags & CloudShapes.FILLED) != 0) {
                            assertTrue((flags & OPEN_SIDES) != OPEN_SIDES, "a lone cell at " + x + ", " + z + ", step " + step);
                        } else {
                            int around = count(cells, x + 1, z) + count(cells, x - 1, z) + count(cells, x, z + 1) + count(cells, x, z - 1);
                            assertTrue(around < 3, "a pinhole at " + x + ", " + z + ", step " + step);
                        }
                    }
                }
            }
        }
    }

    @Test
    void fairWeatherCloudComesInVanillaLikeClumps() {
        int[] sizes = clumpSizes(CUMULUS.cells(0));
        long cells = 0;
        long inSmall = 0;
        for (int size : sizes) {
            cells += size;
            inSmall += size < 4 ? size : 0;
        }
        double mean = cells / (double) sizes.length;
        // Vanilla's own map's clumps average about 30 cells of 12 blocks; these are 10 blocks.
        assertTrue(mean > 40.0, "clumps of " + mean + " cells on average");
        assertTrue(inSmall < cells * 0.01, inSmall + " of " + cells + " cells in specks under four cells");
    }

    @Test
    void openFlagsMatchNeighboursAcrossTheWrap() {
        for (int step : new int[] {0, CloudShapes.COVER_STEPS / 2}) {
            byte[] cells = CUMULUS.cells(step);
            for (int z = 0; z < SIZE; z++) {
                for (int x = 0; x < SIZE; x++) {
                    byte flags = cells[x + z * SIZE];
                    if ((flags & CloudShapes.FILLED) == 0) {
                        continue;
                    }
                    assertEquals(count(cells, x, z - 1) == 0, (flags & CloudShapes.NORTH_OPEN) != 0);
                    assertEquals(count(cells, x + 1, z) == 0, (flags & CloudShapes.EAST_OPEN) != 0);
                    assertEquals(count(cells, x, z + 1) == 0, (flags & CloudShapes.SOUTH_OPEN) != 0);
                    assertEquals(count(cells, x - 1, z) == 0, (flags & CloudShapes.WEST_OPEN) != 0);
                }
            }
        }
    }

    @Test
    void theRenderThreadGetsTheNearestStepWhileItsOwnIsWorkedOut() throws InterruptedException {
        CloudShapes.CoverMap map = CloudShapes.cumulus(SIZE);
        byte[] first = map.cellsSoon(4);
        assertSame(map.cells(4), first, "the very first ask waits for its step");
        byte[] meanwhile = map.cellsSoon(20);
        assertTrue(meanwhile == map.cells(4) || meanwhile == map.cells(20), "the nearest step there is, or its own");
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (map.cellsSoon(20) != map.cells(20) && System.nanoTime() < deadline) {
            Thread.sleep(5);
        }
        assertSame(map.cells(20), map.cellsSoon(20), "the step asked for, once worked out");
    }

    @Test
    void theWeatherPicksItsStep() {
        assertEquals(0, CloudShapes.CoverMap.step(0.0f));
        assertEquals(0, CloudShapes.CoverMap.step(-1.0f));
        assertEquals(CloudShapes.COVER_STEPS, CloudShapes.CoverMap.step(1.0f));
        assertEquals(CloudShapes.COVER_STEPS, CloudShapes.CoverMap.step(3.0f));
        assertEquals(CloudShapes.COVER_STEPS / 2, CloudShapes.CoverMap.step(0.5f));
    }

    @Test
    void filledRepeatsTheMapEverywhere() {
        byte[] cells = CUMULUS.cells(3);
        for (int i = 0; i < 200; i++) {
            int x = i * 37 - 4000;
            int z = 2500 - i * 53;
            assertEquals(count(cells, x, z) == 1, CUMULUS.filled(3, x, z));
        }
    }

    @Test
    void noiseRepeatsAcrossTheMap() {
        for (int i = 0; i < 50; i++) {
            float x = i * 3.7f;
            float z = i * 1.3f;
            assertEquals(CloudShapes.periodicNoise(x, z, SIZE, 16, 16, 7L), CloudShapes.periodicNoise(x + SIZE, z - SIZE, SIZE, 16, 16, 7L), 1.0e-5f);
        }
    }

    private static int count(byte[] cells, int x, int z) {
        return (cells[Math.floorMod(x, SIZE) + Math.floorMod(z, SIZE) * SIZE] & CloudShapes.FILLED) != 0 ? 1 : 0;
    }

    private static double coverage(byte[] cells) {
        int filled = 0;
        for (byte cell : cells) {
            filled += (cell & CloudShapes.FILLED) != 0 ? 1 : 0;
        }
        return filled / (double) cells.length;
    }

    /** The sizes of the map's clumps, cells joined side to side across the wrap. */
    private static int[] clumpSizes(byte[] cells) {
        boolean[] seen = new boolean[cells.length];
        int[] sizes = new int[cells.length];
        int clumps = 0;
        ArrayDeque<Integer> open = new ArrayDeque<>();
        for (int start = 0; start < cells.length; start++) {
            if (seen[start] || (cells[start] & CloudShapes.FILLED) == 0) {
                continue;
            }
            int size = 0;
            seen[start] = true;
            open.add(start);
            while (!open.isEmpty()) {
                int at = open.poll();
                size++;
                int x = at % SIZE;
                int z = at / SIZE;
                int[] neighbours = {
                    Math.floorMod(x + 1, SIZE) + z * SIZE, Math.floorMod(x - 1, SIZE) + z * SIZE,
                    x + Math.floorMod(z + 1, SIZE) * SIZE, x + Math.floorMod(z - 1, SIZE) * SIZE
                };
                for (int next : neighbours) {
                    if (!seen[next] && (cells[next] & CloudShapes.FILLED) != 0) {
                        seen[next] = true;
                        open.add(next);
                    }
                }
            }
            sizes[clumps++] = size;
        }
        return Arrays.copyOf(sizes, clumps);
    }
}
