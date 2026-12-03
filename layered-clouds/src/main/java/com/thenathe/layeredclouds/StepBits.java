package com.thenathe.layeredclouds;

/**
 * A column of steps as two longs: bit {@code n} of the pair is step {@code n} over the grid's
 * bottom, the low long holding steps 0 to 63 and the high one 64 to 127.
 */
final class StepBits {
    static final int STEPS = 128;

    private StepBits() {
    }

    static boolean has(long low, long high, int step) {
        return step < 64 ? (low >>> step & 1L) != 0 : (high >>> (step - 64) & 1L) != 0;
    }

    /** Steps {@code bottom} (inclusive) to {@code top} (exclusive) of the low long. */
    static long lowRange(int bottom, int top) {
        return range(Math.min(bottom, 64), Math.min(top, 64));
    }

    /** The same range's part in the high long. */
    static long highRange(int bottom, int top) {
        return range(Math.max(bottom, 64) - 64, Math.max(top, 64) - 64);
    }

    /** How many steps are set at or above {@code step}. */
    static int countFrom(long low, long high, int step) {
        if (step >= STEPS) {
            return 0;
        }
        if (step >= 64) {
            return Long.bitCount(high & (-1L << (step - 64)));
        }
        return Long.bitCount(low & (-1L << step)) + Long.bitCount(high);
    }

    /** The highest set step, or -1 with none. */
    static int highest(long low, long high) {
        if (high != 0L) {
            return 127 - Long.numberOfLeadingZeros(high);
        }
        return 63 - Long.numberOfLeadingZeros(low);
    }

    /** The top of the lowest run of set steps (the first unset step above the lowest set one), or -1 with none. */
    static int lowestRunTop(long low, long high) {
        if ((low | high) == 0L) {
            return -1;
        }
        int step = low != 0L ? Long.numberOfTrailingZeros(low) : 64 + Long.numberOfTrailingZeros(high);
        while (step < STEPS && has(low, high, step)) {
            step++;
        }
        return step;
    }

    private static long range(int bottom, int top) {
        if (top <= bottom) {
            return 0L;
        }
        long upTo = top >= 64 ? -1L : (1L << top) - 1L;
        long from = -1L << bottom;
        return upTo & from;
    }
}
