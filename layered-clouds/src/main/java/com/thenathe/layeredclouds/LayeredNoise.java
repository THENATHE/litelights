package com.thenathe.layeredclouds;

import java.util.Arrays;

/**
 * Hashing and value noise for the Layered clouds. Only adds, multiplies, shifts and floors, so the
 * same seed gives the same cells on every machine and every player on a world sees the same sky.
 *
 * <p>The fractal noise is handed out as an even share ({@link #evenFractal}): a value of 0.3 means
 * 30 % of the sky lies under it. The table that does this is measured once from the noise itself,
 * so a level's cover is the share it asks for whatever the octaves do to the spread.
 */
final class LayeredNoise {
    /** How many points the even-share tables are measured from, and how many steps each keeps. */
    private static final int MEASURED_POINTS = 40_000;
    private static final int TABLE_STEPS = 256;
    static final int MOST_OCTAVES = 6;

    /** Made once when the class loads, so worker threads only ever read them. */
    private static final float[][] EVEN_SHARE = new float[MOST_OCTAVES + 1][];

    static {
        for (int octaves = 1; octaves <= MOST_OCTAVES; octaves++) {
            EVEN_SHARE[octaves] = measure(octaves);
        }
    }

    private LayeredNoise() {
    }

    /** SplitMix64's finaliser: every input bit reaches every output bit. */
    static long mix(long value) {
        value ^= value >>> 30;
        value *= 0xBF58476D1CE4E5B9L;
        value ^= value >>> 27;
        value *= 0x94D049BB133111EBL;
        value ^= value >>> 31;
        return value;
    }

    static long hash(long seed, long a) {
        return mix(seed + 0x9E3779B97F4A7C15L * (a + 1));
    }

    static long hash(long seed, long a, long b) {
        return hash(hash(seed, a), b);
    }

    /** A hash as a double in [0, 1). */
    static double unit(long hash) {
        return (hash >>> 11) * 0x1.0p-53;
    }

    /** Smooth value noise in [0, 1], lattice points one unit apart. */
    static double value(long seed, double x, double z) {
        double floorX = Math.floor(x);
        double floorZ = Math.floor(z);
        int cellX = (int) floorX;
        int cellZ = (int) floorZ;
        double fx = fade(x - floorX);
        double fz = fade(z - floorZ);
        double a = unit(hash(seed, cellX, cellZ));
        double b = unit(hash(seed, cellX + 1, cellZ));
        double c = unit(hash(seed, cellX, cellZ + 1));
        double d = unit(hash(seed, cellX + 1, cellZ + 1));
        double top = a + (b - a) * fx;
        double bottom = c + (d - c) * fx;
        return top + (bottom - top) * fz;
    }

    /** Fractal value noise in [0, 1]: each octave half the size and half the weight of the one before. */
    static double fractal(long seed, double x, double z, int octaves) {
        double sum = 0.0;
        double weight = 1.0;
        double total = 0.0;
        double scale = 1.0;
        for (int octave = 0; octave < octaves; octave++) {
            // Each octave is turned a little so their lattices don't line up into a grid.
            double turnedX = x * scale + octave * 17.31;
            double turnedZ = z * scale - octave * 29.17;
            if ((octave & 1) == 1) {
                double swap = turnedX;
                turnedX = turnedZ * 0.8 + turnedX * 0.6;
                turnedZ = turnedZ * 0.6 - swap * 0.8;
            }
            sum += value(hash(seed, octave), turnedX, turnedZ) * weight;
            total += weight;
            weight *= 0.5;
            scale *= 2.0;
        }
        return sum / total;
    }

    /**
     * Fractal noise as an even share in [0, 1]: over a wide stretch of sky each value is as common
     * as any other, so {@code evenFractal(...) < cover} holds over a {@code cover} share of it.
     */
    static double evenFractal(long seed, double x, double z, int octaves) {
        return evenShare(fractal(seed, x, z, octaves), octaves);
    }

    static int octavesFor(double featureBlocks, double cellBlocks) {
        // Down to the cell: finer octaves would only alias between neighbouring cells.
        int octaves = (int) Math.floor(Math.log(featureBlocks / cellBlocks) / Math.log(2.0)) + 1;
        return Math.clamp(octaves, 1, MOST_OCTAVES);
    }

    private static double evenShare(double raw, int octaves) {
        float[] table = EVEN_SHARE[octaves];
        int index = Arrays.binarySearch(table, (float) raw);
        if (index >= 0) {
            return index / (double) (TABLE_STEPS - 1);
        }
        int above = -index - 1;
        if (above <= 0) {
            return 0.0;
        }
        if (above >= TABLE_STEPS) {
            return 1.0;
        }
        float low = table[above - 1];
        float high = table[above];
        double within = high > low ? (raw - low) / (high - low) : 0.0;
        return (above - 1 + within) / (TABLE_STEPS - 1);
    }

    /** The noise's values at evenly spaced shares, from a fixed spread of points (the same table every time). */
    private static float[] measure(int octaves) {
        float[] samples = new float[MEASURED_POINTS];
        long seed = 0x7AB1E5L + octaves;
        for (int i = 0; i < MEASURED_POINTS; i++) {
            double x = unit(hash(seed, i, 1)) * 4_000.0;
            double z = unit(hash(seed, i, 2)) * 4_000.0;
            samples[i] = (float) fractal(seed, x, z, octaves);
        }
        Arrays.sort(samples);
        float[] table = new float[TABLE_STEPS];
        for (int step = 0; step < TABLE_STEPS; step++) {
            table[step] = samples[(int) ((long) step * (MEASURED_POINTS - 1) / (TABLE_STEPS - 1))];
        }
        // Equal neighbours would make the search ambiguous; nudge them apart by the least amount.
        for (int step = 1; step < TABLE_STEPS; step++) {
            if (table[step] <= table[step - 1]) {
                table[step] = Math.nextUp(table[step - 1]);
            }
        }
        return table;
    }

    private static double fade(double t) {
        return t * t * (3.0 - 2.0 * t);
    }
}
