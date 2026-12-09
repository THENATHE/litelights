package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.ForkJoinPool;
import org.junit.jupiter.api.Test;

/**
 * Fewer fair-weather clouds toward the horizon (since 1.5.0): the chance a body is kept falls with its distance and
 * never rises, the bodies kept further out are a part of those kept nearer, it eases off as the camera climbs, storms
 * are left alone, and the far sky has fewer faces.
 */
class HorizonThinningTest {
    private static final long SEED = LayeredField.skySeed(42L);
    private static final FairClouds ROUNDED = FairClouds.ONE_FOUR_DEFAULTS;
    /** A camera on the ground under the overworld's clouds: 192 over 64. */
    private static final double ON_THE_GROUND = -128.0;

    @Test
    void theChanceFallsWithDistanceAndNeverRises() {
        HorizonThinning thinning = HorizonThinning.from(0.0, 0.0, ON_THE_GROUND);
        assertTrue(thinning.active());
        double before = 1.0;
        for (int distance = 0; distance <= 4_000; distance += 16) {
            double keep = thinning.keepBody(distance * 0.6, distance * 0.8);
            assertTrue(keep <= before + 1e-12, "rises at " + distance);
            assertTrue(keep > 0.0 && keep <= 1.0, keep + " at " + distance);
            before = keep;
        }
        assertEquals(1.0, thinning.keepBody(200.0, 0.0), "nothing thins near the camera");
        assertTrue(thinning.keepBody(2_000.0, 0.0) < 0.5, "far off, fewer than half are kept");
        for (int grid = 0; grid < LayeredLevels.MOST_LEVELS; grid++) {
            double flatBefore = 1.0;
            for (int distance = 0; distance <= 8_000; distance += 64) {
                double keep = thinning.keepFlat(grid, distance, 0.0);
                assertTrue(keep <= flatBefore + 1e-12 && keep > 0.0, "level " + (grid + 1) + " at " + distance);
                flatBefore = keep;
            }
        }
    }

    @Test
    void itEasesOffAsTheCameraClimbs() {
        double before = 0.0;
        for (double height = -400.0; height <= 0.0; height += 16.0) {
            double keep = HorizonThinning.from(0.0, 0.0, height).keepBody(1_500.0, 0.0);
            assertTrue(keep >= before - 1e-12, "thins more at " + height);
            before = keep;
        }
        assertSame(HorizonThinning.NONE, HorizonThinning.from(0.0, 0.0, -8.0), "among the clouds");
        assertSame(HorizonThinning.NONE, HorizonThinning.from(0.0, 0.0, 300.0), "over them");
        assertSame(HorizonThinning.NONE, HorizonThinning.from(0.0, 0.0, Double.NaN), "no camera height given");
        assertEquals(1.0, HorizonThinning.NONE.keepBody(1e6, 0.0));
    }

    @Test
    void theCameraIsSnappedSoTheThinningChangesSeldom() {
        assertEquals(HorizonThinning.from(10.0, 20.0, -130.0), HorizonThinning.from(60.0, -40.0, -125.0));
        assertTrue(!HorizonThinning.from(0.0, 0.0, -128.0).equals(HorizonThinning.from(300.0, 0.0, -128.0)));
    }

    @Test
    void theBodiesKeptFurtherOutAreAPartOfThoseKeptNearer() {
        FairAmounts amounts = FairAmounts.of(ROUNDED, 4);
        ClearPatches clear = ClearPatches.of(SEED, ROUNDED);
        LayeredWeather.Sample scratch = new LayeredWeather.Sample();
        LayeredBodies bodies = new LayeredBodies();
        // The same cells, a patch 11.5 km across, seen from its west edge and then from ever further west.
        int cells = 40 * 40;
        int kept = 0;
        int before = Integer.MAX_VALUE;
        boolean[] keptBefore = null;
        for (int away = 0; away <= 6; away++) {
            HorizonThinning thinning = HorizonThinning.from(-away * 1_024.0, 5_760.0, ON_THE_GROUND);
            boolean[] keptNow = new boolean[cells];
            int count = 0;
            for (int cell = 0; cell < cells; cell++) {
                LayeredBodies.Body body = bodies.get(SEED, false, cell % 40, cell / 40, LayeredWeather.CLEAR, 4, 1, scratch, ROUNDED,
                    amounts, clear, thinning);
                keptNow[cell] = body != null;
                count += keptNow[cell] ? 1 : 0;
                if (keptBefore != null && keptNow[cell]) {
                    assertTrue(keptBefore[cell], "cell " + cell + " comes back further out");
                }
            }
            assertTrue(count <= before);
            before = count;
            keptBefore = keptNow;
            kept = away == 0 ? count : kept;
        }
        assertTrue(before < kept * 0.5, kept + " near, " + before + " far");
    }

    @Test
    void stormsAreLeftAlone() {
        LayeredWeather storm = LayeredWeather.of(0.0f, 0.0f, List.of(new LayeredWeather.StormArea(5L, 3_000.0, 0.0, 0.0, 1_500.0, 1_500.0,
            0.6, 1.0, 1.0f, 1.0f, true, List.of())));
        FairAmounts amounts = FairAmounts.of(ROUNDED, 4);
        ClearPatches clear = ClearPatches.of(SEED, ROUNDED);
        LayeredWeather.Sample scratch = new LayeredWeather.Sample();
        LayeredBodies bodies = new LayeredBodies();
        HorizonThinning thinning = HorizonThinning.from(0.0, 0.0, ON_THE_GROUND);
        int domes = 0;
        for (int x = 4; x <= 10; x++) {
            for (int z = -3; z <= 3; z++) {
                LayeredBodies.Body thinned = bodies.get(SEED, true, x, z, storm, 4, 1, scratch, ROUNDED, amounts, clear, thinning);
                LayeredBodies.Body whole = bodies.get(SEED, true, x, z, storm, 4, 1, scratch, ROUNDED, amounts, clear, HorizonThinning.NONE);
                assertSame(whole, thinned, "storm cell " + x + ", " + z);
                domes += whole != null ? 1 : 0;
            }
        }
        assertTrue(domes > 10, domes + " domes");
        // The deck is left whole too: the field with thinning samples a storm's middle as it would without.
        LayeredField thinnedField = new LayeredField(SEED, 4, storm, new LayeredBodies(), 1, ROUNDED, thinning);
        LayeredField wholeField = new LayeredField(SEED, 4, storm, new LayeredBodies(), 1, ROUNDED, HorizonThinning.NONE);
        ChunkKey middle = new ChunkKey(0, 1, (int) Math.floor(3_000.0 / (8 * ChunkKey.CELLS * 2)), 0);
        ChunkVoxels thinnedVoxels = new ChunkVoxels();
        ChunkVoxels wholeVoxels = new ChunkVoxels();
        thinnedField.sample(middle, thinnedVoxels);
        wholeField.sample(middle, wholeVoxels);
        assertTrue(thinnedVoxels.sameAs(wholeVoxels), "the storm's middle thins");
    }

    @Test
    void theFarSkyHasFewerFacesAndTheNearSkyIsUnchanged() {
        LayeredBuild thinned;
        LayeredBuild whole;
        try (ForkJoinPool pool = new ForkJoinPool(2)) {
            thinned = new LayeredBuilder(pool).build(request(ON_THE_GROUND));
            whole = new LayeredBuilder(pool).build(request(Double.NaN));
            LayeredBuild again = new LayeredBuilder(pool).build(request(ON_THE_GROUND));
            assertEquals(thinned.faceCount(), again.faceCount(), "the same every time");
        }
        assertTrue(thinned.faceCount() < whole.faceCount() * 0.95, whole.faceCount() + " then " + thinned.faceCount() + " faces");
        // The chunks the thinning cannot reach, near the camera, are drawn as they were.
        HorizonThinning thinning = HorizonThinning.from(0.0, 0.0, ON_THE_GROUND);
        double bodyReach = LayeredBodies.fairFarthest(ROUNDED);
        int unreached = 0;
        for (LayeredBuild.Chunk chunk : thinned.chunks()) {
            ChunkKey key = chunk.key();
            if (!thinning.reaches(key.grid(), key.minX(), key.minZ(), key.minX() + key.widthBlocks(), key.minZ() + key.widthBlocks(),
                key.grid() == 0 ? bodyReach : 0.0)) {
                unreached++;
                assertEquals(faces(whole, key), chunk.faceCount(), "chunk " + key);
            }
        }
        assertTrue(unreached > 0);
    }

    private static int faces(LayeredBuild build, ChunkKey key) {
        for (LayeredBuild.Chunk chunk : build.chunks()) {
            if (chunk.key().equals(key)) {
                return chunk.faceCount();
            }
        }
        return -1;
    }

    private static LayeredBuilder.Request request(double cameraHeight) {
        return new LayeredBuilder.Request(SEED, 4, LayeredWeather.CLEAR, 0.0, 0.0, 2_048.0, 1, true, false, ROUNDED,
            LayeredChunks.DEFAULT_DETAIL, cameraHeight);
    }
}
