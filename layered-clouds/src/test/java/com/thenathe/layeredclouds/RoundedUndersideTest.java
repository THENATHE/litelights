package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayDeque;
import java.util.Locale;
import java.util.function.IntPredicate;
import org.junit.jupiter.api.Test;

/**
 * Seen from the ground, a rounded clump's or flat cloud's underside is flat, or steps up toward its outline and never back
 * down. No part of it is lifted into a pocket that a lower ring of underside closes round, and no part of the floor is left
 * as an island inside a lifted ring: from below either reads as a hollow frame a step deep. Checked on single clumps and on
 * the low level as it is drawn, bodies and flat clouds together.
 *
 * <p>Since 1.7.0 the tall clouds' and middling bodies' undersides have relief on purpose, broad shallow hollows among it
 * ({@link RoundedSurface}, {@link BodyReliefTest}): for them, and for the low level where they stand, what is checked is
 * that no lone box hangs under an underside or is cut up into it.
 */
class RoundedUndersideTest {
    private static final long SEED = LayeredField.skySeed(42L);
    private static final FairClouds ROUNDED = FairClouds.ONE_FOUR_DEFAULTS;
    /** A column without cloud: open sky from below. */
    private static final int OPEN = Integer.MAX_VALUE;

    @Test
    void aRoundedClumpsUndersideStepsUpTowardItsOutline() {
        FairClouds[] skies = {ROUNDED, ROUNDED.withLargest(FairClouds.MOST_LARGEST).withVariation(100)};
        for (FairClouds fair : skies) {
            int pockets = 0;
            int islands = 0;
            int lone = 0;
            for (int i = 0; i < 400; i++) {
                long hash = LayeredNoise.hash(SEED, i);
                LayeredBodies.Body body = LayeredBodies.make(hash, false, 0.0, 0.0, (i % 3) / 2.0f, 0.0f, 1 + i % 4, fair);
                int[] undersides = new int[body.low().length];
                for (int column = 0; column < undersides.length; column++) {
                    undersides[column] = lowest(body.low()[column], body.high()[column]);
                }
                boolean clump = LayeredNoise.unit(LayeredNoise.mix(hash + 0x9E3779B97F4A7C15L)) < LayeredBodies.clumpsBelow(fair);
                if (clump) {
                    pockets += pockets(undersides, body.width(), body.depth());
                    islands += islands(undersides, body.width(), body.depth());
                } else {
                    lone += BodyReliefTest.loneUndersides(withoutOpen(undersides), body.width(), body.depth());
                }
            }
            assertEquals("0 pockets, 0 islands, 0 lone", String.format(Locale.ROOT, "%d pockets, %d islands, %d lone", pockets, islands, lone),
                "400 bodies at " + fair);
        }
    }

    @Test
    void theLowLevelsUndersideStepsUpTowardItsOutlines() {
        LayeredField field = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1, ROUNDED);
        // Nine chunks side by side, so a cloud on a chunk's edge is seen whole.
        int span = 3 * ChunkKey.CELLS;
        int lone = 0;
        for (int area = 0; area < 24; area++) {
            int[] undersides = new int[span * span];
            for (int chunk = 0; chunk < 9; chunk++) {
                ChunkVoxels voxels = new ChunkVoxels();
                field.sample(new ChunkKey(0, 0, area * 5 + chunk % 3, chunk / 3 - area * 4), voxels);
                for (int z = 0; z < ChunkKey.CELLS; z++) {
                    for (int x = 0; x < ChunkKey.CELLS; x++) {
                        int lowest = OPEN;
                        for (int step = 0; step < StepBits.STEPS && lowest == OPEN; step++) {
                            lowest = voxels.solid(x, step, z) ? step : OPEN;
                        }
                        undersides[(chunk % 3) * ChunkKey.CELLS + x + ((chunk / 3) * ChunkKey.CELLS + z) * span] = lowest;
                    }
                }
            }
            lone += BodyReliefTest.loneUndersides(withoutOpen(undersides), span, span, 1);
        }
        assertEquals(0, lone, "lone boxes under or cut into the low level's underside");
    }

    /** The undersides with -1 for open sky, as {@link BodyReliefTest#loneUndersides} reads them. */
    private static int[] withoutOpen(int[] undersides) {
        int[] marked = undersides.clone();
        for (int index = 0; index < marked.length; index++) {
            marked[index] = marked[index] == OPEN ? -1 : marked[index];
        }
        return marked;
    }

    @Test
    void pocketsAndIslandsAreFound() {
        // A ring of underside at the floor round one column lifted a step: a pocket. Opened to the outline, none.
        int[] ring = {
            OPEN, OPEN, OPEN, OPEN, OPEN,
            OPEN, 0, 0, 0, OPEN,
            OPEN, 0, 1, 0, OPEN,
            OPEN, 0, 0, 0, OPEN,
            OPEN, OPEN, OPEN, OPEN, OPEN};
        assertEquals(1, pockets(ring, 5, 5));
        assertEquals(0, islands(ring, 5, 5));
        ring[13] = 1;
        assertEquals(0, pockets(ring, 5, 5), "the lifted part reaches the outline, stepping up toward it");
        // A floor in the middle, a lifted ring round it, and a piece of floor left inside the ring: an island.
        int[] island = {
            1, 1, 1, 1, 1, 1, 1,
            1, 0, 0, 1, 1, 1, 1,
            1, 0, 0, 1, 0, 1, 1,
            1, 1, 1, 1, 1, 1, 1};
        assertEquals(1, islands(island, 7, 4));
        assertEquals(0, pockets(island, 7, 4));
        int[] steppingUp = {0, 0, 1, 2, OPEN, 3, 1, 0};
        assertEquals(0, pockets(steppingUp, 8, 1));
        assertEquals(0, islands(steppingUp, 8, 1));
    }

    private static int lowest(long low, long high) {
        if (low != 0L) {
            return Long.numberOfTrailingZeros(low);
        }
        return high != 0L ? 64 + Long.numberOfTrailingZeros(high) : OPEN;
    }

    /**
     * The columns of cloud whose underside no path from the open sky round the area reaches without first passing under
     * underside lower than theirs: for each height, open sky and every column whose underside is at that height or above
     * is filled from the area's edge, and any such cloud column left unfilled is in a pocket. Each column is counted once.
     */
    static int pockets(int[] undersides, int width, int depth) {
        boolean[] counted = new boolean[undersides.length];
        int found = 0;
        for (int height = 1; height <= highestUnderside(undersides); height++) {
            final int least = height;
            boolean[] reached = new boolean[undersides.length];
            ArrayDeque<Integer> open = new ArrayDeque<>();
            for (int index = 0; index < undersides.length; index++) {
                int x = index % width;
                int z = index / width;
                boolean edge = x == 0 || z == 0 || x == width - 1 || z == depth - 1;
                if (edge && undersides[index] >= least) {
                    reached[index] = true;
                    open.add(index);
                }
            }
            fill(open, reached, width, depth, next -> undersides[next] >= least);
            for (int index = 0; index < undersides.length; index++) {
                if (!reached[index] && !counted[index] && undersides[index] != OPEN && undersides[index] >= height) {
                    counted[index] = true;
                    found++;
                }
            }
        }
        return found;
    }

    /**
     * The pieces of floor cut off inside a lifted ring: within each piece of cloud, the columns at or under a height must
     * be one piece for every height, as they are where the underside only steps up toward the outline. Counts the extra
     * pieces over every piece of cloud and height.
     */
    static int islands(int[] undersides, int width, int depth) {
        int[] cloud = new int[undersides.length];
        int clouds = 0;
        for (int index = 0; index < undersides.length; index++) {
            if (undersides[index] != OPEN && cloud[index] == 0) {
                clouds++;
                boolean[] reached = new boolean[undersides.length];
                reached[index] = true;
                ArrayDeque<Integer> open = new ArrayDeque<>();
                open.add(index);
                fill(open, reached, width, depth, next -> undersides[next] != OPEN);
                for (int column = 0; column < undersides.length; column++) {
                    if (reached[column]) {
                        cloud[column] = clouds;
                    }
                }
            }
        }
        int found = 0;
        for (int piece = 1; piece <= clouds; piece++) {
            final int which = piece;
            for (int height = 0; height < highestUnderside(undersides); height++) {
                final int most = height;
                boolean[] reached = new boolean[undersides.length];
                int parts = 0;
                for (int index = 0; index < undersides.length; index++) {
                    if (cloud[index] == which && undersides[index] <= most && !reached[index]) {
                        parts++;
                        reached[index] = true;
                        ArrayDeque<Integer> open = new ArrayDeque<>();
                        open.add(index);
                        fill(open, reached, width, depth, next -> cloud[next] == which && undersides[next] <= most);
                    }
                }
                found += Math.max(0, parts - 1);
            }
        }
        return found;
    }

    private static int highestUnderside(int[] undersides) {
        int highest = 0;
        for (int underside : undersides) {
            if (underside != OPEN) {
                highest = Math.max(highest, underside);
            }
        }
        return highest;
    }

    /** Fills from the open columns to their side neighbours that pass, marking them reached. */
    private static void fill(ArrayDeque<Integer> open, boolean[] reached, int width, int depth, IntPredicate passes) {
        while (!open.isEmpty()) {
            int index = open.poll();
            int x = index % width;
            int z = index / width;
            int[] beside = {x > 0 ? index - 1 : -1, x < width - 1 ? index + 1 : -1, z > 0 ? index - width : -1,
                z < depth - 1 ? index + width : -1};
            for (int next : beside) {
                if (next >= 0 && !reached[next] && passes.test(next)) {
                    reached[next] = true;
                    open.add(next);
                }
            }
        }
    }
}
