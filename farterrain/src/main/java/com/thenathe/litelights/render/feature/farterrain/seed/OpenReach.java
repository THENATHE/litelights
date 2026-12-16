package com.thenathe.litelights.render.feature.farterrain.seed;

import java.util.Arrays;

/**
 * Which open places of a square (air or fluid) light or shade can reach from the sky, worked out
 * on bit columns: one long per 64 rows of each column of places, a place being a block (squares of
 * every block column) or a voxel (coarse tiles). Far terrain draws a face only toward lit air,
 * water open to the sky, or shade (dark air a short walk from lit air, or straight under a thin
 * cover), so an open place this doesn't reach is a closed cave nobody far away sees
 * (FarMesher's cave culling). The walk here goes through every open place, a step in any of the
 * six directions, for at least as many steps as light and shade together can go, so it reaches
 * everything they reach and a little more.
 *
 * <p>Places are set open with {@link #open} and, where they hold anything but air, covered with
 * {@link #cover} (a fluid is both); seeds are the places the sky lights from straight above
 * ({@link #seedFromTop}) and the air straight under a thin cover ({@link #seedUnderThinCovers});
 * {@link #spread} then walks out from them. One per worker thread: scratch room reused.
 */
final class OpenReach {
    private int sizeX;
    private int sizeZ;
    private int words;
    private int rows;
    private long[] open = new long[0];
    private long[] covered = new long[0];
    private long[] reached = new long[0];
    private long[] thin = new long[0];
    private long[] frontier = new long[0];
    private long[] grown = new long[0];

    /** Starts afresh for a square of {@code sizeX} by {@code sizeZ} columns of {@code rows} places, none open. */
    void reset(int sizeX, int sizeZ, int rows) {
        this.sizeX = sizeX;
        this.sizeZ = sizeZ;
        this.rows = rows;
        this.words = (rows + 63) >>> 6;
        int length = sizeX * sizeZ * words;
        if (open.length < length) {
            open = new long[length];
            covered = new long[length];
            reached = new long[length];
            thin = new long[length];
            frontier = new long[length];
            grown = new long[length];
        }
        Arrays.fill(open, 0, length, 0L);
        Arrays.fill(covered, 0, length, 0L);
        Arrays.fill(reached, 0, length, 0L);
        Arrays.fill(thin, 0, length, 0L);
    }

    int words() {
        return words;
    }

    void open(int column, int row) {
        open[column * words + (row >>> 6)] |= 1L << (row & 63);
    }

    /** The place holds something other than air (a block, a fluid): it is part of a cover over what is under it. */
    void cover(int column, int row) {
        covered[column * words + (row >>> 6)] |= 1L << (row & 63);
    }

    boolean isOpen(int column, int row) {
        return row >= 0 && row < rows && (open[column * words + (row >>> 6)] & 1L << (row & 63)) != 0;
    }

    /** The sky lights this column from {@code row} up (the places over its highest cover). */
    void seedFromTop(int column, int row) {
        for (int at = Math.max(row, 0); at < rows; at++) {
            reached[column * words + (at >>> 6)] |= 1L << (at & 63);
        }
    }

    /**
     * Seeds of shade: in each column, all the air straight under a run of cover at most
     * {@code coverRows} thick, the column's top run or one with air over it, down to the next
     * cover, as far terrain finds the shade under a floating platform or a broad roof whose light
     * comes from another tile (FarMesher.seedUnderThinCovers). None for {@code coverRows} 0.
     */
    void seedUnderThinCovers(int coverRows) {
        if (coverRows <= 0) {
            return;
        }
        for (int column = 0; column < sizeX * sizeZ; column++) {
            int cover = 0;
            boolean underThin = false;
            for (int row = rows - 1; row >= 0; row--) {
                int at = column * words + (row >>> 6);
                long bit = 1L << (row & 63);
                if ((covered[at] & bit) != 0) {
                    cover++;
                    underThin = false;
                    continue;
                }
                if (cover > 0) {
                    underThin = cover <= coverRows;
                    cover = 0;
                }
                if (underThin && (open[at] & bit) != 0) {
                    thin[at] |= bit;
                }
            }
        }
    }

    /**
     * Walks out from the sky's seeds for {@code skySteps} steps and from the thin covers' for
     * {@code shadeSteps}, each walk on its own (one can't cut the other short), through open places.
     */
    void spread(int skySteps, int shadeSteps) {
        int length = sizeX * sizeZ * words;
        for (int i = 0; i < length; i++) {
            reached[i] &= open[i];
        }
        walk(reached, skySteps);
        if (shadeSteps > 0) {
            walk(thin, shadeSteps);
            for (int i = 0; i < length; i++) {
                reached[i] |= thin[i];
            }
        }
    }

    boolean reached(int column, int row) {
        return row >= 0 && row < rows && (reached[column * words + (row >>> 6)] & 1L << (row & 63)) != 0;
    }

    /** The reached places of a column, a bit a row: for callers that fold rows together. */
    long reachedWord(int column, int word) {
        return reached[column * words + word];
    }

    private void walk(long[] visited, int steps) {
        int length = sizeX * sizeZ * words;
        System.arraycopy(visited, 0, frontier, 0, length);
        for (int step = 0; step < steps; step++) {
            boolean grew = false;
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    int base = (x + z * sizeX) * words;
                    for (int word = 0; word < words; word++) {
                        int at = base + word;
                        long room = open[at] & ~visited[at];
                        if (room == 0) {
                            grown[at] = 0L;
                            continue;
                        }
                        long from = frontier[at];
                        long up = from << 1 | (word > 0 ? frontier[at - 1] >>> 63 : 0L);
                        long down = from >>> 1 | (word + 1 < words ? frontier[at + 1] << 63 : 0L);
                        long sides = (x > 0 ? frontier[at - words] : 0L) | (x + 1 < sizeX ? frontier[at + words] : 0L)
                            | (z > 0 ? frontier[at - sizeX * words] : 0L) | (z + 1 < sizeZ ? frontier[at + sizeX * words] : 0L);
                        long gained = room & (up | down | sides);
                        grown[at] = gained;
                        grew |= gained != 0;
                    }
                }
            }
            if (!grew) {
                return;
            }
            for (int i = 0; i < length; i++) {
                visited[i] |= grown[i];
            }
            long[] swap = frontier;
            frontier = grown;
            grown = swap;
        }
    }
}
