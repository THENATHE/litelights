package com.thenathe.layeredclouds;

import java.util.Arrays;

/**
 * A chunk's boxes as the field gives them: for each column, which steps hold cloud and how stormy
 * it is, with a ring of columns from the chunks around it (the apron) so the faces on the chunk's
 * border know what is beside them.
 */
public final class ChunkVoxels {
    /** Columns along a side, the apron included. */
    public static final int SPAN = ChunkKey.CELLS + 2;

    final long[] low = new long[SPAN * SPAN];
    final long[] high = new long[SPAN * SPAN];
    /** How stormy each column is, 0 to 31. */
    final byte[] storm = new byte[SPAN * SPAN];

    /** The index of a column, with -1 and {@link ChunkKey#CELLS} the apron. */
    static int index(int x, int z) {
        return (x + 1) + (z + 1) * SPAN;
    }

    public boolean solid(int x, int step, int z) {
        int index = index(x, z);
        return StepBits.has(low[index], high[index], step);
    }

    public boolean anyIn(int x, int z) {
        int index = index(x, z);
        return (low[index] | high[index]) != 0L;
    }

    public int storm(int x, int z) {
        return storm[index(x, z)];
    }

    /** The highest step of cloud in a column, or -1 with none. */
    public int highest(int x, int z) {
        int index = index(x, z);
        return StepBits.highest(low[index], high[index]);
    }

    /**
     * The lowest step of cloud in a column (its underside), or -1 with none.
     *
     * @since 1.7.0
     */
    public int lowest(int x, int z) {
        int index = index(x, z);
        if (low[index] != 0L) {
            return Long.numberOfTrailingZeros(low[index]);
        }
        return high[index] != 0L ? 64 + Long.numberOfTrailingZeros(high[index]) : -1;
    }

    /** The top of the lowest run of cloud in a column, in steps, or -1 with none. */
    public int lowestRunTop(int x, int z) {
        int index = index(x, z);
        return StepBits.lowestRunTop(low[index], high[index]);
    }

    /** Whether nothing in the chunk itself (the apron aside) holds cloud. */
    public boolean emptyInside() {
        for (int z = 0; z < ChunkKey.CELLS; z++) {
            for (int x = 0; x < ChunkKey.CELLS; x++) {
                if (anyIn(x, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Whether two chunks hold the same cloud, apron and all (which faces are drawn depends on the apron too). */
    public boolean sameAs(ChunkVoxels other) {
        return Arrays.equals(low, other.low) && Arrays.equals(high, other.high) && Arrays.equals(storm, other.storm);
    }

    void clear() {
        Arrays.fill(low, 0L);
        Arrays.fill(high, 0L);
        Arrays.fill(storm, (byte) 0);
    }
}
