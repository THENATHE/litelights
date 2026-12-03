package com.thenathe.layeredclouds;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.jspecify.annotations.Nullable;

/**
 * The Layered clouds' bodies: clumps a few steps tall and tall clouds that reach up through the
 * levels, each one connected shape of boxes on the low grid.
 *
 * <p>A body is a stack of tiers. Each tier is a slab a few steps thick whose outline is a ragged
 * ellipse; the next tier up may be narrower or wider and sits a little off the middle of the one
 * below, but always over part of it, so the body steps in and out like stacked slabs and never
 * floats apart. After it is laid out on the grid, anything that doesn't touch the base tier's
 * middle (a stray corner of a ragged outline) is dropped, so every body is exactly one connected
 * piece by construction.
 *
 * <p>Bodies sit on two lattices in cloud space: fair-weather bodies everywhere, and storm bodies,
 * closer together, only where a storm is. How tall a body grows comes from the weather at its
 * middle, read in steps ({@link #LIFT_STEPS}), so a passing storm raises the bodies under it a tier
 * at a time. Bodies are kept between builds and shared between threads.
 */
final class LayeredBodies {
    /** The fair-weather lattice's spacing, in blocks. */
    static final int FAIR_SPACING = 288;
    /** The storm lattice's spacing, in blocks. */
    static final int STORM_SPACING = 176;
    /**
     * Chunks look this far round themselves for bodies, in blocks: a body reaches at most
     * {@link #MOST_EXTENT} from its middle, which is at most a lattice cell from the cell's corner.
     */
    static final int FARTHEST = 360 + FAIR_SPACING;
    /** The weather at a body's middle is read in this many steps, so bodies change a tier at a time. */
    static final int LIFT_STEPS = 12;
    /** A body unused for this many builds is forgotten. */
    private static final int KEPT_FOR = 6;

    private static final int CELL = LayeredLevels.grid(0).cell();

    private final Map<Key, Entry> bodies = new ConcurrentHashMap<>();

    /** One body laid out on the low grid: columns of step bits over a box of cells. */
    record Body(int minX, int minZ, int width, int depth, long[] low, long[] high, int storm, int radiusBlocks) {
        boolean covers(int cellX, int cellZ) {
            return cellX >= minX && cellZ >= minZ && cellX < minX + width && cellZ < minZ + depth;
        }

        int index(int cellX, int cellZ) {
            return (cellX - minX) + (cellZ - minZ) * width;
        }
    }

    private record Key(long seed, boolean storm, int latticeX, int latticeZ, int lift, int darkness, int levels) {
    }

    private static final class Entry {
        final @Nullable Body body;
        volatile long usedInBuild;

        Entry(@Nullable Body body, long usedInBuild) {
            this.body = body;
            this.usedInBuild = usedInBuild;
        }
    }

    /** The body on a lattice cell under this weather, or null where the cell has none. */
    @Nullable Body get(long seed, boolean storm, int latticeX, int latticeZ, LayeredWeather weather, int levels, long build,
                       LayeredWeather.Sample scratch) {
        int spacing = storm ? STORM_SPACING : FAIR_SPACING;
        long cellHash = LayeredNoise.hash(seed, storm ? 0x5704L : 0xFA14L, LayeredNoise.hash(latticeX, latticeZ));
        double middleX = (latticeX + 0.15 + 0.7 * LayeredNoise.unit(LayeredNoise.hash(cellHash, 1))) * spacing;
        double middleZ = (latticeZ + 0.15 + 0.7 * LayeredNoise.unit(LayeredNoise.hash(cellHash, 2))) * spacing;
        weather.sample(middleX, middleZ, scratch);
        int lift = Math.round(scratch.lift * LIFT_STEPS);
        int darkness = Math.round(scratch.storm * LIFT_STEPS);
        double chance = storm ? 0.85 * lift / LIFT_STEPS : 0.42 + 0.25 * lift / LIFT_STEPS;
        if (LayeredNoise.unit(LayeredNoise.hash(cellHash, 3)) >= chance) {
            return null;
        }
        Key key = new Key(seed, storm, latticeX, latticeZ, lift, darkness, levels);
        Entry entry = bodies.get(key);
        if (entry == null) {
            entry = new Entry(make(cellHash, storm, middleX, middleZ, lift / (float) LIFT_STEPS, darkness / (float) LIFT_STEPS, levels), build);
            Entry raced = bodies.putIfAbsent(key, entry);
            if (raced != null) {
                entry = raced;
            }
        }
        entry.usedInBuild = build;
        return entry.body;
    }

    /** Forgets bodies no build has asked for lately (they come back the same if asked again). */
    void forgetUnused(long build) {
        bodies.values().removeIf(entry -> build - entry.usedInBuild > KEPT_FOR);
    }

    int kept() {
        return bodies.size();
    }

    /** A body's tiers, from the base up: its outline (an ellipse with lobes), thickness and place. */
    private record Tier(double middleX, double middleZ, double radius, int bottom, int top, double[] lobes, long seed) {
    }

    static @Nullable Body make(long cellHash, boolean storm, double middleX, double middleZ, float lift, float darkness, int levels) {
        Random random = new Random(cellHash);
        double kind = random.next();
        double radius;
        int fairSteps;
        double liftWeight;
        int topSteps = LayeredLevels.topSteps(levels);
        if (storm) {
            radius = random.between(56.0, 140.0);
            fairSteps = (int) random.between(5.0, 11.0);
            liftWeight = 1.0;
        } else if (kind < 0.5) {
            // Clumps: a slab or two.
            radius = random.between(14.0, 38.0);
            fairSteps = (int) random.between(2.0, 4.99);
            liftWeight = 0.35;
        } else if (kind < 0.8) {
            radius = random.between(32.0, 80.0);
            fairSteps = (int) random.between(4.0, 8.99);
            liftWeight = 0.7;
        } else {
            // Tall clouds, wider than they are tall, reaching up into the middle level in fair weather.
            radius = random.between(70.0, 150.0);
            fairSteps = (int) random.between(9.0, 24.99);
            liftWeight = 1.0;
        }
        // A storm's bodies tower over the fair-weather clouds' top.
        int highest = storm ? LayeredLevels.stormTopSteps(levels) : topSteps;
        double liftTop = highest * random.between(storm ? 0.75 : 0.6, 1.0);
        int steps = (int) Math.round(fairSteps + Math.max(0.0, liftTop - fairSteps) * lift * liftWeight);
        steps = Math.clamp(steps, 1, highest);

        double stretch = random.between(1.0, 1.7);
        double angle = random.between(0.0, Math.PI * 2.0);
        double cos = StrictMath.cos(angle);
        double sin = StrictMath.sin(angle);
        double stretchRoot = Math.sqrt(stretch);

        // A handful of tiers whatever the height (taller bodies have thicker tiers), narrowing
        // toward the top on the whole, with a shelf wider than the tier under it now and then.
        int tierCount = Math.clamp((int) Math.round(steps / random.between(2.5, 4.5)), 1, (int) random.between(4.0, 8.99));
        double topShare = random.between(0.3, 0.62);
        double taper = tierCount > 1 ? Math.pow(topShare, 1.0 / (tierCount - 1)) : 1.0;
        boolean anvil = storm && lift > 0.7f && tierCount >= 4;
        List<Tier> tiers = new ArrayList<>();
        double tierRadius = radius;
        double tierX = middleX;
        double tierZ = middleZ;
        for (int tier = 0; tier < tierCount; tier++) {
            int bottom = steps * tier / tierCount;
            int top = steps * (tier + 1) / tierCount;
            if (top <= bottom) {
                continue;
            }
            tiers.add(new Tier(tierX, tierZ, tierRadius, bottom, top, lobes(random, tierRadius), random.nextLong()));
            double change = taper * (random.next() < 0.25 ? random.between(1.1, 1.35) : random.between(0.85, 1.05));
            if (anvil && tier == tierCount - 2) {
                // A thunderstorm's top spreads into a shelf over the tower.
                change = random.between(1.1, 1.4) * radius / tierRadius;
            }
            double nextRadius = Math.clamp(tierRadius * change, Math.max(10.0, radius * 0.22), radius * 1.4);
            // Off the middle by less than either tier's inner part, so it always sits over the one below.
            double shift = random.between(0.0, 0.35) * Math.min(tierRadius, nextRadius) / stretchRoot;
            double heading = random.between(0.0, Math.PI * 2.0);
            tierX += StrictMath.cos(heading) * shift;
            tierZ += StrictMath.sin(heading) * shift;
            tierRadius = nextRadius;
        }

        double extent = 0.0;
        for (Tier tier : tiers) {
            double offset = Math.hypot(tier.middleX - middleX, tier.middleZ - middleZ);
            extent = Math.max(extent, offset + tier.radius * stretchRoot * (1.0 + LOBE_REACH + OUTLINE_NOISE));
        }
        // Never further than the lattice is searched for bodies, so no chunk misses part of one.
        extent = Math.min(extent, MOST_EXTENT);
        int minX = (int) Math.floor((middleX - extent) / CELL);
        int minZ = (int) Math.floor((middleZ - extent) / CELL);
        int maxX = (int) Math.floor((middleX + extent) / CELL);
        int maxZ = (int) Math.floor((middleZ + extent) / CELL);
        int width = maxX - minX + 1;
        int depth = maxZ - minZ + 1;
        long[] low = new long[width * depth];
        long[] high = new long[width * depth];
        for (Tier tier : tiers) {
            long bits = StepBits.lowRange(tier.bottom, tier.top);
            long bitsHigh = StepBits.highRange(tier.bottom, tier.top);
            double noiseSize = Math.max(CELL * 1.5, tier.radius * 0.3);
            for (int z = 0; z < depth; z++) {
                for (int x = 0; x < width; x++) {
                    double dx = (minX + x + 0.5) * CELL - tier.middleX;
                    double dz = (minZ + z + 0.5) * CELL - tier.middleZ;
                    if (Math.hypot(dx + tier.middleX - middleX, dz + tier.middleZ - middleZ) > extent) {
                        continue;
                    }
                    double distance = outline(tier, dx, dz, cos, sin, stretchRoot);
                    if (distance > 1.0 + OUTLINE_NOISE) {
                        continue;
                    }
                    double noise = LayeredNoise.fractal(tier.seed, dx / noiseSize, dz / noiseSize, 2) * 2.0 - 1.0;
                    if (distance < 1.0 + OUTLINE_NOISE * noise) {
                        low[x + z * width] |= bits;
                        high[x + z * width] |= bitsHigh;
                    }
                }
            }
        }
        // The base tier's middle is always cloud, so there is a piece to keep.
        Tier base = tiers.getFirst();
        int startX = Math.clamp((int) Math.floor(base.middleX / CELL) - minX, 0, width - 1);
        int startZ = Math.clamp((int) Math.floor(base.middleZ / CELL) - minZ, 0, depth - 1);
        low[startX + startZ * width] |= StepBits.lowRange(base.bottom, base.top);
        high[startX + startZ * width] |= StepBits.highRange(base.bottom, base.top);
        keepConnected(low, high, width, depth, startX, startZ, base.bottom);
        int stormLevel = Math.round(darkness * 31.0f);
        return new Body(minX, minZ, width, depth, low, high, stormLevel, (int) Math.ceil(extent));
    }

    /** How far a lobe's middle may stand from its tier's, as a share of the tier's radius. */
    private static final double LOBE_REACH = 0.55;
    /** No body reaches further than this from its middle, in blocks. */
    static final double MOST_EXTENT = 360.0;

    /** Up to three lobes round a tier's ellipse, each {x, z, radius} as shares of the tier's radius. */
    private static double[] lobes(Random random, double radius) {
        int count = (int) random.between(1.0, 3.99);
        double[] lobes = new double[count * 3];
        for (int lobe = 0; lobe < count; lobe++) {
            double heading = random.between(0.0, Math.PI * 2.0);
            double reach = random.between(0.3, LOBE_REACH);
            lobes[lobe * 3] = StrictMath.cos(heading) * reach;
            lobes[lobe * 3 + 1] = StrictMath.sin(heading) * reach;
            lobes[lobe * 3 + 2] = random.between(0.4, 0.7);
        }
        return lobes;
    }

    /**
     * How far a point is from a tier's middle in its own measure, 1 on its outline: the nearest of
     * its ellipse (0.8 of its radius) and its lobes, each lobe overlapping the ellipse so the outline
     * stays one piece.
     */
    private static double outline(Tier tier, double dx, double dz, double cos, double sin, double stretchRoot) {
        double along = (dx * cos + dz * sin) / (tier.radius * stretchRoot);
        double across = (dz * cos - dx * sin) / (tier.radius / stretchRoot);
        double nearest = Math.sqrt(along * along + across * across) / 0.8;
        for (int lobe = 0; lobe < tier.lobes.length; lobe += 3) {
            double a = (along - tier.lobes[lobe]) / tier.lobes[lobe + 2];
            double b = (across - tier.lobes[lobe + 1]) / tier.lobes[lobe + 2];
            nearest = Math.min(nearest, Math.sqrt(a * a + b * b));
        }
        return nearest;
    }

    /** How far a tier's ragged outline wanders in and out, as a share of its radius. */
    static final double OUTLINE_NOISE = 0.3;

    /**
     * Drops every box not joined to the start through faces (up, down or sideways): the body is
     * then one piece.
     */
    static void keepConnected(long[] low, long[] high, int width, int depth, int startX, int startZ, int startStep) {
        int steps = StepBits.STEPS;
        long[] keptLow = new long[low.length];
        long[] keptHigh = new long[high.length];
        ArrayDeque<int[]> open = new ArrayDeque<>();
        open.add(new int[] {startX, startZ, startStep});
        markKept(keptLow, keptHigh, startX + startZ * width, startStep);
        int[][] neighbours = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
        while (!open.isEmpty()) {
            int[] at = open.poll();
            for (int[] step : neighbours) {
                int x = at[0] + step[0];
                int z = at[1] + step[1];
                int y = at[2] + step[2];
                if (x < 0 || z < 0 || x >= width || z >= depth || y < 0 || y >= steps) {
                    continue;
                }
                int index = x + z * width;
                if (!StepBits.has(low[index], high[index], y) || StepBits.has(keptLow[index], keptHigh[index], y)) {
                    continue;
                }
                markKept(keptLow, keptHigh, index, y);
                open.add(new int[] {x, z, y});
            }
        }
        System.arraycopy(keptLow, 0, low, 0, low.length);
        System.arraycopy(keptHigh, 0, high, 0, high.length);
    }

    private static void markKept(long[] low, long[] high, int index, int step) {
        if (step < 64) {
            low[index] |= 1L << step;
        } else {
            high[index] |= 1L << (step - 64);
        }
    }

    /** A small deterministic sequence from a hash, so a body comes out the same on every machine. */
    private static final class Random {
        private long state;

        Random(long seed) {
            state = seed;
        }

        double next() {
            state += 0x9E3779B97F4A7C15L;
            return LayeredNoise.unit(LayeredNoise.mix(state));
        }

        long nextLong() {
            state += 0x9E3779B97F4A7C15L;
            return LayeredNoise.mix(state);
        }

        double between(double low, double high) {
            return low + (high - low) * next();
        }
    }
}
