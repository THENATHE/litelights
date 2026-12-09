package com.thenathe.litelights.render.feature.skyfog;

import com.thenathe.litelights.render.LiteMath;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicReferenceArray;

/**
 * LiteLights' cloud maps: which cells of a repeating grid hold cloud. Generated, never read from
 * a texture, so they are the same for everyone and need no art.
 *
 * <p>The shapes come from a few octaves of value noise whose lattices repeat exactly across the
 * map, pushed around a little by a second, slower noise (domain warping): vanilla-like clumps,
 * longer along the wind than across it and about twice vanilla's size. A map is cut at a share of
 * its cells ({@link CoverMap}): vanilla's in fair weather, nearly all of it in a storm, so as the
 * weather closes in the clumps already there swell and run together. Lone cells and pinholes are
 * cleaned up so no one-cell specks or holes are left.
 */
public final class CloudShapes {
    /** Cell flags, one byte per cell. The direction flags say the neighbour that way is empty. */
    public static final byte FILLED = 1;
    public static final byte NORTH_OPEN = 2;
    public static final byte EAST_OPEN = 4;
    public static final byte SOUTH_OPEN = 8;
    public static final byte WEST_OPEN = 16;

    /** A map's largest bumps along the wind and across it, in cells: vanilla's clumps are about twice as long as wide. */
    private static final int SPAN_ALONG = 16;
    private static final int SPAN_ACROSS = 8;
    /** The largest octave's weight; the rest goes to two finer ones. */
    private static final float BASE_WEIGHT = 0.4f;
    /** How far, in cells, the slow noise pushes the shapes about: a little unevenness. */
    private static final float WARP = 1.0f;
    /** The low layer's share of the sky in fair weather (vanilla's own map covers 28 %) and in a storm. */
    static final float CUMULUS_FAIR = 0.28f;
    static final float CUMULUS_STORM = 1.0f;
    /** The second layer's: a little thinner in fair weather, and a storm leaves it a few breaks. */
    static final float ALTOCUMULUS_FAIR = 0.22f;
    static final float ALTOCUMULUS_STORM = 0.92f;
    /** How many steps a map's cover is cut in between fair weather and a storm: the layer is built again at each. */
    static final int COVER_STEPS = 24;
    /** Works out the steps the render thread asks for ahead ({@link CoverMap#cellsSoon}): a step takes several milliseconds. */
    private static final ExecutorService STEP_BUILDER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "LiteLights cloud cover");
        thread.setDaemon(true);
        return thread;
    });

    private CloudShapes() {
    }

    /** Low, puffy cumulus: vanilla-like clumps a few cells to a few dozen cells across with clear sky between. */
    public static CoverMap cumulus(int size) {
        return new CoverMap(field(size, 0x51C0FFEEL, SPAN_ALONG, SPAN_ACROSS, BASE_WEIGHT, WARP), size, CUMULUS_FAIR, CUMULUS_STORM);
    }

    /** The higher layer: the same kind of clumps from another seed, fewer in fair weather. */
    public static CoverMap altocumulus(int size) {
        return new CoverMap(field(size, 0x0A17C0DEL, SPAN_ALONG, SPAN_ACROSS, BASE_WEIGHT, WARP), size, ALTOCUMULUS_FAIR,
            ALTOCUMULUS_STORM);
    }

    /**
     * A layer's map at every cover from fair weather's to a storm's, in {@link #COVER_STEPS} steps: the field cut at the
     * share of its cells the weather asks for, cleaned and packed. Each step is worked out the first time it is asked
     * for and kept; any thread.
     */
    public static final class CoverMap {
        private final int size;
        /** Each cell's share: the part of the map whose field is lower, so cutting at a share covers that share. */
        private final float[] shares;
        private final float fairCover;
        private final float stormCover;
        private final AtomicReferenceArray<byte[]> steps = new AtomicReferenceArray<>(COVER_STEPS + 1);
        private final AtomicIntegerArray asked = new AtomicIntegerArray(COVER_STEPS + 1);

        CoverMap(float[] values, int size, float fairCover, float stormCover) {
            this.size = size;
            this.fairCover = fairCover;
            this.stormCover = stormCover;
            // Sorted as one long each, the value's bits above the cell's index: the values are never negative, so their
            // bits sort as the values do.
            long[] order = new long[values.length];
            for (int i = 0; i < order.length; i++) {
                order[i] = (long) Float.floatToIntBits(values[i]) << 32 | i;
            }
            Arrays.sort(order);
            shares = new float[values.length];
            for (int rank = 0; rank < order.length; rank++) {
                shares[(int) order[rank]] = (rank + 0.5f) / order.length;
            }
        }

        int size() {
            return size;
        }

        /** The step of the cover for a storminess, 0 (fair weather) to 1 (a storm). */
        static int step(float storminess) {
            return Math.round(LiteMath.clamp01(storminess) * COVER_STEPS);
        }

        /** The map's cells at a step of the cover, {@code size} by {@code size}; the same array every time for a step. */
        byte[] cells(int step) {
            byte[] cells = steps.get(step);
            if (cells == null) {
                steps.compareAndSet(step, null, build(step));
                cells = steps.get(step);
            }
            return cells;
        }

        /**
         * For the render thread: the step's cells if they are worked out, or else the nearest step's that are while
         * the step is worked out on another thread. Only the very first ask waits for a step.
         */
        byte[] cellsSoon(int step) {
            byte[] cells = steps.get(step);
            if (cells != null) {
                return cells;
            }
            if (asked.compareAndSet(step, 0, 1)) {
                STEP_BUILDER.execute(() -> cells(step));
            }
            for (int away = 1; away <= COVER_STEPS; away++) {
                for (int near : new int[] {step - away, step + away}) {
                    if (near >= 0 && near <= COVER_STEPS && steps.get(near) != null) {
                        return steps.get(near);
                    }
                }
            }
            return cells(step);
        }

        /** Whether the cell {@code (x, z)} of the endlessly repeated map holds cloud at a step of the cover. */
        boolean filled(int step, int x, int z) {
            return (cells(step)[Math.floorMod(x, size) + Math.floorMod(z, size) * size] & FILLED) != 0;
        }

        private byte[] build(int step) {
            float cover = fairCover + (stormCover - fairCover) * step / COVER_STEPS;
            boolean[] cloud = new boolean[shares.length];
            for (int i = 0; i < shares.length; i++) {
                cloud[i] = shares[i] > 1.0f - cover;
            }
            return pack(clean(cloud, size), size);
        }
    }

    /**
     * A repeating noise field of {@code size} by {@code size}.
     *
     * @param spanX lattice spacing of the largest octave along X, in cells (must divide size)
     * @param spanZ the same along Z (different spans stretch the shapes)
     * @param baseWeight weight of the largest octave; the rest goes to two finer ones
     * @param warp how far, in cells, the slow noise pushes the sample point
     */
    static float[] field(int size, long seed, int spanX, int spanZ, float baseWeight, float warp) {
        float[] values = new float[size * size];
        float middleWeight = (1.0f - baseWeight) * 0.65f;
        float fineWeight = 1.0f - baseWeight - middleWeight;
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                float warpX = (periodicNoise(x, z, size, 32, 32, seed ^ 0x1234L) - 0.5f) * 2.0f * warp;
                float warpZ = (periodicNoise(x, z, size, 32, 32, seed ^ 0x9876L) - 0.5f) * 2.0f * warp;
                float sampleX = x + warpX;
                float sampleZ = z + warpZ;
                float value = baseWeight * periodicNoise(sampleX, sampleZ, size, spanX, spanZ, seed)
                    + middleWeight * periodicNoise(sampleX, sampleZ, size, Math.max(spanX / 2, 1), Math.max(spanZ / 2, 1), seed + 1)
                    + fineWeight * periodicNoise(sampleX, sampleZ, size, Math.max(spanX / 4, 1), Math.max(spanZ / 4, 1), seed + 2);
                values[x + z * size] = value;
            }
        }
        return values;
    }

    /** Smooth value noise on a lattice that repeats every {@code size} cells. */
    static float periodicNoise(float x, float z, int size, int spanX, int spanZ, long seed) {
        int periodX = size / spanX;
        int periodZ = size / spanZ;
        float gridX = x / spanX;
        float gridZ = z / spanZ;
        int cellX = (int) Math.floor(gridX);
        int cellZ = (int) Math.floor(gridZ);
        float fx = smooth(gridX - cellX);
        float fz = smooth(gridZ - cellZ);
        float a = lattice(cellX, cellZ, periodX, periodZ, seed);
        float b = lattice(cellX + 1, cellZ, periodX, periodZ, seed);
        float c = lattice(cellX, cellZ + 1, periodX, periodZ, seed);
        float d = lattice(cellX + 1, cellZ + 1, periodX, periodZ, seed);
        return LiteMath.lerp(LiteMath.lerp(a, b, fx), LiteMath.lerp(c, d, fx), fz);
    }

    private static float smooth(float t) {
        return t * t * (3.0f - 2.0f * t);
    }

    private static float lattice(int x, int z, int periodX, int periodZ, long seed) {
        long wrappedX = Math.floorMod(x, periodX);
        long wrappedZ = Math.floorMod(z, periodZ);
        long hash = seed * 0x9E3779B97F4A7C15L + wrappedX * 0xC2B2AE3D27D4EB4FL + wrappedZ * 0x165667B19E3779F9L;
        hash ^= hash >>> 31;
        hash *= 0xBF58476D1CE4E5B9L;
        hash ^= hash >>> 29;
        return (hash >>> 40) / (float) (1L << 24);
    }

    /**
     * Removes cells with fewer than two cloudy neighbours and fills holes with three or more,
     * repeating until nothing changes (removing one speck can leave another). A few cells can flip
     * back and forth for ever, so after a while only holes are filled: filling never leaves a speck,
     * and it always comes to an end.
     */
    static boolean[] clean(boolean[] cloud, int size) {
        boolean[] current = cloud;
        for (int pass = 0; pass < 8; pass++) {
            boolean[] next = cleanOnce(current, size, true);
            if (Arrays.equals(next, current)) {
                return next;
            }
            current = next;
        }
        while (true) {
            boolean[] next = cleanOnce(current, size, false);
            if (Arrays.equals(next, current)) {
                return next;
            }
            current = next;
        }
    }

    private static boolean[] cleanOnce(boolean[] cloud, int size, boolean removeSpecks) {
        boolean[] cleaned = cloud.clone();
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int neighbours = count(cloud, size, x + 1, z) + count(cloud, size, x - 1, z)
                    + count(cloud, size, x, z + 1) + count(cloud, size, x, z - 1);
                int index = x + z * size;
                if (removeSpecks && cloud[index] && neighbours < 2) {
                    cleaned[index] = false;
                } else if (!cloud[index] && neighbours >= 3) {
                    cleaned[index] = true;
                }
            }
        }
        return cleaned;
    }

    private static int count(boolean[] cloud, int size, int x, int z) {
        return cloud[Math.floorMod(x, size) + Math.floorMod(z, size) * size] ? 1 : 0;
    }

    /** One byte per cell: FILLED, and which neighbours are empty (their faces are visible). */
    static byte[] pack(boolean[] cloud, int size) {
        byte[] cells = new byte[cloud.length];
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int index = x + z * size;
                if (!cloud[index]) {
                    continue;
                }
                int flags = FILLED;
                flags |= count(cloud, size, x, z - 1) == 0 ? NORTH_OPEN : 0;
                flags |= count(cloud, size, x + 1, z) == 0 ? EAST_OPEN : 0;
                flags |= count(cloud, size, x, z + 1) == 0 ? SOUTH_OPEN : 0;
                flags |= count(cloud, size, x - 1, z) == 0 ? WEST_OPEN : 0;
                cells[index] = (byte) flags;
            }
        }
        return cells;
    }
}
