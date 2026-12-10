package com.thenathe.layeredclouds;

import java.util.ArrayDeque;
import java.util.Locale;

/**
 * A count of the clouds over wide squares of sky, as a player would sort them by eye: every level sampled at full detail,
 * each cloud the columns joined through their sides on its level, sorted into size classes by its footprint, with how
 * many steps thick it stands (its "layers") and whether part of it is a body. Clouds cut by a square's border are left
 * out. Also each level's cover, the share of the sky with cloud on any level, and how often a level has cloud under the
 * level above's cloud against under its clear sky (1 where the two lie independently).
 *
 * <p>Uses only what 1.5.0 already had, so the same census can be run on 1.5.0 to compare.
 */
final class SkyCensus {
    /** The size classes' upper bounds, as a footprint's width (the diameter of a circle of its area), in blocks. */
    static final double[] CLASS_WIDTHS = {24.0, 48.0, 96.0, 192.0, Double.MAX_VALUE};
    static final String[] CLASS_NAMES = {"tiny", "small", "medium", "large", "huge"};
    static final int CLASSES = CLASS_NAMES.length;
    /** Layer counts kept apart: 1, 2, 3, 4 to 6, 7 and more steps thick. */
    static final String[] LAYER_NAMES = {"1", "2", "3", "4-6", "7+"};

    final int[][] count = new int[LayeredLevels.MOST_LEVELS][CLASSES];
    final double[][] area = new double[LayeredLevels.MOST_LEVELS][CLASSES];
    final int[][][] layers = new int[LayeredLevels.MOST_LEVELS][CLASSES][LAYER_NAMES.length];
    final int[][] bodies = new int[LayeredLevels.MOST_LEVELS][CLASSES];
    final long[] columns = new long[LayeredLevels.MOST_LEVELS];
    final long[] clouded = new long[LayeredLevels.MOST_LEVELS];
    long points;
    long anyLevel;
    /** For each level under another: points with cloud above, and of those with cloud here; then the same under clear sky. */
    final long[] underCloud = new long[LayeredLevels.MOST_LEVELS - 1];
    final long[] cloudUnderCloud = new long[LayeredLevels.MOST_LEVELS - 1];
    final long[] underClear = new long[LayeredLevels.MOST_LEVELS - 1];
    final long[] cloudUnderClear = new long[LayeredLevels.MOST_LEVELS - 1];

    /**
     * @param squares how many squares of sky, each on a sky seed of its own
     * @param blocks  each square's side, in blocks
     */
    static SkyCensus of(FairClouds fair, LayeredWeather weather, int squares, int blocks) {
        SkyCensus census = new SkyCensus();
        for (int square = 0; square < squares; square++) {
            census.add(LayeredField.skySeed(1_000L + square), fair, weather, blocks);
        }
        return census;
    }

    private void add(long seed, FairClouds fair, LayeredWeather weather, int blocks) {
        LayeredField field = new LayeredField(seed, 4, weather, new LayeredBodies(), 1, fair);
        FairAmounts amounts = FairAmounts.of(fair, 4);
        LayeredField flatOnly = new LayeredField(seed, 4, weather, new LayeredBodies(), 1, fair,
            new FairAmounts(amounts.flat(), amounts.lowFlat(), 0.0, 0.0));
        int[][] lowest = new int[LayeredLevels.MOST_LEVELS][];
        int[][] highest = new int[LayeredLevels.MOST_LEVELS][];
        int[] spans = new int[LayeredLevels.MOST_LEVELS];
        for (int grid = 0; grid < LayeredLevels.MOST_LEVELS; grid++) {
            int cell = LayeredLevels.grid(grid).cell();
            int chunks = Math.max(1, blocks / (cell * ChunkKey.CELLS));
            int span = chunks * ChunkKey.CELLS;
            spans[grid] = span;
            lowest[grid] = new int[span * span];
            highest[grid] = new int[span * span];
            boolean[] body = new boolean[span * span];
            for (int chunk = 0; chunk < chunks * chunks; chunk++) {
                ChunkKey key = new ChunkKey(grid, 0, chunk % chunks - chunks / 2, chunk / chunks - chunks / 2);
                ChunkVoxels voxels = new ChunkVoxels();
                field.sample(key, voxels);
                ChunkVoxels flat = null;
                if (grid == 0) {
                    flat = new ChunkVoxels();
                    flatOnly.sample(key, flat);
                }
                for (int z = 0; z < ChunkKey.CELLS; z++) {
                    for (int x = 0; x < ChunkKey.CELLS; x++) {
                        int at = (chunk % chunks * ChunkKey.CELLS + x) + (chunk / chunks * ChunkKey.CELLS + z) * span;
                        int index = ChunkVoxels.index(x, z);
                        long low = voxels.low[index];
                        long high = voxels.high[index];
                        if ((low | high) == 0L) {
                            lowest[grid][at] = -1;
                            highest[grid][at] = -1;
                            continue;
                        }
                        lowest[grid][at] = low != 0L ? Long.numberOfTrailingZeros(low) : 64 + Long.numberOfTrailingZeros(high);
                        highest[grid][at] = StepBits.highest(low, high);
                        body[at] = flat != null && (flat.low[index] != low || flat.high[index] != high);
                    }
                }
            }
            countClouds(grid, span, cell, lowest[grid], highest[grid], body);
        }
        // The sky from below, a point every 4 blocks (the finest box), each level read at its own column there.
        int pointSpan = blocks / 4;
        for (int pz = 0; pz < pointSpan; pz++) {
            for (int px = 0; px < pointSpan; px++) {
                boolean any = false;
                boolean[] here = new boolean[LayeredLevels.MOST_LEVELS];
                boolean inside = true;
                for (int grid = 0; grid < LayeredLevels.MOST_LEVELS; grid++) {
                    int cell = LayeredLevels.grid(grid).cell();
                    int span = spans[grid];
                    // Every level's square starts at its own corner; read each over the part all four cover.
                    double fromX = -(double) (span / ChunkKey.CELLS / 2) * ChunkKey.CELLS * cell;
                    int x = (int) Math.floor((px * 4.0 + 2.0 - blocks / 2.0 - fromX) / cell);
                    int z = (int) Math.floor((pz * 4.0 + 2.0 - blocks / 2.0 - fromX) / cell);
                    if (x < 0 || z < 0 || x >= span || z >= span) {
                        inside = false;
                        break;
                    }
                    here[grid] = highest[grid][x + z * span] >= 0;
                    any |= here[grid];
                }
                if (!inside) {
                    continue;
                }
                points++;
                anyLevel += any ? 1 : 0;
                for (int grid = 0; grid < LayeredLevels.MOST_LEVELS - 1; grid++) {
                    if (here[grid + 1]) {
                        underCloud[grid]++;
                        cloudUnderCloud[grid] += here[grid] ? 1 : 0;
                    } else {
                        underClear[grid]++;
                        cloudUnderClear[grid] += here[grid] ? 1 : 0;
                    }
                }
            }
        }
    }

    private void countClouds(int grid, int span, int cell, int[] lowest, int[] highest, boolean[] body) {
        boolean[] seen = new boolean[span * span];
        ArrayDeque<Integer> open = new ArrayDeque<>();
        for (int start = 0; start < span * span; start++) {
            columns[grid]++;
            if (highest[start] < 0) {
                continue;
            }
            clouded[grid]++;
            if (seen[start]) {
                continue;
            }
            int size = 0;
            int thickest = 0;
            boolean border = false;
            boolean anyBody = false;
            seen[start] = true;
            open.add(start);
            while (!open.isEmpty()) {
                int at = open.poll();
                int x = at % span;
                int z = at / span;
                size++;
                thickest = Math.max(thickest, highest[at] - lowest[at] + 1);
                anyBody |= body[at];
                border |= x == 0 || z == 0 || x == span - 1 || z == span - 1;
                int[] beside = {x > 0 ? at - 1 : -1, x < span - 1 ? at + 1 : -1, z > 0 ? at - span : -1, z < span - 1 ? at + span : -1};
                for (int next : beside) {
                    if (next >= 0 && !seen[next] && highest[next] >= 0) {
                        seen[next] = true;
                        open.add(next);
                    }
                }
            }
            if (border) {
                continue;
            }
            double footprint = size * (double) cell * cell;
            int sizeClass = sizeClass(footprint);
            count[grid][sizeClass]++;
            area[grid][sizeClass] += footprint;
            bodies[grid][sizeClass] += anyBody ? 1 : 0;
            int layerClass = thickest <= 3 ? thickest - 1 : thickest <= 6 ? 3 : 4;
            layers[grid][sizeClass][layerClass]++;
        }
    }

    static int sizeClass(double footprintBlocks) {
        double width = 2.0 * Math.sqrt(footprintBlocks / Math.PI);
        for (int sizeClass = 0; sizeClass < CLASSES; sizeClass++) {
            if (width < CLASS_WIDTHS[sizeClass]) {
                return sizeClass;
            }
        }
        return CLASSES - 1;
    }

    double cover(int grid) {
        return clouded[grid] / (double) columns[grid];
    }

    double skyCover() {
        return anyLevel / (double) points;
    }

    int clouds(int grid) {
        int total = 0;
        for (int each : count[grid]) {
            total += each;
        }
        return total;
    }

    /** The share of a level's clouds in a size class. */
    double share(int grid, int sizeClass) {
        return count[grid][sizeClass] / (double) clouds(grid);
    }

    /** The share of a level's clouded ground that clouds of a size class make. */
    double areaShare(int grid, int sizeClass) {
        double total = 0.0;
        for (double each : area[grid]) {
            total += each;
        }
        return area[grid][sizeClass] / total;
    }

    double meanWidth(int grid, int sizeClass) {
        return count[grid][sizeClass] == 0 ? 0.0 : 2.0 * Math.sqrt(area[grid][sizeClass] / count[grid][sizeClass] / Math.PI);
    }

    /** The share of a size class's clouds on a level that are at least this many steps thick (1 to 5: 1, 2, 3, 4, 7). */
    double atLeast(int grid, int sizeClass, int layerClass) {
        int total = 0;
        int thick = 0;
        for (int each = 0; each < LAYER_NAMES.length; each++) {
            total += layers[grid][sizeClass][each];
            thick += each >= layerClass ? layers[grid][sizeClass][each] : 0;
        }
        return total == 0 ? 0.0 : thick / (double) total;
    }

    /** How likely a level's cloud is under the level above's cloud, against under its clear sky. */
    double crowding(int grid) {
        double under = cloudUnderCloud[grid] / (double) underCloud[grid];
        double clear = cloudUnderClear[grid] / (double) underClear[grid];
        return under / clear;
    }

    @Override
    public String toString() {
        StringBuilder out = new StringBuilder();
        out.append(String.format(Locale.ROOT, "sky with cloud on any level %.4f%n", skyCover()));
        for (int grid = 0; grid < LayeredLevels.MOST_LEVELS; grid++) {
            out.append(String.format(Locale.ROOT, "level %d: cover %.4f, %d clouds%s%n", grid + 1, cover(grid), clouds(grid),
                grid < LayeredLevels.MOST_LEVELS - 1 ? String.format(Locale.ROOT, ", under the level above's cloud %.3f", crowding(grid)) : ""));
            for (int sizeClass = 0; sizeClass < CLASSES; sizeClass++) {
                StringBuilder layerShares = new StringBuilder();
                int total = 0;
                for (int each : layers[grid][sizeClass]) {
                    total += each;
                }
                for (int each = 0; each < LAYER_NAMES.length; each++) {
                    layerShares.append(String.format(Locale.ROOT, " %s:%.3f", LAYER_NAMES[each],
                        total == 0 ? 0.0 : layers[grid][sizeClass][each] / (double) total));
                }
                out.append(String.format(Locale.ROOT, "  %-6s share %.3f of clouds, %.3f of cloud ground, mean width %5.1f, bodies %.3f, layers%s%n",
                    CLASS_NAMES[sizeClass], share(grid, sizeClass), areaShare(grid, sizeClass), meanWidth(grid, sizeClass),
                    count[grid][sizeClass] == 0 ? 0.0 : bodies[grid][sizeClass] / (double) count[grid][sizeClass], layerShares));
            }
        }
        return out.toString();
    }
}
