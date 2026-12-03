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
     * Larger fair-weather clouds reach further ({@link #fairFarthest}).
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

    /** The size settings are part of a fair-weather body's key (a storm body's are 0); how many bodies there are never changes a shape. */
    private record Key(long seed, boolean storm, int latticeX, int latticeZ, int lift, int darkness, int levels, int largest, int variation) {
    }

    private static final class Entry {
        final @Nullable Body body;
        volatile long usedInBuild;

        Entry(@Nullable Body body, long usedInBuild) {
            this.body = body;
            this.usedInBuild = usedInBuild;
        }
    }

    /**
     * The body on a lattice cell under this weather, or null where the cell has none.
     *
     * @param fair    the fair-weather clouds' settings
     * @param amounts what they come to: how likely a fair-weather body of each kind is, against 1.0.0
     */
    @Nullable Body get(long seed, boolean storm, int latticeX, int latticeZ, LayeredWeather weather, int levels, long build,
                       LayeredWeather.Sample scratch, FairClouds fair, FairAmounts amounts) {
        int spacing = storm ? STORM_SPACING : FAIR_SPACING;
        long cellHash = LayeredNoise.hash(seed, storm ? 0x5704L : 0xFA14L, LayeredNoise.hash(latticeX, latticeZ));
        double middleX = (latticeX + 0.15 + 0.7 * LayeredNoise.unit(LayeredNoise.hash(cellHash, 1))) * spacing;
        double middleZ = (latticeZ + 0.15 + 0.7 * LayeredNoise.unit(LayeredNoise.hash(cellHash, 2))) * spacing;
        weather.sample(middleX, middleZ, scratch);
        int lift = Math.round(scratch.lift * LIFT_STEPS);
        int darkness = Math.round(scratch.storm * LIFT_STEPS);
        double chance;
        if (storm) {
            chance = 0.85 * lift / LIFT_STEPS;
        } else {
            // The settings thin or thicken the fair-weather bodies of each kind (the body's rank says which it will be); as a
            // storm lifts them they go back to the weather's own number.
            double asked = Random.firstDraw(cellHash) < TALL_FROM ? amounts.bodies() : amounts.tallBodies();
            chance = 0.42 * (asked + (1.0 - asked) * lift / LIFT_STEPS) + 0.25 * lift / LIFT_STEPS;
        }
        if (LayeredNoise.unit(LayeredNoise.hash(cellHash, 3)) >= chance) {
            return null;
        }
        Key key = storm ? new Key(seed, true, latticeX, latticeZ, lift, darkness, levels, 0, 0)
            : new Key(seed, false, latticeX, latticeZ, lift, darkness, levels, fair.largest(), fair.variation());
        Entry entry = bodies.get(key);
        if (entry == null) {
            entry = new Entry(make(cellHash, storm, middleX, middleZ, lift / (float) LIFT_STEPS, darkness / (float) LIFT_STEPS, levels,
                fair), build);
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

    /** How many columns the kept bodies hold between them (16 bytes each), for the cost probe. */
    long keptColumns() {
        long columns = 0;
        for (Entry entry : bodies.values()) {
            if (entry.body != null) {
                columns += entry.body.low().length;
            }
        }
        return columns;
    }

    /** A body's tiers, from the base up: its outline (an ellipse with lobes), thickness and place. */
    private record Tier(double middleX, double middleZ, double radius, int bottom, int top, double[] lobes, long seed) {
    }

    static @Nullable Body make(long cellHash, boolean storm, double middleX, double middleZ, float lift, float darkness, int levels) {
        return make(cellHash, storm, middleX, middleZ, lift, darkness, levels, FairClouds.AS_ONE_ZERO);
    }

    static @Nullable Body make(long cellHash, boolean storm, double middleX, double middleZ, float lift, float darkness, int levels,
                               FairClouds fair) {
        Random random = new Random(cellHash);
        // The body's rank among all bodies, smallest to largest: clumps, then middling bodies, then the tall clouds.
        double kind = random.next();
        double radius;
        int fairSteps;
        double liftWeight;
        int topSteps = LayeredLevels.topSteps(levels);
        double scale = storm ? 1.0 : sizeScale(kind, fair);
        // A larger body stands taller too, though less than in proportion: wide clouds stay wider than they are tall.
        double heightScale = Math.pow(scale, HEIGHT_POWER);
        if (storm) {
            radius = random.between(56.0, 140.0);
            fairSteps = (int) random.between(5.0, 11.0);
            liftWeight = 1.0;
        } else if (kind < CLUMPS_BELOW) {
            // Clumps: a slab or two.
            radius = random.between(14.0, 38.0) * scale;
            fairSteps = (int) (random.between(2.0, 4.99) * heightScale);
            liftWeight = 0.35;
        } else if (kind < TALL_FROM) {
            radius = random.between(32.0, 80.0) * scale;
            fairSteps = (int) (random.between(4.0, 8.99) * heightScale);
            liftWeight = 0.7;
        } else {
            // Tall clouds, wider than they are tall, reaching up into the middle level in fair weather.
            radius = random.between(70.0, 150.0) * scale;
            fairSteps = (int) (random.between(9.0, 24.99) * heightScale);
            liftWeight = 1.0;
        }
        radius = Math.max(radius, SMALLEST_RADIUS);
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
        extent = Math.min(extent, storm ? MOST_EXTENT : mostExtent(fair));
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
        return trimmed(new Body(minX, minZ, width, depth, low, high, stormLevel, (int) Math.ceil(extent)));
    }

    /**
     * The body in the smallest box of columns that holds all of it: the box it is laid out in allows for the furthest
     * any tier might reach, and a ragged body fills only part of it, so bodies kept between builds take less memory.
     */
    static Body trimmed(Body body) {
        int fromX = body.width();
        int fromZ = body.depth();
        int toX = -1;
        int toZ = -1;
        for (int z = 0; z < body.depth(); z++) {
            for (int x = 0; x < body.width(); x++) {
                int index = x + z * body.width();
                if ((body.low()[index] | body.high()[index]) != 0L) {
                    fromX = Math.min(fromX, x);
                    fromZ = Math.min(fromZ, z);
                    toX = Math.max(toX, x);
                    toZ = Math.max(toZ, z);
                }
            }
        }
        int width = toX - fromX + 1;
        int depth = toZ - fromZ + 1;
        if (width == body.width() && depth == body.depth()) {
            return body;
        }
        long[] low = new long[width * depth];
        long[] high = new long[width * depth];
        for (int z = 0; z < depth; z++) {
            System.arraycopy(body.low(), fromX + (fromZ + z) * body.width(), low, z * width, width);
            System.arraycopy(body.high(), fromX + (fromZ + z) * body.width(), high, z * width, width);
        }
        return new Body(body.minX() + fromX, body.minZ() + fromZ, width, depth, low, high, body.storm(), body.radiusBlocks());
    }

    /** How far a lobe's middle may stand from its tier's, as a share of the tier's radius. */
    private static final double LOBE_REACH = 0.55;
    /** No body of 1.0.0's sizes reaches further than this from its middle, in blocks. */
    static final double MOST_EXTENT = 360.0;
    /** The narrowest a body may be scaled down to, in blocks: a puff of a few boxes. */
    private static final double SMALLEST_RADIUS = 8.0;
    /**
     * How far apart the smallest and largest bodies are pulled at full size variation, as a natural logarithm: the
     * smallest are a fifth of the largest's scale.
     */
    private static final double SIZE_SPREAD = 1.6094379124341003;
    /** The radii each kind of fair-weather body draws from, in blocks at 1.0.0's sizes: clumps, middling, tall. */
    private static final double[][] KIND_RADII = {{14.0, 38.0}, {32.0, 80.0}, {70.0, 150.0}};
    /** The steps of the rank the bodies' mean footprint is summed over. */
    private static final int FOOTPRINT_STEPS = 400;

    /** The rank under which a fair-weather body is a clump. */
    static final double CLUMPS_BELOW = 0.5;
    /** The rank from which a fair-weather body is a tall cloud: the largest bodies are the tall ones. */
    static final double TALL_FROM = 0.8;
    /** How a body's height follows its size: a body twice as wide stands 1.7 times as tall. */
    private static final double HEIGHT_POWER = 0.75;

    /**
     * How many times its 1.0.0 size a fair-weather body of a rank (0 the smallest, 1 the largest) is scaled: the
     * largest setting for every body without variation; with it, the largest bodies keep that scale and the smaller
     * ranks fall away from it, steeply at first, so most bodies are small or middling and a few are very large.
     */
    static double sizeScale(double rank, FairClouds fair) {
        double spread = fair.variation() / 100.0 * SIZE_SPREAD;
        return fair.largest() / 100.0 * Math.exp(-spread * Math.sqrt(Math.max(0.0, 1.0 - rank)));
    }

    /** The furthest a fair-weather body reaches from its middle under these settings, in blocks. */
    static double mostExtent(FairClouds fair) {
        return MOST_EXTENT * Math.max(1.0, fair.largest() / 100.0);
    }

    /** How far round itself a chunk looks for fair-weather bodies under these settings, in blocks. */
    static int fairFarthest(FairClouds fair) {
        return (int) Math.ceil(mostExtent(fair)) + FAIR_SPACING;
    }

    /**
     * How many fair-weather bodies of the tall kind, or of the others, the settings' sizes leave room for, against
     * 1.0.0's: their mean ground (a base's radius squared, over their ranks) at 1.0.0's sizes over the mean under these.
     * Larger bodies are fewer, so the cover stays about the same; exactly 1 with 1.0.0's sizes.
     */
    static double sizeRatio(FairClouds fair, boolean tall) {
        return meanFootprint(FairClouds.AS_ONE_ZERO, tall) / meanFootprint(fair, tall);
    }

    private static double meanFootprint(FairClouds fair, boolean tall) {
        double from = tall ? TALL_FROM : 0.0;
        double to = tall ? 1.0 : TALL_FROM;
        double sum = 0.0;
        for (int step = 0; step < FOOTPRINT_STEPS; step++) {
            double rank = from + (to - from) * (step + 0.5) / FOOTPRINT_STEPS;
            double[] radii = rank < CLUMPS_BELOW ? KIND_RADII[0] : rank < TALL_FROM ? KIND_RADII[1] : KIND_RADII[2];
            // The mean square of a radius drawn evenly between the two.
            double meanSquare = (radii[0] * radii[0] + radii[0] * radii[1] + radii[1] * radii[1]) / 3.0;
            double scale = sizeScale(rank, fair);
            sum += meanSquare * scale * scale;
        }
        return sum / FOOTPRINT_STEPS;
    }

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

        /** What the first {@link #next} of a sequence from this seed is, without making one. */
        static double firstDraw(long seed) {
            return LayeredNoise.unit(LayeredNoise.mix(seed + 0x9E3779B97F4A7C15L));
        }

        double between(double low, double high) {
            return low + (high - low) * next();
        }
    }
}
