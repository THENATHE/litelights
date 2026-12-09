package com.thenathe.litelights.render.feature.farterrain.seed;

import com.thenathe.litelights.render.feature.farterrain.land.TileKey;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.LongAdder;

/**
 * Where predicting tiles spends its time, step by step and level by level, counted as the workers
 * go (seedgen-techniques, speed item 0): the noise chunk (density and aquifer set-up), the columns'
 * substances, the seen rows, the carvers, the material rules, the trees, the game's features and
 * the rest (snow, ids, voxels, light). A clock read per step and tile, so it is always on and costs
 * nothing worth measuring; QA reads it from any run. Rough numbers, from whatever else the machine
 * was doing: not a benchmark.
 */
public final class SeedTimings {
    public enum Step {
        NOISE("noise"), COLUMNS("columns"), SEEN_ROWS("seenRows"), CARVERS("carvers"), RULES("rules"), TREES("trees"), FEATURES("features"),
        FINISH("finish");

        final String key;

        Step(String key) {
            this.key = key;
        }
    }

    /** Buckets: one per level, then a level-1 tile made with its children, then one with the game's features. */
    static final int WITH_CHILDREN = TileKey.MAX_LEVEL + 1;
    static final int WITH_FEATURES = TileKey.MAX_LEVEL + 2;
    private static final int BUCKETS = TileKey.MAX_LEVEL + 3;
    private static final int STEPS = Step.values().length;

    private static final LongAdder[] TILES = new LongAdder[BUCKETS];
    private static final LongAdder[] NANOS = new LongAdder[BUCKETS * STEPS];

    static {
        for (int i = 0; i < TILES.length; i++) {
            TILES[i] = new LongAdder();
        }
        for (int i = 0; i < NANOS.length; i++) {
            NANOS[i] = new LongAdder();
        }
    }

    private SeedTimings() {
    }

    /** One tile (or tile family) of a bucket done: its steps' nanoseconds added, and cleared for the next. */
    static void add(int bucket, long[] stepNanos) {
        TILES[bucket].increment();
        for (int step = 0; step < STEPS; step++) {
            if (stepNanos[step] != 0) {
                NANOS[bucket * STEPS + step].add(stepNanos[step]);
                stepNanos[step] = 0;
            }
        }
    }

    /** Per bucket with tiles: how many, and the mean milliseconds a tile spent in each step and in all. */
    public static Map<String, Object> snapshot() {
        Map<String, Object> buckets = new LinkedHashMap<>();
        for (int bucket = 0; bucket < BUCKETS; bucket++) {
            long tiles = TILES[bucket].sum();
            if (tiles == 0) {
                continue;
            }
            Map<String, Object> steps = new LinkedHashMap<>();
            steps.put("tiles", tiles);
            long total = 0;
            for (Step step : Step.values()) {
                long nanos = NANOS[bucket * STEPS + step.ordinal()].sum();
                total += nanos;
                if (nanos != 0) {
                    steps.put(step.key, millis(nanos, tiles));
                }
            }
            steps.put("total", millis(total, tiles));
            buckets.put(bucketName(bucket), steps);
        }
        return buckets;
    }

    /** Starts counting afresh (QA, before the part it wants counted). */
    public static void reset() {
        for (LongAdder tiles : TILES) {
            tiles.reset();
        }
        for (LongAdder nanos : NANOS) {
            nanos.reset();
        }
    }

    private static String bucketName(int bucket) {
        return switch (bucket) {
            case WITH_CHILDREN -> "L1+children";
            case WITH_FEATURES -> "L1+features";
            default -> "L" + bucket;
        };
    }

    private static double millis(long nanos, long tiles) {
        return Double.parseDouble(String.format(Locale.ROOT, "%.2f", nanos / 1.0e6 / tiles));
    }
}
