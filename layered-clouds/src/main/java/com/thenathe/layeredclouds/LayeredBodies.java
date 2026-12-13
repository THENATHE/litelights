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
 * <p>With 1.4.0's rounded shapes ({@link FairClouds#rounded}) a fair-weather body is built the way a
 * storm's domes are: a broad mound over its base and narrower, taller mounds overlapping on it
 * ({@link #mounds}), each rounded from its rim to a crown, so it bulges and tapers rather than
 * stepping in slabs, at the same size, height and place.
 *
 * <p>Since 1.7.0 a rounded body's surface is then drawn in small steps and its underside given relief
 * ({@link RoundedSurface}): fine billows over the crown, stairs up the rim, and a tall cloud's (and,
 * lighter, a middling body's) underside lifting raggedly toward the outline from the level floor
 * under its thick middle. A storm's domes get the same billows and stairs, every column still on
 * the floor.
 *
 * <p>A storm's own bodies are domes instead ({@link #makeDome}): a few broad, rounded masses
 * overlapping into one lumpy shape, wider than tall, every column standing on the floor.
 *
 * <p>Bodies sit on two lattices in cloud space: fair-weather bodies everywhere, and storm domes,
 * further apart, only where a storm is. How tall a body grows comes from the weather at its
 * middle, read in steps ({@link #LIFT_STEPS}), so a passing storm raises the bodies under it a tier
 * at a time; a lifted fair-weather body stays wider than it is tall. Bodies are kept between builds
 * and shared between threads.
 */
final class LayeredBodies {
    /** The fair-weather lattice's spacing, in blocks. */
    static final int FAIR_SPACING = 288;
    /** The storm domes' lattice spacing, in blocks: neighbouring domes overlap into one mass over a storm's heart. */
    static final int STORM_SPACING = 416;
    /**
     * Chunks look this far round themselves for bodies, in blocks: a body reaches at most
     * {@link #MOST_EXTENT} from its middle, which is at most a lattice cell from the cell's corner.
     * Larger fair-weather clouds reach further ({@link #fairFarthest}).
     */
    static final int FARTHEST = 360 + FAIR_SPACING;
    /** The furthest a storm dome reaches from its middle, in blocks. */
    static final double STORM_EXTENT = 720.0;
    /** Chunks look this far round themselves for storm domes, in blocks. */
    static final int STORM_FARTHEST = (int) STORM_EXTENT + STORM_SPACING;
    /** The weather at a body's middle is read in this many steps, so bodies change a tier at a time. */
    static final int LIFT_STEPS = 12;
    /** How many directions a storm's dome may lean toward: a turn of the wind smaller than this changes nothing. */
    private static final int WIND_DIRECTIONS = 16;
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

    /**
     * The size settings and their meaning are part of a fair-weather body's key (a storm body's are 0 and null); how many
     * bodies there are never changes a shape.
     */
    private record Key(long seed, boolean storm, int latticeX, int latticeZ, int lift, int darkness, int levels, int largest, int variation,
                       FairClouds.@Nullable Shapes shapes, int downwind) {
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
     * @param fair         the fair-weather clouds' settings
     * @param amounts      what they come to: how likely a fair-weather body of each kind is, against 1.0.0
     * @param clearPatches the sky's clear patches, which thin the fair-weather bodies by where their middle lies
     * @param thinning     how the fair-weather bodies thin toward the horizon (since 1.5.0)
     */
    @Nullable Body get(long seed, boolean storm, int latticeX, int latticeZ, LayeredWeather weather, int levels, long build,
                       LayeredWeather.Sample scratch, FairClouds fair, FairAmounts amounts, ClearPatches clearPatches,
                       HorizonThinning thinning) {
        return get(seed, storm, latticeX, latticeZ, weather, levels, build, scratch, fair, amounts, clearPatches, thinning, Crowding.NONE);
    }

    /** @param crowding how much less likely a clump or middling body is under the level above's clouds (since 1.6.0) */
    @Nullable Body get(long seed, boolean storm, int latticeX, int latticeZ, LayeredWeather weather, int levels, long build,
                       LayeredWeather.Sample scratch, FairClouds fair, FairAmounts amounts, ClearPatches clearPatches,
                       HorizonThinning thinning, Crowding crowding) {
        int spacing = storm ? STORM_SPACING : FAIR_SPACING;
        long cellHash = LayeredNoise.hash(seed, storm ? 0x5704L : 0xFA14L, LayeredNoise.hash(latticeX, latticeZ));
        double middleX = (latticeX + 0.15 + 0.7 * LayeredNoise.unit(LayeredNoise.hash(cellHash, 1))) * spacing;
        double middleZ = (latticeZ + 0.15 + 0.7 * LayeredNoise.unit(LayeredNoise.hash(cellHash, 2))) * spacing;
        weather.sample(middleX, middleZ, scratch);
        int lift = Math.round(scratch.lift * LIFT_STEPS);
        int darkness = Math.round(scratch.storm * LIFT_STEPS);
        double chance;
        if (storm) {
            // Any storm raises a few domes, the most over its heart.
            chance = 0.95 * Math.sqrt(lift / (double) LIFT_STEPS);
        } else {
            // The settings thin or thicken the fair-weather bodies of each kind (the body's rank says which it will be); as a
            // storm lifts them they go back to the weather's own number.
            boolean tall = Random.firstDraw(cellHash) >= TALL_FROM;
            double asked = tall ? amounts.tallBodies() : amounts.bodies();
            asked *= clearPatches.keep(middleX, middleZ);
            // A little fewer under the level above's clouds, so the levels stack less; the tall clouds are left as they are.
            if (!tall) {
                asked *= crowding.keep(middleX, middleZ, scratch.deck);
            }
            // Far off, fewer of them: whole bodies go, the furthest the likeliest. Only fair weather's: a storm's own
            // bodies are never thinned, and a body a storm lifts goes back to the weather's own number as it lifts.
            asked *= thinning.keepBody(middleX, middleZ);
            chance = 0.42 * (asked + (1.0 - asked) * lift / LIFT_STEPS) + 0.25 * lift / LIFT_STEPS;
        }
        if (LayeredNoise.unit(LayeredNoise.hash(cellHash, 3)) >= chance) {
            return null;
        }
        // A storm's dome leans and spreads its anvil downwind, the wind's direction read in sixteenths of a turn.
        int downwind = storm ? Math.floorMod((int) Math.round(weather.downwind() / (Math.PI * 2.0) * WIND_DIRECTIONS), WIND_DIRECTIONS) : 0;
        Key key = storm ? new Key(seed, true, latticeX, latticeZ, lift, darkness, levels, 0, 0, null, downwind)
            : new Key(seed, false, latticeX, latticeZ, lift, darkness, levels, fair.largest(), fair.variation(), fair.shapes(), 0);
        Entry entry = bodies.get(key);
        if (entry == null) {
            Body made;
            if (storm) {
                double maturity = LayeredNoise.value(LayeredNoise.hash(seed, 0x3A7), middleX / MATURITY_SIZE, middleZ / MATURITY_SIZE);
                made = makeDome(cellHash, middleX, middleZ, lift / (float) LIFT_STEPS, darkness / (float) LIFT_STEPS, levels, maturity,
                    downwind * Math.PI * 2.0 / WIND_DIRECTIONS);
            } else {
                made = make(cellHash, false, middleX, middleZ, lift / (float) LIFT_STEPS, darkness / (float) LIFT_STEPS, levels, fair);
            }
            entry = new Entry(made, build);
            Entry raced = bodies.putIfAbsent(key, entry);
            if (raced != null) {
                entry = raced;
            }
        }
        entry.usedInBuild = build;
        return entry.body;
    }

    /**
     * How much likelier, or less likely, a fair-weather body is at its middle for the clouds of the level above it, as a
     * multiple of its chance (since 1.6.0, {@link LayeredField#crowding}).
     */
    @FunctionalInterface
    interface Crowding {
        Crowding NONE = (x, z, deck) -> 1.0;

        double keep(double x, double z, float deck);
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

    /** A storm's dome ({@link #makeDome}), or a fair-weather body: a stack of tiers. */
    static @Nullable Body make(long cellHash, boolean storm, double middleX, double middleZ, float lift, float darkness, int levels,
                               FairClouds fair) {
        if (storm) {
            return makeDome(cellHash, middleX, middleZ, lift, darkness, levels);
        }
        Random random = new Random(cellHash);
        // The body's rank among all bodies, smallest to largest: clumps, then middling bodies, then the tall clouds.
        double kind = random.next();
        double radius;
        int fairSteps;
        double liftWeight;
        int topSteps = LayeredLevels.topSteps(levels);
        double scale = sizeScale(kind, fair);
        // A larger body stands taller too, though less than in proportion: wide clouds stay wider than they are tall.
        double heightScale = Math.pow(scale, HEIGHT_POWER) * tallerFor(kind, fair);
        double[][] radii = kindRadii(fair);
        if (kind < clumpsBelow(fair)) {
            // Clumps: a slab or two.
            radius = random.between(radii[0][0], radii[0][1]) * scale;
            fairSteps = (int) (random.between(2.0, 4.99) * heightScale);
            liftWeight = 0.35;
        } else if (kind < TALL_FROM) {
            radius = random.between(radii[1][0], radii[1][1]) * scale;
            double[] steps = fair.rounded() ? ROUNDED_MIDDLING_STEPS : MIDDLING_STEPS;
            fairSteps = (int) (random.between(steps[0], steps[1]) * heightScale);
            liftWeight = 0.7;
        } else {
            // Tall clouds, wider than they are tall, reaching up into the middle level in fair weather.
            radius = random.between(70.0, 150.0) * scale;
            fairSteps = (int) (random.between(9.0, 24.99) * heightScale);
            liftWeight = 1.0;
        }
        radius = Math.max(radius, fair.rounded() ? ROUNDED_SMALLEST_RADIUS : SMALLEST_RADIUS);
        int highest = topSteps;
        double liftTop = highest * random.between(0.6, 1.0);
        // Lifted by a storm, a fair-weather body grows up to a share of its width, not into a tower.
        liftTop = Math.min(liftTop, Math.max(fairSteps, radius * LIFTED_HEIGHT_SHARE / LayeredLevels.STEP));
        int steps = (int) Math.round(fairSteps + Math.max(0.0, liftTop - fairSteps) * lift * liftWeight);
        steps = Math.clamp(steps, 1, highest);

        double stretch = random.between(1.0, 1.7);
        double angle = random.between(0.0, Math.PI * 2.0);
        double cos = StrictMath.cos(angle);
        double sin = StrictMath.sin(angle);
        double stretchRoot = Math.sqrt(stretch);

        boolean rounded = fair.rounded();
        List<Tier> tiers = rounded ? mounds(random, steps, radius, middleX, middleZ, stretchRoot)
            : steppedTiers(random, steps, radius, middleX, middleZ, stretchRoot);

        double extent = 0.0;
        for (Tier tier : tiers) {
            double offset = Math.hypot(tier.middleX - middleX, tier.middleZ - middleZ);
            extent = Math.max(extent, offset + tier.radius * stretchRoot * (1.0 + LOBE_REACH + OUTLINE_NOISE));
        }
        // Never further than the lattice is searched for bodies, so no chunk misses part of one.
        extent = Math.min(extent, mostExtent(fair));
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
            double noiseSize = rounded ? Math.max(CELL * ROUNDED_OUTLINE_CELLS, tier.radius * ROUNDED_OUTLINE_SIZE)
                : Math.max(CELL * 1.5, tier.radius * 0.3);
            MoundProfile profile = rounded ? MoundProfile.of(tier, steps) : null;
            // Only the columns the tier can reach: past them the outline test below always fails.
            double reach = tier.radius * stretchRoot * (1.0 + LOBE_REACH + OUTLINE_NOISE);
            int fromX = Math.max(0, (int) Math.floor((tier.middleX - reach) / CELL) - minX);
            int toX = Math.min(width - 1, (int) Math.floor((tier.middleX + reach) / CELL) - minX);
            int fromZ = Math.max(0, (int) Math.floor((tier.middleZ - reach) / CELL) - minZ);
            int toZ = Math.min(depth - 1, (int) Math.floor((tier.middleZ + reach) / CELL) - minZ);
            for (int z = fromZ; z <= toZ; z++) {
                for (int x = fromX; x <= toX; x++) {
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
                    double edge = 1.0 + OUTLINE_NOISE * noise;
                    if (distance >= edge) {
                        continue;
                    }
                    if (profile != null) {
                        int top = profile.top(distance / edge, dx + tier.middleX, dz + tier.middleZ);
                        low[x + z * width] |= StepBits.lowRange(tier.bottom, top);
                        high[x + z * width] |= StepBits.highRange(tier.bottom, top);
                    } else {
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
        if (rounded) {
            // Since 1.7.0: drawn in the same small steps as every other cloud, and the tall clouds' and (lighter) the
            // middling bodies' undersides with relief.
            double relief = kind >= TALL_FROM ? 1.0 : kind >= clumpsBelow(fair) ? RoundedSurface.MIDDLING_RELIEF : 0.0;
            RoundedSurface.shape(low, high, width, depth, minX, minZ, relief, radius, LayeredNoise.hash(cellHash, 0x5EAF));
        }
        int stormLevel = Math.round(darkness * 31.0f);
        return trimmed(new Body(minX, minZ, width, depth, low, high, stormLevel, (int) Math.ceil(extent)));
    }

    /**
     * 1.3.0's tiers: a handful whatever the height (taller bodies have thicker tiers), narrowing toward the top on the
     * whole, with a shelf wider than the tier under it now and then.
     */
    private static List<Tier> steppedTiers(Random random, int steps, double radius, double middleX, double middleZ, double stretchRoot) {
        int tierCount = Math.clamp((int) Math.round(steps / random.between(2.5, 4.5)), 1, (int) random.between(4.0, 8.99));
        double topShare = random.between(0.3, 0.62);
        double taper = tierCount > 1 ? Math.pow(topShare, 1.0 / (tierCount - 1)) : 1.0;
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
            double nextRadius = Math.clamp(tierRadius * change, Math.max(10.0, radius * 0.22), radius * 1.4);
            // Off the middle by less than either tier's inner part, so it always sits over the one below.
            double shift = random.between(0.0, 0.35) * Math.min(tierRadius, nextRadius) / stretchRoot;
            double heading = random.between(0.0, Math.PI * 2.0);
            tierX += StrictMath.cos(heading) * shift;
            tierZ += StrictMath.sin(heading) * shift;
            tierRadius = nextRadius;
        }
        return tiers;
    }

    /**
     * A rounded body's mounds, as tiers that all stand on its floor: a broad, low one over the whole base, then narrower
     * and taller ones in turn, each over part of the one before, the last as tall as the body. Their radii follow a taper
     * that bulges, staying broad low down and drawing in faster toward the top, each nudged in or out a little; drawn as
     * rounded mounds ({@link MoundProfile}) they overlap into one lumpy shape, as a storm's domes do.
     */
    private static List<Tier> mounds(Random random, int steps, double radius, double middleX, double middleZ, double stretchRoot) {
        int count = 1 + (int) Math.round(Math.min(MOST_MOUNDS - 1, steps / random.between(LEAST_MOUND_STEPS, MOST_MOUND_STEPS)));
        double baseShare = random.between(LEAST_BASE_SHARE, MOST_BASE_SHARE);
        double topShare = random.between(LEAST_TOP_SHARE, MOST_TOP_SHARE);
        double bulge = random.between(LEAST_BULGE, MOST_BULGE);
        List<Tier> mounds = new ArrayList<>();
        int baseTop = Math.max(1, (int) Math.round(steps * (count > 1 ? baseShare : 1.0)));
        mounds.add(new Tier(middleX, middleZ, radius, 0, baseTop, lobes(random, radius), random.nextLong()));
        for (int mound = 1; mound < count; mound++) {
            double along = mound / (count - 1.0);
            double share = 1.0 - (1.0 - topShare) * Math.pow(along, bulge);
            double moundRadius = Math.max(radius * share * random.between(0.85, 1.05), Math.min(radius, SMALLEST_RADIUS));
            double height = baseShare + (1.0 - baseShare) * along;
            int top = mound == count - 1 ? steps : Math.max(1, (int) Math.round(steps * height * random.between(0.9, 1.0)));
            // Off the base's middle by part of what the base has to spare, so every mound stands over the base.
            double shift = random.between(0.0, MOUND_SHIFT) * Math.max(0.0, radius - moundRadius) / stretchRoot;
            double heading = random.between(0.0, Math.PI * 2.0);
            mounds.add(new Tier(middleX + StrictMath.cos(heading) * shift, middleZ + StrictMath.sin(heading) * shift, moundRadius, 0, top,
                lobes(random, moundRadius), random.nextLong()));
        }
        return mounds;
    }

    /** How many steps of height each mound past the base adds on average, drawn between these. */
    private static final double LEAST_MOUND_STEPS = 4.5;
    private static final double MOST_MOUND_STEPS = 7.0;
    private static final int MOST_MOUNDS = 6;
    /** How tall the base mound stands, as a share of the body's height, drawn between these. */
    private static final double LEAST_BASE_SHARE = 0.35;
    private static final double MOST_BASE_SHARE = 0.6;
    /** How wide the topmost mound is, as a share of the base's radius, drawn between these: wide enough to dome, not peak. */
    private static final double LEAST_TOP_SHARE = 0.45;
    private static final double MOST_TOP_SHARE = 0.7;
    /**
     * How a rounded body's mounds draw in toward its top: their radius falls with their place in the stack to this power,
     * so above 1 the body's sides bulge out over a straight taper; a draw between the two.
     */
    private static final double LEAST_BULGE = 1.4;
    private static final double MOST_BULGE = 2.4;
    /** How far off the base's middle a mound may stand, as a share of how much narrower than the base it is. */
    private static final double MOUND_SHIFT = 0.6;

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

    /** The most a storm lifts a fair-weather body, as a share of its radius: it stays wider than it is tall. */
    private static final double LIFTED_HEIGHT_SHARE = 0.55;

    /**
     * A storm's dome: a broad, rounded mass standing on the floor, so it rises out of the storm's deck as one piece.
     * About half as tall as 1.1.0's towers stood, and still clearly wider than tall: under a rain core (lift a half) the
     * mass is about 155 to 240 blocks in radius and about 125 blocks high on average, as in 1.2.0 and a little over half
     * its tower; a thunderstorm's is about 210 to 325 in radius and 215 high, half its tower, broader and over one and a
     * half times as tall, so the two read apart.
     *
     * <p>Since 1.5.0 the mass is a low, broad base with towers standing on it, so from the side a storm is a skyline of
     * towers of different heights over its deck and from above an irregular mass rather than one round crown:
     * <ul>
     *   <li>How far the storm has grown there (its maturity, a slow noise across the sky, so the domes of one storm differ
     *   and neighbours rise alike) sets the tallest tower, from four fifths of the dome's height to a fifth over it, and
     *   how tall the others stand: some low, a few near the tallest.</li>
     *   <li>A tower needs more lift the taller it is, so toward a storm's weak edge the towers go before the base, and
     *   the base before the deck.</li>
     *   <li>Each tower's upper part leans downwind in proportion to its height.</li>
     *   <li>Where a thunderstorm has matured, a thin, wide anvil spreads over the tallest tower's top, reaching out
     *   downwind past the mass, flat underneath; the only part of a dome that does not stand on the floor.</li>
     * </ul>
     *
     * @param lift how far the storm lifts the clouds at the dome's middle: a rain core half way, a thunderstorm all the way
     */
    static @Nullable Body makeDome(long cellHash, double middleX, double middleZ, float lift, float darkness, int levels) {
        double maturity = LayeredNoise.unit(LayeredNoise.hash(cellHash, 0x3A7));
        return makeDome(cellHash, middleX, middleZ, lift, darkness, levels, maturity, LayeredWeather.DEFAULT_DOWNWIND);
    }

    /**
     * @param maturity how far the storm has grown at the dome's middle, 0 to 1
     * @param downwind where the wind blows, in radians from +x toward +z
     */
    static @Nullable Body makeDome(long cellHash, double middleX, double middleZ, float lift, float darkness, int levels,
                                   double maturity, double downwind) {
        Random random = new Random(cellHash);
        float lifted = Math.clamp(lift, 0.0f, 1.0f);
        // Up to a rain core's lift (a half) a dome is as 1.2.0 made it; past it, toward a thunderstorm's, it grows further
        // in both ways, its height the more: half of the 1.1.0 thunder towers' height at a full lift.
        double growth = DOME_BASE_SCALE + DOME_LIFT_SCALE * lifted;
        double thunder = Math.clamp((lifted - 0.5) / 0.5, 0.0, 1.0);
        thunder = thunder * thunder * (3.0 - 2.0 * thunder);
        double widthGrowth = growth + DOME_THUNDER_WIDTH * thunder;
        double heightGrowth = growth * growth + DOME_THUNDER_HEIGHT * thunder;
        double baseRadius = random.between(150.0, 230.0);
        double radius = baseRadius * widthGrowth;
        double heightShare = random.between(0.5, 0.68);
        double ceiling = LayeredLevels.stormTopSteps(levels) * LayeredLevels.STEP;
        double height = Math.min(baseRadius * heightShare * heightGrowth, ceiling);
        height = Math.max(height, LayeredLevels.STEP * 4.0);
        double stretch = random.between(1.0, 1.5);
        double angle = random.between(0.0, Math.PI * 2.0);
        double cos = StrictMath.cos(angle);
        double sin = StrictMath.sin(angle);
        double stretchRoot = Math.sqrt(stretch);
        double windX = StrictMath.cos(downwind);
        double windZ = StrictMath.sin(downwind);

        double tallest = Math.min(height * (LEAST_MATURE_HEIGHT + (MOST_MATURE_HEIGHT - LEAST_MATURE_HEIGHT) * maturity), ceiling);
        List<Mound> mounds = new ArrayList<>();
        // The base: broad and low, the storm's mass under its towers.
        mounds.add(new Mound(middleX, middleZ, radius, height * random.between(LEAST_DOME_BASE, MOST_DOME_BASE), 0.0));
        int towers = 1 + (int) random.between(2.0, 5.99);
        long towerSeed = random.nextLong();
        for (int tower = 0; tower < towers; tower++) {
            double heading = random.between(0.0, Math.PI * 2.0);
            double towerRadius;
            double reach;
            double towerHeight;
            if (tower == 0) {
                // The tallest, near the middle.
                reach = random.between(0.0, 0.2) * radius;
                towerRadius = random.between(0.5, 0.65) * radius;
                towerHeight = tallest;
            } else {
                reach = random.between(0.3, 0.75) * radius;
                towerRadius = random.between(0.28, 0.48) * radius;
                double towerX = middleX + StrictMath.cos(heading) * reach;
                double towerZ = middleZ + StrictMath.sin(heading) * reach;
                // Some low, a few near the tallest: the storm's maturity there, half its own and half the dome's.
                double near = LayeredNoise.value(towerSeed, towerX / TOWER_MATURITY_SIZE, towerZ / TOWER_MATURITY_SIZE);
                towerHeight = tallest * (LEAST_TOWER_SHARE + (MOST_TOWER_SHARE - LEAST_TOWER_SHARE) * (0.5 * maturity + 0.5 * near));
            }
            // The taller the tower, the more lift it needs: a weak edge keeps its base and loses its towers.
            if (lifted < TOWER_LIFT_FROM + TOWER_LIFT_PER_HEIGHT * towerHeight / height) {
                continue;
            }
            mounds.add(new Mound(middleX + StrictMath.cos(heading) * reach, middleZ + StrictMath.sin(heading) * reach, towerRadius,
                towerHeight, TOWER_LEAN));
        }
        Mound main = mounds.size() > 1 && mounds.get(1).height == tallest ? mounds.get(1) : null;
        Anvil anvil = main != null ? Anvil.of(random, main, thunder * matured(maturity), windX, windZ) : null;
        long outlineSeed = random.nextLong();
        long crownSeed = random.nextLong();
        // The towers reach 1.25 radii out at most, the base one, and a ragged outline 1 / (1 - noise) further.
        double extent = radius * stretchRoot * 1.25 / (1.0 - DOME_OUTLINE_NOISE);
        if (anvil != null) {
            extent = Math.max(extent, anvil.reach(middleX, middleZ));
        }
        extent = Math.min(extent, STORM_EXTENT);
        int minX = (int) Math.floor((middleX - extent) / CELL);
        int minZ = (int) Math.floor((middleZ - extent) / CELL);
        int width = (int) Math.floor((middleX + extent) / CELL) - minX + 1;
        int depth = (int) Math.floor((middleZ + extent) / CELL) - minZ + 1;
        long[] low = new long[width * depth];
        long[] high = new long[width * depth];
        int[] tops = new int[width * depth];
        double outlineSize = Math.max(CELL * 3.0, radius * 0.35);
        double crownSize = Math.max(CELL * 2.0, radius * 0.18);
        int mostSteps = Math.min(LayeredLevels.stormTopSteps(levels), StepBits.STEPS);
        for (int z = 0; z < depth; z++) {
            for (int x = 0; x < width; x++) {
                double pointX = (minX + x + 0.5) * CELL;
                double pointZ = (minZ + z + 0.5) * CELL;
                if (Math.hypot(pointX - middleX, pointZ - middleZ) > extent) {
                    continue;
                }
                // The outline wanders in and out with the noise, so no dome is a clean circle.
                double ragged = 1.0 + DOME_OUTLINE_NOISE * (LayeredNoise.fractal(outlineSeed, pointX / outlineSize, pointZ / outlineSize, 2)
                    * 2.0 - 1.0);
                double top = 0.0;
                for (Mound mound : mounds) {
                    double moundTop = mound.top(pointX, pointZ, cos, sin, stretchRoot, ragged);
                    if (mound.lean > 0.0 && moundTop > 0.0) {
                        // Its upper part leans downwind: read the mound as it stands further upwind, the more the higher.
                        double shift = mound.lean * moundTop;
                        moundTop = mound.top(pointX - windX * shift, pointZ - windZ * shift, cos, sin, stretchRoot, ragged);
                    }
                    top = Math.max(top, moundTop);
                }
                if (top <= 0.0) {
                    continue;
                }
                // Lumps on the crown, a step or two up and down.
                top += (LayeredNoise.fractal(crownSeed, pointX / crownSize, pointZ / crownSize, 2) - 0.5) * height * 0.16;
                int steps = Math.clamp((int) Math.round(top / LayeredLevels.STEP), 1, mostSteps);
                tops[x + z * width] = steps;
                low[x + z * width] = StepBits.lowRange(0, steps);
                high[x + z * width] = StepBits.highRange(0, steps);
            }
        }
        // The middle always holds cloud, so there is a piece to keep.
        int startX = Math.clamp((int) Math.floor(middleX / CELL) - minX, 0, width - 1);
        int startZ = Math.clamp((int) Math.floor(middleZ / CELL) - minZ, 0, depth - 1);
        if (tops[startX + startZ * width] == 0) {
            int middleSteps = Math.clamp((int) Math.round(mounds.getFirst().height / LayeredLevels.STEP), 1, mostSteps);
            tops[startX + startZ * width] = middleSteps;
            low[startX + startZ * width] = StepBits.lowRange(0, middleSteps);
            high[startX + startZ * width] = StepBits.highRange(0, middleSteps);
        }
        // Since 1.7.0: in the same small steps as every other cloud, still standing on the floor.
        RoundedSurface.shape(low, high, width, depth, minX, minZ, 0.0, radius, LayeredNoise.hash(cellHash, 0xD0E5));
        for (int index = 0; index < tops.length; index++) {
            tops[index] = (low[index] | high[index]) == 0L ? 0 : StepBits.highest(low[index], high[index]) + 1;
        }
        keepJoinedColumns(low, high, width, depth, startX, startZ);
        if (anvil != null) {
            anvil.spread(low, high, tops, minX, minZ, width, depth, mostSteps);
        }
        int stormLevel = Math.round(darkness * 31.0f);
        return trimmed(new Body(minX, minZ, width, depth, low, high, stormLevel, (int) Math.ceil(extent)));
    }

    /** How far a thunderstorm has matured into an anvil, 0 to 1, from the storm's maturity. */
    private static double matured(double maturity) {
        double past = Math.clamp((maturity - ANVIL_MATURITY_FROM) / (1.0 - ANVIL_MATURITY_FROM), 0.0, 1.0);
        return past * past * (3.0 - 2.0 * past);
    }

    /**
     * One rounded mass of a storm's dome, standing on the floor: its middle, radius and height in blocks, and how far
     * its upper part leans downwind per block of height.
     */
    private record Mound(double middleX, double middleZ, double radius, double height, double lean) {
        /** How high the mound stands over a point, in blocks, or 0 off it. */
        double top(double pointX, double pointZ, double cos, double sin, double stretchRoot, double ragged) {
            double dx = pointX - middleX;
            double dz = pointZ - middleZ;
            double along = (dx * cos + dz * sin) / (radius * stretchRoot);
            double across = (dz * cos - dx * sin) / (radius / stretchRoot);
            double distance = Math.sqrt(along * along + across * across) * ragged;
            if (distance >= 1.0) {
                return 0.0;
            }
            // A rounded crown: steep at the rim, broad and gently curved on top.
            return height * Math.pow(1.0 - distance * distance, 0.55);
        }
    }

    /**
     * A mature thunderstorm's anvil: a thin, wide plate at the top of its tallest tower, drawn out downwind and reaching
     * past the mass there, flat underneath and a little thicker toward its middle.
     */
    private record Anvil(double middleX, double middleZ, double along, double across, double windX, double windZ, int thickness,
                         double topBlocks, long seed) {
        static @Nullable Anvil of(Random random, Mound tower, double matured, double windX, double windZ) {
            // Drawn whatever happens next, so the dome's later draws don't depend on it.
            double size = random.between(ANVIL_LEAST_SIZE, ANVIL_MOST_SIZE);
            double reach = random.between(ANVIL_LEAST_REACH, ANVIL_MOST_REACH);
            long seed = random.nextLong();
            if (matured < ANVIL_FROM) {
                return null;
            }
            double radius = tower.radius * size * (0.7 + 0.3 * matured);
            // Its middle over the tower's leaning top, then further downwind.
            double shift = tower.lean * tower.height + radius * reach;
            int thickness = 2 + (int) Math.round(2.0 * matured);
            return new Anvil(tower.middleX + windX * shift, tower.middleZ + windZ * shift, radius * ANVIL_STRETCH,
                radius / ANVIL_STRETCH, windX, windZ, thickness, tower.height, seed);
        }

        /** The furthest the plate reaches from a point, in blocks. */
        double reach(double fromX, double fromZ) {
            return Math.hypot(middleX - fromX, middleZ - fromZ) + along * (1.0 + DOME_OUTLINE_NOISE);
        }

        /**
         * Lays the plate over the dome's columns ({@code tops}, each standing on the floor) and keeps the part joined to a
         * column that reaches it, so the dome stays one piece.
         */
        void spread(long[] low, long[] high, int[] tops, int minX, int minZ, int width, int depth, int mostSteps) {
            int top = Math.clamp((int) Math.round(topBlocks / LayeredLevels.STEP), thickness + 1, mostSteps);
            int bottom = top - thickness;
            boolean[] plate = new boolean[low.length];
            double noiseSize = Math.max(CELL * 3.0, across * 0.5);
            for (int z = 0; z < depth; z++) {
                for (int x = 0; x < width; x++) {
                    double dx = (minX + x + 0.5) * CELL - middleX;
                    double dz = (minZ + z + 0.5) * CELL - middleZ;
                    double a = (dx * windX + dz * windZ) / along;
                    double b = (dz * windX - dx * windZ) / across;
                    double ragged = 1.0 + DOME_OUTLINE_NOISE * (LayeredNoise.fractal(seed, dx / noiseSize, dz / noiseSize, 2) * 2.0 - 1.0);
                    plate[x + z * width] = Math.sqrt(a * a + b * b) * ragged < 1.0;
                }
            }
            // Only the plate joined, through the plate, to a column that reaches its underside.
            boolean[] joined = new boolean[low.length];
            int[] open = new int[low.length];
            int count = 0;
            for (int index = 0; index < low.length; index++) {
                if (plate[index] && tops[index] > bottom && (low[index] | high[index]) != 0L) {
                    joined[index] = true;
                    open[count++] = index;
                }
            }
            while (count > 0) {
                int index = open[--count];
                int x = index % width;
                int z = index / width;
                int[] beside = {x > 0 ? index - 1 : -1, x < width - 1 ? index + 1 : -1, z > 0 ? index - width : -1,
                    z < depth - 1 ? index + width : -1};
                for (int next : beside) {
                    if (next >= 0 && plate[next] && !joined[next]) {
                        joined[next] = true;
                        open[count++] = next;
                    }
                }
            }
            for (int index = 0; index < low.length; index++) {
                if (joined[index]) {
                    low[index] |= StepBits.lowRange(bottom, top);
                    high[index] |= StepBits.highRange(bottom, top);
                }
            }
        }
    }

    /**
     * The tallest tower's height against the dome's, from a storm only beginning to grow (maturity 0) to a full-grown
     * one (1): on average the dome's height, so storms stand as tall as before on the whole.
     */
    private static final double LEAST_MATURE_HEIGHT = 0.8;
    private static final double MOST_MATURE_HEIGHT = 1.2;
    /** The base's height against the dome's, drawn between these: the storm's mass under its towers. */
    private static final double LEAST_DOME_BASE = 0.3;
    private static final double MOST_DOME_BASE = 0.42;
    /** A tower past the tallest stands this share of it where the storm is least grown, up to the other where most. */
    private static final double LEAST_TOWER_SHARE = 0.4;
    private static final double MOST_TOWER_SHARE = 1.0;
    /** The size of the storm's maturity noise at the dome's middle, and of the finer one that sets each tower apart, in blocks. */
    static final double MATURITY_SIZE = 1_400.0;
    private static final double TOWER_MATURITY_SIZE = 380.0;
    /**
     * The lift a tower needs: this much, and this much more per dome's height it stands. A rain core (a half) keeps every
     * tower; at a quarter only the lowest stand on the base.
     */
    private static final double TOWER_LIFT_FROM = 0.1;
    private static final double TOWER_LIFT_PER_HEIGHT = 0.3;
    /** How far a tower's upper part leans downwind, in blocks per block of height. */
    private static final double TOWER_LEAN = 0.3;
    /** From this maturity a thunderstorm begins to spread an anvil, and from this share of full growth one is drawn. */
    private static final double ANVIL_MATURITY_FROM = 0.35;
    private static final double ANVIL_FROM = 0.25;
    /** An anvil's radius against its tower's, drawn between these, and how much longer downwind than across it is. */
    private static final double ANVIL_LEAST_SIZE = 1.3;
    private static final double ANVIL_MOST_SIZE = 1.6;
    private static final double ANVIL_STRETCH = 1.3;
    /** How far past the tower's top the anvil's middle stands downwind, as a share of its radius, drawn between these. */
    private static final double ANVIL_LEAST_REACH = 0.3;
    private static final double ANVIL_MOST_REACH = 0.45;

    /** A storm dome's scale with no lift, and how much a full lift adds to it, as in 1.2.0. */
    private static final double DOME_BASE_SCALE = 0.85;
    private static final double DOME_LIFT_SCALE = 0.4;
    /**
     * What a thunderstorm's lift adds past a rain core's, to the width scale (1.25 to 1.41 at a full lift) and the height
     * scale (1.56 to 1.875): measured against the 1.1.0 towers (a full lift 432 blocks high on average, StormDomesTest),
     * half of theirs. Under a rain core the domes keep 1.2.0's height, a little over half of the rain towers' 231.
     */
    private static final double DOME_THUNDER_WIDTH = 0.16;
    private static final double DOME_THUNDER_HEIGHT = 0.3125;

    /** How far a dome's ragged outline wanders in and out, as a share of its radius. */
    private static final double DOME_OUTLINE_NOISE = 0.22;

    /**
     * Drops every column not joined to the start through the sides of columns: for a body whose every column stands
     * on the floor, the columns joined that way are the one connected piece.
     */
    static void keepJoinedColumns(long[] low, long[] high, int width, int depth, int startX, int startZ) {
        boolean[] kept = new boolean[low.length];
        int[] open = new int[low.length];
        int count = 0;
        open[count++] = startX + startZ * width;
        kept[startX + startZ * width] = true;
        while (count > 0) {
            int index = open[--count];
            int x = index % width;
            int z = index / width;
            int[] beside = {x > 0 ? index - 1 : -1, x < width - 1 ? index + 1 : -1, z > 0 ? index - width : -1,
                z < depth - 1 ? index + width : -1};
            for (int next : beside) {
                if (next >= 0 && !kept[next] && (low[next] | high[next]) != 0L) {
                    kept[next] = true;
                    open[count++] = next;
                }
            }
        }
        for (int index = 0; index < low.length; index++) {
            if (!kept[index]) {
                low[index] = 0L;
                high[index] = 0L;
            }
        }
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
    /**
     * Since 1.6.0, with the rounded shapes: the clumps and middling bodies are broader, the tall clouds as they were. Fewer
     * bodies of the larger sizes cover what the smaller ones did ({@link #sizeRatio}).
     */
    private static final double[][] ROUNDED_KIND_RADII = {{20.0, 46.0}, {40.0, 96.0}, KIND_RADII[2]};
    /** The narrowest a rounded body may be (since 1.6.0), in blocks: no more puffs of a box or two. */
    private static final double ROUNDED_SMALLEST_RADIUS = 14.0;
    /** How many steps tall a middling body stands in fair weather, drawn between these, before its size scales it. */
    private static final double[] MIDDLING_STEPS = {4.0, 8.99};
    /**
     * Since 1.6.0, with the rounded shapes: a step or two more, so more middling bodies heap up past a flat cloud's
     * thickness, and still several times as wide as tall.
     */
    private static final double[] ROUNDED_MIDDLING_STEPS = {5.0, 9.99};
    /** The steps of the rank the bodies' mean footprint is summed over. */
    private static final int FOOTPRINT_STEPS = 400;

    /** The rank under which a fair-weather body is a clump. */
    static final double CLUMPS_BELOW = 0.5;
    /** Since 1.6.0, with the rounded shapes: fewer clumps, the ranks they give up going to middling bodies. */
    static final double ROUNDED_CLUMPS_BELOW = 0.25;
    /** The rank from which a fair-weather body is a tall cloud: the largest bodies are the tall ones. */
    static final double TALL_FROM = 0.8;

    /** The rank under which a fair-weather body is a clump under these settings. */
    static double clumpsBelow(FairClouds fair) {
        return fair.rounded() ? ROUNDED_CLUMPS_BELOW : CLUMPS_BELOW;
    }

    private static double[][] kindRadii(FairClouds fair) {
        return fair.rounded() ? ROUNDED_KIND_RADII : KIND_RADII;
    }

    /** How a body's height follows its size: a body twice as wide stands 1.7 times as tall. */
    private static final double HEIGHT_POWER = 0.75;
    /** From 1.3.0's shapes on, the rank from which bodies grow past their scale, and how much at the top per 100 % past 100. */
    private static final double TOP_GROWTH_FROM = 0.9;
    private static final double TOP_GROWTH = 0.35;
    /** From 1.3.0's shapes on, how much taller for its width a body of the top ranks stands per 100 % past 100. */
    private static final double TALLER = 0.3;

    /**
     * How many times its 1.0.0 size a fair-weather body of a rank (0 the smallest, 1 the largest) is scaled: the
     * largest setting for every body without variation; with it, the largest bodies keep that scale and the smaller
     * ranks fall away from it, steeply at first, so most bodies are small or middling and a few are very large.
     */
    static double sizeScale(double rank, FairClouds fair) {
        double spread = fair.variation() / 100.0 * SIZE_SPREAD;
        return fair.largest() / 100.0 * Math.exp(-spread * Math.sqrt(Math.max(0.0, 1.0 - rank))) * topGrowth(rank, fair);
    }

    /**
     * From 1.3.0's shapes on, how much larger than its rank's scale a fair-weather body grows: the largest setting from 100
     * to 200 grows the top ranks further still, the very largest the most. Exactly 1 with 1.1.0's shapes and at 100 or
     * under.
     */
    static double topGrowth(double rank, FairClouds fair) {
        // No further than at 200: past it the largest setting alone grows them, so the largest skies cost what they did.
        return 1.0 + TOP_GROWTH * Math.min(pastLargest(rank, fair), 1.0);
    }

    /**
     * From 1.3.0's shapes on, how much taller for its width a body of the top ranks stands, past what its size alone
     * gives it: the largest clouds stand taller as well as wider. Exactly 1 where {@link #topGrowth} is.
     */
    static double tallerFor(double rank, FairClouds fair) {
        return 1.0 + TALLER * pastLargest(rank, fair);
    }

    /** How far past 100 the largest setting is, in hundreds, for a body of the top ranks from 1.3.0's shapes on; else 0. */
    private static double pastLargest(double rank, FairClouds fair) {
        if (!fair.sinceOneThree() || fair.largest() <= 100) {
            return 0.0;
        }
        double top = Math.clamp((rank - TOP_GROWTH_FROM) / (1.0 - TOP_GROWTH_FROM), 0.0, 1.0);
        return (fair.largest() - 100) / 100.0 * top * top * (3.0 - 2.0 * top);
    }

    /** The furthest a fair-weather body reaches from its middle under these settings, in blocks. */
    static double mostExtent(FairClouds fair) {
        return MOST_EXTENT * Math.max(1.0, fair.largest() / 100.0) * topGrowth(1.0, fair);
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
        double[][] kindRadii = kindRadii(fair);
        double clumpsBelow = clumpsBelow(fair);
        double sum = 0.0;
        for (int step = 0; step < FOOTPRINT_STEPS; step++) {
            double rank = from + (to - from) * (step + 0.5) / FOOTPRINT_STEPS;
            double[] radii = rank < clumpsBelow ? kindRadii[0] : rank < TALL_FROM ? kindRadii[1] : kindRadii[2];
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
     * With rounded shapes, the outline's noise is at least this many boxes across and this share of the tier's radius,
     * so the outline curves in broad bends rather than fraying box by box.
     */
    private static final double ROUNDED_OUTLINE_CELLS = 3.0;
    private static final double ROUNDED_OUTLINE_SIZE = 0.4;
    /**
     * How a rounded mound's top falls from its middle to its outline: the height times (1 − d²) to this power, steep at
     * the rim and broad on top, blunter than a storm's domes, so a narrow mound still ends in a rounded head.
     */
    private static final double MOUND_POWER = 0.4;
    /** {@link #MOUND_POWER}'s curve over (1 − d²), looked up rather than worked out for every column of every mound. */
    private static final double[] MOUND_CURVE = new double[257];

    static {
        for (int i = 0; i < MOUND_CURVE.length; i++) {
            MOUND_CURVE[i] = Math.pow(i / (MOUND_CURVE.length - 1.0), MOUND_POWER);
        }
    }
    /** The lumps on a mound's top, in steps up or down at most, and their size as a share of its radius. */
    private static final double LUMP_STEPS = 0.8;
    private static final double LUMP_SIZE = 0.4;

    /**
     * A rounded mound's profile: from its outline its top rises steeply, then levels into a broad crown over its middle,
     * with a lump or two. Its underside is the body's flat floor right out to the outline: a rim curled up a step there
     * came and went along a ragged outline, and from below the gaps read as boxes cut into the floor. Since 1.7.0 the
     * larger bodies' undersides are lifted afterwards, over the whole body at once ({@link RoundedSurface#shape}), where
     * each column can be held to its neighbours.
     */
    private record MoundProfile(int height, int ceiling, double lumpWeight, long lumpSeed, double lumpSize) {
        /** @param ceiling the body's height in steps, which no lump may pass */
        static MoundProfile of(Tier mound, int ceiling) {
            int height = mound.top - mound.bottom;
            return new MoundProfile(height, ceiling, Math.min(1.0, height / 3.0), LayeredNoise.hash(mound.seed, 0x1A3),
                Math.max(CELL * 3.0, mound.radius * LUMP_SIZE));
        }

        /**
         * The step over a column's top: at least one step over the floor, and never over the body's height.
         *
         * @param across how far out the column is, 0 at the mound's middle and 1 on its outline
         */
        int top(double across, double x, double z) {
            double lump = (LayeredNoise.value(lumpSeed, x / lumpSize, z / lumpSize) * 2.0 - 1.0) * LUMP_STEPS * lumpWeight;
            int top = (int) Math.round(height * moundCurve(1.0 - across * across) + lump);
            return Math.clamp(top, 1, Math.max(ceiling, 1));
        }

        private static double moundCurve(double share) {
            double at = Math.clamp(share, 0.0, 1.0) * (MOUND_CURVE.length - 1);
            int below = Math.min((int) at, MOUND_CURVE.length - 2);
            return MOUND_CURVE[below] + (MOUND_CURVE[below + 1] - MOUND_CURVE[below]) * (at - below);
        }
    }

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
