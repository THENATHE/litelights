package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The Layered clouds' field: one piece per body, the same sky every time, and each level where it belongs. */
class LayeredFieldTest {
    private static final long SEED = 0x1A7E2EDL;

    @Test
    void everyBodyIsOneConnectedPiece() {
        int tall = 0;
        int widerAbove = 0;
        for (int i = 0; i < 600; i++) {
            float lift = (i % 4) / 3.0f;
            int levels = 1 + i % 4;
            LayeredBodies.Body body = LayeredBodies.make(LayeredNoise.hash(SEED, i), i % 3 == 0, (i % 17) * 100.0, (i / 17) * 100.0,
                lift, lift, levels);
            assertNotNull(body);
            assertEquals(1, components(body.low(), body.high(), body.width(), body.depth()), "body " + i + " falls apart");
            int top = 0;
            for (int index = 0; index < body.low().length; index++) {
                top = Math.max(top, StepBits.highest(body.low()[index], body.high()[index]) + 1);
            }
            int highest = i % 3 == 0 ? LayeredLevels.stormTopSteps(levels) : LayeredLevels.topSteps(levels);
            assertTrue(top <= highest, "body " + i + " reaches over its levels' top");
            if (top > LayeredLevels.LOW_LEVEL_STEPS) {
                tall++;
            }
            if (widerHigherUp(body)) {
                widerAbove++;
            }
        }
        // Tall bodies are a share of the sky, and some step out wider over a narrower tier.
        assertTrue(tall > 60, "tall bodies: " + tall);
        assertTrue(widerAbove > 20, "bodies wider higher up: " + widerAbove);
    }

    @Test
    void theLowGridHasNoFloatingCloud() {
        // Sampled over a square wide enough that every body over the middle chunk lies wholly inside it.
        LayeredField field = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1);
        assertEverythingRestsOnTheFloor(field, 0, 0);
        LayeredField stormy = new LayeredField(SEED, 4, storm(0.0, 0.0, 900.0, true), new LayeredBodies(), 1);
        assertEverythingRestsOnTheFloor(stormy, 0, 0);
    }

    @Test
    void theSameSkyEveryTime() {
        LayeredWeather weather = storm(400.0, -300.0, 700.0, false);
        for (int grid = 0; grid < LayeredLevels.GRIDS.size(); grid++) {
            for (int shift = 0; shift <= LayeredChunks.WIDEST_SHIFT; shift += 2) {
                ChunkKey key = new ChunkKey(grid, shift, shift - 1, 1 - shift);
                ChunkVoxels first = new ChunkVoxels();
                ChunkVoxels second = new ChunkVoxels();
                new LayeredField(SEED, 4, weather, new LayeredBodies(), 1).sample(key, first);
                new LayeredField(SEED, 4, weather, new LayeredBodies(), 7).sample(key, second);
                assertTrue(first.sameAs(second), "chunk " + key + " differs between two fields");
            }
        }
    }

    @Test
    void neighbouringChunksAgreeOnTheirBorder() {
        LayeredField field = new LayeredField(SEED, 4, storm(0.0, 0.0, 600.0, true), new LayeredBodies(), 1);
        ChunkVoxels left = new ChunkVoxels();
        ChunkVoxels right = new ChunkVoxels();
        field.sample(new ChunkKey(0, 0, 0, 0), left);
        field.sample(new ChunkKey(0, 0, 1, 0), right);
        for (int z = 0; z < ChunkKey.CELLS; z++) {
            int apron = ChunkVoxels.index(ChunkKey.CELLS, z);
            int first = ChunkVoxels.index(0, z);
            assertEquals(right.low[first], left.low[apron]);
            assertEquals(right.high[first], left.high[apron]);
        }
    }

    @Test
    void eachLevelStaysInItsSlab() {
        LayeredField field = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1);
        for (int grid = 1; grid < LayeredLevels.GRIDS.size(); grid++) {
            int steps = LayeredLevels.grid(grid).steps();
            boolean any = false;
            for (int chunk = 0; chunk < 16; chunk++) {
                ChunkVoxels voxels = new ChunkVoxels();
                field.sample(new ChunkKey(grid, 0, chunk % 4, chunk / 4), voxels);
                for (int index = 0; index < voxels.low.length; index++) {
                    assertEquals(0L, voxels.high[index]);
                    assertEquals(0L, voxels.low[index] & ~((1L << steps) - 1L), "grid " + grid + " over its slab");
                    any |= voxels.low[index] != 0L;
                }
            }
            assertTrue(any, "grid " + grid + " has no cloud at all");
        }
        // With one level shown, nothing goes over the low level but a storm's bodies, which stand at most half as high again.
        LayeredField one = new LayeredField(SEED, 1, storm(0.0, 0.0, 900.0, true), new LayeredBodies(), 1);
        ChunkVoxels voxels = new ChunkVoxels();
        one.sample(new ChunkKey(0, 0, 0, 0), voxels);
        for (int index = 0; index < voxels.low.length; index++) {
            assertTrue(StepBits.highest(voxels.low[index], voxels.high[index]) < LayeredLevels.stormTopSteps(1));
        }
        LayeredField clearOne = new LayeredField(SEED, 1, LayeredWeather.CLEAR, new LayeredBodies(), 1);
        clearOne.sample(new ChunkKey(0, 0, 0, 0), voxels);
        for (int index = 0; index < voxels.low.length; index++) {
            assertTrue(StepBits.highest(voxels.low[index], voxels.high[index]) < LayeredLevels.topSteps(1));
        }
    }

    @Test
    void fairWeatherCoversAShareOfTheSky() {
        LayeredField field = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1);
        int columns = 0;
        int clouded = 0;
        for (int chunk = 0; chunk < 36; chunk++) {
            ChunkVoxels voxels = new ChunkVoxels();
            field.sample(new ChunkKey(0, 0, chunk % 6 - 3, chunk / 6 - 3), voxels);
            for (int z = 0; z < ChunkKey.CELLS; z++) {
                for (int x = 0; x < ChunkKey.CELLS; x++) {
                    columns++;
                    clouded += voxels.anyIn(x, z) ? 1 : 0;
                }
            }
        }
        double cover = clouded / (double) columns;
        assertTrue(cover > 0.08 && cover < 0.45, "low level cover " + cover);
    }

    @Test
    void aStormIsADeckWithTallCloudOverIt() {
        LayeredField field = new LayeredField(SEED, 4, storm(0.0, 0.0, 1_200.0, true), new LayeredBodies(), 1);
        ChunkVoxels middle = new ChunkVoxels();
        field.sample(new ChunkKey(0, 0, 0, 0), middle);
        int decked = 0;
        int tallest = 0;
        for (int z = 0; z < ChunkKey.CELLS; z++) {
            for (int x = 0; x < ChunkKey.CELLS; x++) {
                decked += middle.solid(x, 2, z) ? 1 : 0;
                int index = ChunkVoxels.index(x, z);
                tallest = Math.max(tallest, StepBits.highest(middle.low[index], middle.high[index]) + 1);
                assertTrue(middle.storm(x, z) > 0 || !middle.anyIn(x, z), "cloud under a storm isn't dark");
            }
        }
        assertTrue(decked > ChunkKey.CELLS * ChunkKey.CELLS * 0.85, "deck covers " + decked);
        assertTrue(tallest > LayeredLevels.topSteps(2), "the storm's tallest cloud reaches step " + tallest);

        // Far outside it, no deck.
        ChunkVoxels outside = new ChunkVoxels();
        field.sample(new ChunkKey(0, 0, 40, 40), outside);
        LayeredField clear = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1);
        ChunkVoxels clearOutside = new ChunkVoxels();
        clear.sample(new ChunkKey(0, 0, 40, 40), clearOutside);
        assertTrue(outside.sameAs(clearOutside), "a storm 10 km off changed the sky here");
    }

    @Test
    void aStormsDeckTakesItsLobedOutline() {
        // A heart and one lobe reaching out past the ellipse along the long axis: deck in the lobe, none the other way.
        List<LayeredWeather.Lobe> lobes = List.of(new LayeredWeather.Lobe(0.0, 0.0, 1.0), new LayeredWeather.Lobe(1.0, 0.0, 0.5));
        LayeredWeather lobed = LayeredWeather.of(0.0f, 0.0f, List.of(new LayeredWeather.StormArea(9L, 0.0, 0.0, 0.0, 800.0, 800.0,
            0.8, 1.12, 1.0f, 0.6f, false, lobes)));
        LayeredWeather.Sample sample = new LayeredWeather.Sample();
        lobed.sample(1_000.0, 0.0, sample);
        assertTrue(sample.deck > 0.9f, "in the lobe, 1.25 radii out: " + sample.deck);
        lobed.sample(1_150.0, 0.0, sample);
        assertTrue(sample.deck > 0.0f, "still in the lobe, 1.44 radii out: " + sample.deck);
        lobed.sample(-1_150.0, 0.0, sample);
        assertEquals(0.0f, sample.deck, "no lobe the other way");
        assertTrue(lobed.touches(1_400.0, -10.0, 1_410.0, 10.0), "the lobe's reach counts");
        // Without lobes, the same storm is its ellipse.
        LayeredWeather plain = LayeredWeather.of(0.0f, 0.0f, List.of(new LayeredWeather.StormArea(9L, 0.0, 0.0, 0.0, 800.0, 800.0,
            0.8, 1.12, 1.0f, 0.6f, false, List.of())));
        plain.sample(1_150.0, 0.0, sample);
        assertEquals(0.0f, sample.deck);
    }

    @Test
    void vanillaRainClosesTheDeckOverTheWholeSky() {
        // The overcast as vanilla's rain closes in: none, half way, whole.
        LayeredWeather dry = LayeredWeather.of(0.0f, 0.6f, List.of());
        LayeredWeather half = LayeredWeather.of(0.5f, 0.6f, List.of());
        LayeredWeather wet = LayeredWeather.of(1.0f, 0.6f, List.of());
        double dryCover = floorCover(dry);
        double halfCover = floorCover(half);
        double wetCover = floorCover(wet);
        assertTrue(dryCover < halfCover && halfCover < wetCover, dryCover + " " + halfCover + " " + wetCover);
        assertTrue(wetCover > 0.9, "full rain covers " + wetCover);
    }

    @Test
    void stepBitsCount() {
        long low = StepBits.lowRange(3, 70);
        long high = StepBits.highRange(3, 70);
        assertEquals(67, Long.bitCount(low) + Long.bitCount(high));
        assertEquals(69, StepBits.highest(low, high));
        assertEquals(70, StepBits.lowestRunTop(low, high));
        assertEquals(10, StepBits.countFrom(low, high, 60));
        assertEquals(0, StepBits.countFrom(low, high, 128));
        assertFalse(StepBits.has(low, high, 2));
        assertArrayEquals(new long[] {0L, 0L}, new long[] {StepBits.lowRange(5, 5), StepBits.highRange(5, 5)});
    }

    private static double floorCover(LayeredWeather weather) {
        LayeredField field = new LayeredField(SEED, 4, weather, new LayeredBodies(), 1);
        int columns = 0;
        int clouded = 0;
        for (int chunk = 0; chunk < 16; chunk++) {
            ChunkVoxels voxels = new ChunkVoxels();
            field.sample(new ChunkKey(0, 1, chunk % 4 - 2, chunk / 4 - 2), voxels);
            for (int z = 0; z < ChunkKey.CELLS; z++) {
                for (int x = 0; x < ChunkKey.CELLS; x++) {
                    columns++;
                    // The deck's underside is stepped up to two steps over the floor.
                    clouded += voxels.solid(x, 2, z) ? 1 : 0;
                }
            }
        }
        return clouded / (double) columns;
    }

    /**
     * One storm, full grown, of a radius at a place of cloud space: a deck (a weather mod's storm, its rain core
     * 0.8 of its size) and, for a thunderstorm, a thunderstorm 0.85 of its size over it.
     */
    static LayeredWeather storm(double x, double z, double radius, boolean thunder) {
        double stretch = Math.sqrt(1.3f);
        List<LayeredWeather.StormArea> storms = new java.util.ArrayList<>();
        storms.add(new LayeredWeather.StormArea(77L, x, z, 0.4f, radius * stretch, radius / stretch, 0.8f, 1.12, 1.0f, 0.8f,
            false, List.of()));
        if (thunder) {
            storms.add(new LayeredWeather.StormArea(78L, x, z, 0.4f, radius * 0.85 * stretch, radius * 0.85 / stretch, 0.6f, 1.12,
                1.0f, 0.9f, true, List.of()));
        }
        return LayeredWeather.of(0.0f, 0.0f, storms);
    }

    /** Samples a square of low-grid chunks round one and checks every box over the middle one is joined to a box on the floor. */
    private static void assertEverythingRestsOnTheFloor(LayeredField field, int chunkX, int chunkZ) {
        int around = 2;
        int chunks = around * 2 + 1;
        int width = chunks * ChunkKey.CELLS;
        long[] low = new long[width * width];
        long[] high = new long[width * width];
        for (int cz = 0; cz < chunks; cz++) {
            for (int cx = 0; cx < chunks; cx++) {
                ChunkVoxels voxels = new ChunkVoxels();
                field.sample(new ChunkKey(0, 0, chunkX - around + cx, chunkZ - around + cz), voxels);
                for (int z = 0; z < ChunkKey.CELLS; z++) {
                    for (int x = 0; x < ChunkKey.CELLS; x++) {
                        int index = ChunkVoxels.index(x, z);
                        int to = (cx * ChunkKey.CELLS + x) + (cz * ChunkKey.CELLS + z) * width;
                        low[to] = voxels.low[index];
                        high[to] = voxels.high[index];
                    }
                }
            }
        }
        boolean[] reached = new boolean[width * width * StepBits.STEPS];
        ArrayDeque<int[]> open = new ArrayDeque<>();
        // The floor and a deck's stepped underside, at most two steps over it.
        for (int index = 0; index < low.length; index++) {
            for (int step = 0; step <= 2; step++) {
                if ((low[index] >>> step & 1L) != 0L) {
                    reached[index * StepBits.STEPS + step] = true;
                    open.add(new int[] {index % width, index / width, step});
                }
            }
        }
        flood(low, high, width, width, reached, open);
        int middleFrom = around * ChunkKey.CELLS;
        int checked = 0;
        for (int z = middleFrom; z < middleFrom + ChunkKey.CELLS; z++) {
            for (int x = middleFrom; x < middleFrom + ChunkKey.CELLS; x++) {
                int index = x + z * width;
                for (int step = 0; step < StepBits.STEPS; step++) {
                    if (StepBits.has(low[index], high[index], step)) {
                        checked++;
                        assertTrue(reached[index * StepBits.STEPS + step], "a box floats at " + x + ", " + step + ", " + z);
                    }
                }
            }
        }
        assertTrue(checked > 0, "nothing to check");
    }

    /** How many separate pieces a body is in, joined through faces. */
    static int pieces(LayeredBodies.Body body) {
        return components(body.low(), body.high(), body.width(), body.depth());
    }

    private static int components(long[] low, long[] high, int width, int depth) {
        boolean[] reached = new boolean[width * depth * StepBits.STEPS];
        int count = 0;
        for (int index = 0; index < low.length; index++) {
            for (int step = 0; step < StepBits.STEPS; step++) {
                if (StepBits.has(low[index], high[index], step) && !reached[index * StepBits.STEPS + step]) {
                    count++;
                    reached[index * StepBits.STEPS + step] = true;
                    ArrayDeque<int[]> open = new ArrayDeque<>();
                    open.add(new int[] {index % width, index / width, step});
                    flood(low, high, width, depth, reached, open);
                }
            }
        }
        return count;
    }

    private static void flood(long[] low, long[] high, int width, int depth, boolean[] reached, ArrayDeque<int[]> open) {
        int[][] moves = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!open.isEmpty()) {
            int[] at = open.poll();
            for (int[] move : moves) {
                int x = at[0] + move[0];
                int z = at[1] + move[1];
                int step = at[2] + move[2];
                if (x < 0 || z < 0 || x >= width || z >= depth || step < 0 || step >= StepBits.STEPS) {
                    continue;
                }
                int index = x + z * width;
                int slot = index * StepBits.STEPS + step;
                if (!reached[slot] && StepBits.has(low[index], high[index], step)) {
                    reached[slot] = true;
                    open.add(new int[] {x, z, step});
                }
            }
        }
    }

    /** Whether some tier covers more columns than the one under it. */
    private static boolean widerHigherUp(LayeredBodies.Body body) {
        int last = -1;
        for (int step = 0; step < StepBits.STEPS; step++) {
            int columns = 0;
            for (int index = 0; index < body.low().length; index++) {
                columns += StepBits.has(body.low()[index], body.high()[index], step) ? 1 : 0;
            }
            if (columns == 0) {
                break;
            }
            if (last >= 0 && columns > last + 2) {
                return true;
            }
            last = columns;
        }
        return false;
    }
}
