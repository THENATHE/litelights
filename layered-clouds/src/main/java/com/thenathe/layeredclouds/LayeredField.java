package com.thenathe.layeredclouds;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The Layered clouds' field: which boxes of each level's grid hold cloud, for one world and one
 * moment. A pure function of the seed, the levels shown and the weather, so every player on a
 * world gets the same sky and a chunk sampled twice comes out the same.
 *
 * <p>What makes up a level:
 * <ul>
 *   <li><b>Flat clouds</b> on every level: fractal noise down to the level's own cell size, cut at
 *   the share of sky the level covers there (which varies over a few kilometres, so some stretches
 *   are busy and some clear), one or two steps thick, thickest in their middle. The levels above
 *   are thickened or thinned by the overcast as their numbers say.</li>
 *   <li><b>Bodies</b> on the low grid ({@link LayeredBodies}): clumps, and tall terraced clouds that
 *   reach up through the levels above as one connected shape.</li>
 *   <li><b>Decks</b> on the low grid where it rains: a slab whose ragged edge follows the storm's
 *   outline (or closes over the whole sky in vanilla rain), thicker toward its middle; storm bodies
 *   stand up out of it.</li>
 * </ul>
 *
 * <p>The fair-weather settings ({@link FairClouds}) set how much flat cloud and how many bodies
 * there are and how big they grow: with size variation a level's flat clouds are two noises, small
 * puffs and large patches, covering together what one would. Clear patches ({@link ClearPatches})
 * thin every level's flat clouds and the fair-weather bodies together toward open sky.
 *
 * <p>Since 1.5.0, with the rounded shapes, two more things: the flat clouds of the low and middle levels ride a gentle
 * height wave ({@link #wave}), so neighbouring clouds stand a step or two apart instead of sharing one floor; and seen
 * from below, the fair-weather clouds thin toward the horizon ({@link HorizonThinning}).
 *
 * <p>Since 1.6.0 the rounded sky's flat clouds are broader and leave out the crumbs that fringed them, the low level's
 * medium and large ones heap up a step or two in their middle ({@link #roundedLayerSteps}), and a level's clouds are a
 * little less likely under the level above's ({@link #crowding}); each level covers what it did.
 *
 * <p>Since 1.7.0 a rounded body's underside may lie a few steps over the floor ({@link RoundedSurface}): no flat cloud
 * is drawn under such a body, and a storm's deck under one rises to meet it, so the deck stays one ceiling.
 *
 * <p>Cells are in cloud space, which rides the wind: fair-weather clouds keep their shape and
 * only drift. Distant chunks sample one point per wider box and leave out noise finer than it.
 */
public final class LayeredField {
    /** The overcast deck's own noise size, in blocks. */
    private static final double DECK_FEATURE = 220.0;
    /** How much of a storm's area the deck covers when whole. */
    private static final float DECK_COVER = 0.97f;
    /** The size of the stretches of busier and clearer sky, in blocks. */
    private static final double REGION_SIZE = 2_600.0;
    /** A body narrower than this share of a far chunk's box is left out of it (it would fall between the points sampled). */
    private static final double SMALLEST_BODY_SHARE = 0.5;
    /**
     * At full size variation, the share of a level's flat cloud carried by its own large patches (as big as the largest
     * setting makes them); the rest are puffs this share of the level's own noise size.
     */
    private static final double LARGE_PATCH_SHARE = 0.45;
    private static final double SMALLEST_PATCH = 0.6;

    private final long seed;
    private final int levels;
    private final LayeredWeather weather;
    private final LayeredBodies bodies;
    private final long build;
    private final FairClouds fair;
    /** How much of each kind of fair-weather cloud there is, against 1.0.0. */
    private final FairAmounts amounts;
    private final ClearPatches clearPatches;
    /** Whether the fair-weather shapes are rounded ({@link FairClouds#rounded}). */
    private final boolean rounded;
    /** Each level's flat clouds' noise sizes, in blocks: the puffs, and the large patches that only size variation brings. */
    private final double[] puffFeature = new double[LayeredLevels.GRIDS.size()];
    private final double[] patchFeature = new double[LayeredLevels.GRIDS.size()];
    private final double patchShare;
    private final double[] headingCos = new double[LayeredLevels.GRIDS.size()];
    private final double[] headingSin = new double[LayeredLevels.GRIDS.size()];
    private final HorizonThinning thinning;

    /**
     * @param seed    the sky's seed (the world's hashed seed, salted)
     * @param levels  how many levels are shown, 1 to 4
     * @param bodies  the bodies kept between builds
     * @param build   counts builds, so bodies no longer asked for are forgotten
     */
    public LayeredField(long seed, int levels, LayeredWeather weather, LayeredBodies bodies, long build) {
        this(seed, levels, weather, bodies, build, FairClouds.AS_ONE_ZERO);
    }

    /** @param fair the fair-weather clouds' settings */
    LayeredField(long seed, int levels, LayeredWeather weather, LayeredBodies bodies, long build, FairClouds fair) {
        this(seed, levels, weather, bodies, build, fair, FairAmounts.of(fair, levels), HorizonThinning.NONE);
    }

    /** @param thinning how the fair-weather clouds thin toward the horizon; only the rounded shapes thin */
    LayeredField(long seed, int levels, LayeredWeather weather, LayeredBodies bodies, long build, FairClouds fair, HorizonThinning thinning) {
        this(seed, levels, weather, bodies, build, fair, FairAmounts.of(fair, levels), thinning);
    }

    /** With the amounts given, for tests that take one kind of cloud away. */
    LayeredField(long seed, int levels, LayeredWeather weather, LayeredBodies bodies, long build, FairClouds fair, FairAmounts amounts) {
        this(seed, levels, weather, bodies, build, fair, amounts, HorizonThinning.NONE);
    }

    private LayeredField(long seed, int levels, LayeredWeather weather, LayeredBodies bodies, long build, FairClouds fair,
                         FairAmounts amounts, HorizonThinning thinning) {
        this.seed = seed;
        this.levels = Math.clamp(levels, 1, LayeredLevels.MOST_LEVELS);
        this.weather = weather;
        this.bodies = bodies;
        this.build = build;
        this.fair = fair;
        this.amounts = amounts;
        clearPatches = ClearPatches.of(seed, fair);
        rounded = fair.rounded();
        this.thinning = rounded ? thinning : HorizonThinning.NONE;
        double variation = fair.variation() / 100.0;
        double largest = fair.largest() / 100.0;
        patchShare = variation * LARGE_PATCH_SHARE;
        for (LayeredLevels.Grid grid : LayeredLevels.GRIDS) {
            // Without variation every flat cloud is scaled by the largest setting; with it, the puffs shrink toward
            // SMALLEST_PATCH of the level's size and the large patches keep the largest scale. The rounded sky's are
            // broader still (since 1.6.0), the puffs the most.
            puffFeature[grid.index()] = grid.feature() * (largest + (SMALLEST_PATCH - largest) * variation)
                * (rounded ? ROUNDED_PUFF_GROWTH[grid.index()] : 1.0);
            patchFeature[grid.index()] = grid.feature() * largest * (rounded ? ROUNDED_PATCH_GROWTH : 1.0);
            double heading = LayeredNoise.unit(LayeredNoise.hash(gridSeed(grid.index()), 0x4EAD)) * Math.PI * 2.0;
            headingCos[grid.index()] = StrictMath.cos(heading);
            headingSin[grid.index()] = StrictMath.sin(heading);
        }
    }

    /** The Layered clouds' own seed from the world's hashed seed, so their sky differs from every other noise made from it. */
    public static long skySeed(long worldSeed) {
        return LayeredNoise.hash(worldSeed, 0x1A7E2EDL);
    }

    public int levels() {
        return levels;
    }

    public LayeredWeather weather() {
        return weather;
    }

    HorizonThinning thinning() {
        return thinning;
    }

    /** How far round itself a chunk looks for this field's fair-weather bodies, in blocks. */
    int fairFarthest() {
        return LayeredBodies.fairFarthest(fair);
    }

    /** Fills a chunk's columns, apron included. Safe to call from many threads at once. */
    public void sample(ChunkKey key, ChunkVoxels into) {
        into.clear();
        LayeredLevels.Grid grid = LayeredLevels.grid(key.grid());
        int scale = key.scale();
        double box = (double) grid.cell() * scale;
        double minX = key.minX() - box;
        double minZ = key.minZ() - box;
        double maxX = key.minX() + key.widthBlocks() + box;
        double maxZ = key.minZ() + key.widthBlocks() + box;
        // Rounded flat clouds look at the columns round the apron too.
        double margin = rounded ? box * ROUNDING_REACH : 0.0;
        // The columns only need the storms over the chunk; each body reads the whole sky at its own
        // middle, so it comes out the same from whichever chunk asks for it.
        LayeredWeather near = weather.within(minX - margin, minZ - margin, maxX + margin, maxZ + margin);
        LayeredWeather.Sample sample = new LayeredWeather.Sample();
        int puffOctaves = flatOctaves(puffFeature[grid.index()], box);
        int patchOctaves = flatOctaves(patchFeature[grid.index()], box);
        int deckOctaves = LayeredNoise.octavesFor(DECK_FEATURE, box);
        boolean waved = rounded && waves(grid);
        // A raised flat cloud keeps clear of the bodies by a box, so the bodies need finding a box further out.
        double bodyMargin = waved ? box : 0.0;
        List<LayeredBodies.Body> overlapping = key.grid() == 0
            ? bodiesOver(minX - bodyMargin, minZ - bodyMargin, maxX + bodyMargin, maxZ + bodyMargin, box, sample) : List.of();
        RoundedColumns roundedColumns = rounded ? roundedFlat(key, grid, near, puffOctaves, patchOctaves, sample) : null;
        boolean[] besideBody = waved && !overlapping.isEmpty() ? besideBodies(key, overlapping) : null;

        for (int z = -1; z <= ChunkKey.CELLS; z++) {
            for (int x = -1; x <= ChunkKey.CELLS; x++) {
                int baseCellX = (key.firstCellX() / scale + x) * scale;
                int baseCellZ = (key.firstCellZ() / scale + z) * scale;
                double pointX = (baseCellX + scale * 0.5) * grid.cell();
                double pointZ = (baseCellZ + scale * 0.5) * grid.cell();
                int index = ChunkVoxels.index(x, z);
                if (roundedColumns != null) {
                    sample.deck = roundedColumns.deck[index];
                    sample.storm = roundedColumns.storm[index];
                } else {
                    near.sample(pointX, pointZ, sample);
                }
                long low = 0L;
                long high = 0L;
                float storm = 0.0f;
                long bodyLow = 0L;
                long bodyHigh = 0L;
                float bodyStorm = 0.0f;
                if (key.grid() == 0) {
                    int cellX = baseCellX + scale / 2;
                    int cellZ = baseCellZ + scale / 2;
                    for (LayeredBodies.Body body : overlapping) {
                        if (body.covers(cellX, cellZ)) {
                            int column = body.index(cellX, cellZ);
                            if ((body.low()[column] | body.high()[column]) != 0L) {
                                bodyLow |= body.low()[column];
                                bodyHigh |= body.high()[column];
                                bodyStorm = Math.max(bodyStorm, body.storm() / 31.0f);
                            }
                        }
                    }
                }
                // Since 1.7.0 a body's underside may lie over the floor: a flat cloud under it would fill in its relief box
                // by box along the flat cloud's outline, so there the body's own underside is the cloud's.
                int bodyBottom = Long.numberOfTrailingZeros(bodyLow);
                boolean raisedBody = rounded && bodyBottom > 0 && bodyBottom <= RoundedSurface.HIGHEST_UNDERSIDE;
                int flat = roundedColumns != null ? roundedColumns.flat[index]
                    : flatSteps(grid, pointX, pointZ, puffOctaves, patchOctaves, sample.deck);
                if (flat > 0 && !raisedBody) {
                    int raised = waved ? wave(grid, pointX, pointZ).steps : 0;
                    // A raised flat cloud beside a body would hang its floor off the body's: it gives way to the body.
                    if (raised > 0 && besideBody != null && besideBody[ChunkVoxels.index(x, z)]) {
                        flat = 0;
                    } else {
                        // A thickened middle (since 1.6.0) stays inside its level's room however high the wave lifts it.
                        flat = Math.min(flat, room(grid) - raised);
                        low = StepBits.lowRange(raised, raised + flat);
                        storm = sample.storm * 0.5f;
                    }
                }
                if (key.grid() == 0) {
                    int deck = deckSpan(pointX, pointZ, deckOctaves, sample);
                    if (deck != 0) {
                        int base = deck >>> 8;
                        int top = deck & 0xFF;
                        low |= StepBits.lowRange(base, top);
                        // Thinner parts of a deck are lighter underneath, so its underside isn't one even slab.
                        float thickness = Math.clamp((top - base - 2) / 6.0f, 0.0f, 1.0f);
                        storm = Math.max(storm, sample.storm * (0.55f + 0.45f * thickness));
                        if (raisedBody) {
                            // A deck under a body's lifted underside joins it, so no gap opens between the two: the rain
                            // still falls from one cloud, and the deck's own underside is the ceiling.
                            low |= StepBits.lowRange(top, bodyBottom);
                        }
                    }
                    low |= bodyLow;
                    high |= bodyHigh;
                    storm = Math.max(storm, bodyStorm);
                }
                into.low[index] = low;
                into.high[index] = high;
                into.storm[index] = (byte) Math.round(Math.clamp(storm, 0.0f, 1.0f) * 31.0f);
            }
        }
    }

    /**
     * A chunk's flat clouds, apron included (indexed as {@link ChunkVoxels#index}), with their outlines rounded: a broad
     * cloud's square corners are cut, lone boxes dropped, notches and pinholes filled, and the rim kept a step thick, so
     * the outlines curve rather than turn at right angles. Each column looks only at the columns within
     * {@link #ROUNDING_REACH} of it, so neighbouring chunks agree on their shared columns. The weather it reads at each
     * column is kept, so the chunk's columns are not sampled twice.
     */
    private RoundedColumns roundedFlat(ChunkKey key, LayeredLevels.Grid grid, LayeredWeather near, int puffOctaves, int patchOctaves,
                                      LayeredWeather.Sample sample) {
        FlatPatch patch = new FlatPatch(key, grid, near, puffOctaves, patchOctaves, sample);
        RoundedColumns columns = new RoundedColumns();
        for (int z = -1; z <= ChunkKey.CELLS; z++) {
            for (int x = -1; x <= ChunkKey.CELLS; x++) {
                int at = patch.at(x, z);
                int index = ChunkVoxels.index(x, z);
                columns.flat[index] = roundedSteps(patch, at);
                columns.deck[index] = patch.decks[at];
                columns.storm[index] = patch.storms[at];
            }
        }
        return columns;
    }

    /** A chunk's rounded flat clouds and the weather read at each of its columns, apron included. */
    private static final class RoundedColumns {
        final int[] flat = new int[ChunkVoxels.SPAN * ChunkVoxels.SPAN];
        final float[] deck = new float[ChunkVoxels.SPAN * ChunkVoxels.SPAN];
        final float[] storm = new float[ChunkVoxels.SPAN * ChunkVoxels.SPAN];
    }

    /**
     * The unrounded flat clouds round a chunk, for rounding them: the chunk, its apron and the ring round that sampled at
     * once, with the weather read at each column kept; the furthest ring only where a corner test asks for it, which is
     * seldom, so rounding costs little more than the columns themselves.
     */
    private final class FlatPatch {
        private static final int UNSAMPLED = -1;
        private final ChunkKey key;
        private final LayeredLevels.Grid grid;
        private final LayeredWeather near;
        private final int puffOctaves;
        private final int patchOctaves;
        private final LayeredWeather.Sample sample;
        private final int reach = ROUNDING_REACH + 1;
        final int span = ChunkKey.CELLS + 2 * reach;
        private final int[] raw = new int[span * span];
        final float[] decks = new float[span * span];
        final float[] storms = new float[span * span];

        FlatPatch(ChunkKey key, LayeredLevels.Grid grid, LayeredWeather near, int puffOctaves, int patchOctaves, LayeredWeather.Sample sample) {
            this.key = key;
            this.grid = grid;
            this.near = near;
            this.puffOctaves = puffOctaves;
            this.patchOctaves = patchOctaves;
            this.sample = sample;
            Arrays.fill(raw, UNSAMPLED);
            for (int z = 1 - reach; z < ChunkKey.CELLS + reach - 1; z++) {
                for (int x = 1 - reach; x < ChunkKey.CELLS + reach - 1; x++) {
                    sampleAt(at(x, z));
                }
            }
        }

        /** Where a column of the chunk (−1 and {@link ChunkKey#CELLS} the apron) is in the patch. */
        int at(int x, int z) {
            return (x + reach) + (z + reach) * span;
        }

        int steps(int at) {
            if (raw[at] == UNSAMPLED) {
                sampleAt(at);
            }
            return raw[at];
        }

        private void sampleAt(int at) {
            int scale = key.scale();
            int x = at % span - reach;
            int z = at / span - reach;
            double pointX = ((key.firstCellX() / scale + x) * scale + scale * 0.5) * grid.cell();
            double pointZ = ((key.firstCellZ() / scale + z) * scale + scale * 0.5) * grid.cell();
            near.sample(pointX, pointZ, sample);
            raw[at] = flatSteps(grid, pointX, pointZ, puffOctaves, patchOctaves, sample.deck);
            decks[at] = sample.deck;
            storms[at] = sample.storm;
        }
    }

    /**
     * Since 1.6.0, whether a column belongs to a crumb of cloud: fewer than {@link #LEAST_CLOUD_COLUMNS} of the columns
     * within {@link #ROUNDING_REACH} of it hold cloud, so it is a cloud of a few boxes, or a thin strand off one.
     */
    private static boolean isCrumb(FlatPatch patch, int at) {
        int clouded = 0;
        for (int dz = -ROUNDING_REACH; dz <= ROUNDING_REACH; dz++) {
            for (int dx = -ROUNDING_REACH; dx <= ROUNDING_REACH; dx++) {
                if (patch.steps(at + dx + dz * patch.span) > 0 && ++clouded >= LEAST_CLOUD_COLUMNS) {
                    return false;
                }
            }
        }
        return true;
    }

    /** A column's flat cloud with its outline rounded ({@link #roundedFlat}), from the unrounded columns round it. */
    private static int roundedSteps(FlatPatch patch, int at) {
        int span = patch.span;
        int here = patch.steps(at);
        int sides = (patch.steps(at - 1) > 0 ? 1 : 0) + (patch.steps(at + 1) > 0 ? 1 : 0) + (patch.steps(at - span) > 0 ? 1 : 0)
            + (patch.steps(at + span) > 0 ? 1 : 0);
        if (here == 0) {
            // A notch in an edge, or a pinhole.
            return sides >= 3 ? 1 : 0;
        }
        if (sides == 0 && patch.steps(at - span - 1) == 0 && patch.steps(at - span + 1) == 0 && patch.steps(at + span - 1) == 0
            && patch.steps(at + span + 1) == 0) {
            return 0;
        }
        if (isCrumb(patch, at)) {
            return 0;
        }
        for (int cornerX = -1; cornerX <= 1; cornerX += 2) {
            for (int cornerZ = -span; cornerZ <= span; cornerZ += 2 * span) {
                // Open on two sides that meet, and cloud at least two deep on the other two: the corner of a broad cloud.
                boolean open = patch.steps(at + cornerX) == 0 && patch.steps(at + cornerZ) == 0 && patch.steps(at + cornerX + cornerZ) == 0;
                if (open && patch.steps(at - cornerX) > 0 && patch.steps(at - cornerZ) > 0 && patch.steps(at - cornerX - cornerZ) > 0
                    && patch.steps(at - 2 * cornerX) > 0 && patch.steps(at - 2 * cornerZ) > 0) {
                    return 0;
                }
            }
        }
        return sides < 4 ? 1 : here;
    }

    /**
     * How many steps thick a level's flat cloud is at a point, or 0 for none.
     *
     * @param deck the deck at the point, which thickens or thins the level by its numbers
     */
    int flatSteps(LayeredLevels.Grid grid, double x, double z, int puffOctaves, int patchOctaves, float deck) {
        long gridSeed = gridSeed(grid.index());
        long patchSeed = LayeredNoise.hash(gridSeed, 0xB16);
        double gain = 1.0;
        if (rounded) {
            gain = ROUNDED_COVER_GAIN * SIZES_COVER_GAIN[grid.index()];
            if (waves(grid)) {
                gain *= wave(grid, x, z).keep;
            }
        }
        double amount = fairAmount(grid, x, z, deck, 1.0) * gain;
        if (amount <= 0.0) {
            return 0;
        }
        double puffNoise = flatNoise(grid, gridSeed, puffFeature[grid.index()], puffOctaves, x, z);
        double patchNoise = patchShare == 0.0 ? 1.0 : flatNoise(grid, patchSeed, patchFeature[grid.index()], patchOctaves, x, z);
        if (rounded && grid.index() + 1 < levels) {
            // The level above is read only where a cloud could stand with the most the crowding ever gives, which is a
            // small share of the sky; elsewhere there is none either way.
            double most = Math.min(amount * MOST_CROWDING_GAIN, MOST_FLAT_COVER);
            if (puffNoise >= puffAmount(most) && patchNoise >= most * patchShare) {
                return 0;
            }
            amount = fairAmount(grid, x, z, deck, crowding(grid, x, z, deck)) * gain;
        }
        amount = Math.min(amount, MOST_FLAT_COVER);
        // With size variation, two noises of different sizes, their covers chosen so that together (each lying
        // independently of the other) they cover the same share of the sky as one would.
        double puffAmount = puffAmount(amount);
        double patchAmount = amount * patchShare;
        if (!rounded) {
            return Math.max(layerSteps(grid, puffNoise, puffAmount), patchShare == 0.0 ? 0 : layerSteps(grid, patchNoise, patchAmount));
        }
        int puffs = roundedLayerSteps(grid, puffNoise, gridSeed, puffFeature[grid.index()], puffAmount, x, z);
        int patches = patchShare == 0.0 ? 0 : roundedLayerSteps(grid, patchNoise, patchSeed, patchFeature[grid.index()], patchAmount, x, z);
        return Math.max(puffs, patches);
    }

    /** The share of the sky the puffs cover for a level to cover {@code amount}, the large patches covering their part. */
    private double puffAmount(double amount) {
        double patchAmount = amount * patchShare;
        return (amount - patchAmount) / (1.0 - patchAmount);
    }

    /**
     * How much of a level's sky its fair-weather flat clouds ask to cover at a point, before the rounded sky's own changes.
     *
     * @param crowding how much likelier the level's cloud is there for the clouds of the level above ({@link #crowding})
     */
    private double fairAmount(LayeredLevels.Grid grid, double x, double z, float deck, double crowding) {
        long gridSeed = gridSeed(grid.index());
        double region = LayeredNoise.value(LayeredNoise.hash(gridSeed, 0x2E61), x / REGION_SIZE, z / REGION_SIZE);
        // The density thins or thickens the fair-weather cover; as the overcast closes in it goes back to the weather's own.
        double levelShare = (grid.index() == 0 ? amounts.lowFlat() : amounts.flat()) * clearPatches.keep(x, z)
            * thinning.keepFlat(grid.index(), x, z) * crowding;
        double fairShare = levelShare + (1.0 - levelShare) * deck;
        double amount = grid.cover() * fairShare * (0.25 + 1.5 * region);
        return amount * (1.0 + (grid.inRain() - 1.0) * deck);
    }

    /**
     * How many steps thick one noise's flat cloud is at a point, or 0 for none, where it covers {@code amount} of the sky.
     *
     * @param share the noise there ({@link #flatNoise})
     */
    private static int layerSteps(LayeredLevels.Grid grid, double share, double amount) {
        if (share >= amount) {
            return 0;
        }
        // Thickest in the middle of a cloud, where the noise is furthest under the cut.
        int steps = 1 + (int) ((amount - share) / amount * grid.flatSteps() * 1.4);
        return Math.min(steps, grid.flatSteps());
    }

    /** One of a level's flat-cloud noises at a point, as an even share, drawn out along the level's heading. */
    private double flatNoise(LayeredLevels.Grid grid, long noiseSeed, double feature, int octaves, double x, double z) {
        double cos = headingCos[grid.index()];
        double sin = headingSin[grid.index()];
        double stretchRoot = Math.sqrt(grid.stretch());
        double along = (x * cos + z * sin) / (feature * stretchRoot);
        double across = (z * cos - x * sin) / (feature / stretchRoot);
        return LayeredNoise.evenFractal(noiseSeed, along, across, octaves);
    }

    /** How many octaves a level's flat-cloud noise of this size has in boxes this wide: the rounded sky's leave out the finest. */
    private int flatOctaves(double feature, double box) {
        int octaves = LayeredNoise.octavesFor(feature, box);
        return rounded ? Math.max(1, octaves - ROUNDED_FINEST_LEFT_OUT) : octaves;
    }

    /**
     * Since 1.6.0, how many steps thick one noise's rounded flat cloud is at a point, or 0 for none. Its noise without the
     * finer octaves tells how broad the cloud is round the point:
     * <ul>
     *   <li>where that lies well over the cut, only the fine octaves dipped under it, a crumb of a box or two off any
     *   cloud: there is none;</li>
     *   <li>on the low level, where it lies deep under the cut, the middle of a broad cloud: a step or two over the full
     *   thickness, so the medium and large clouds heap up in their middle while the small ones, and every rim, stay one
     *   or two steps thick.</li>
     * </ul>
     */
    private int roundedLayerSteps(LayeredLevels.Grid grid, double share, long noiseSeed, double feature, double amount, double x, double z) {
        int steps = layerSteps(grid, share, amount);
        if (steps == 0) {
            return 0;
        }
        double broad = flatNoise(grid, noiseSeed, feature, BROAD_OCTAVES, x, z);
        if (broad >= amount * CRUMB_REACH) {
            return 0;
        }
        if (grid.index() != 0 || steps < grid.flatSteps()) {
            return steps;
        }
        // Deep in both: the fine noise too, so a small cloud lying in a broad one's hollow stays thin.
        double depth = (amount - Math.max(broad, share)) / amount;
        if (depth < THICKER_FROM) {
            return steps;
        }
        return steps + Math.min(1 + (int) ((depth - THICKER_FROM) / THICKER_STEP), MOST_THICKER);
    }

    /**
     * Since 1.6.0, in the rounded sky: how much likelier a level's fair-weather cloud is at a point for the level above's
     * clouds there, a multiple of its cover. Under the level above's cloud (its noise read without the finer octaves, so a
     * little round each cloud too) a level's clouds are {@link #CROWDING} less likely, and a little likelier elsewhere by
     * as much as makes up for it, so the level covers what it did and only stacks less. Eases off as the overcast closes
     * in, and is 1 for the highest level shown, which has nothing over it.
     */
    double crowding(LayeredLevels.Grid grid, double x, double z, float deck) {
        int above = grid.index() + 1;
        if (!rounded || above >= levels || deck >= 1.0f) {
            return 1.0;
        }
        LayeredLevels.Grid over = LayeredLevels.grid(above);
        double amount = Math.min(fairAmount(over, x, z, deck, 1.0) * ROUNDED_COVER_GAIN * SIZES_COVER_GAIN[above], MOST_FLAT_COVER);
        if (amount <= 0.0) {
            return 1.0;
        }
        long overSeed = gridSeed(above);
        boolean clouded;
        if (patchShare == 0.0) {
            clouded = flatNoise(over, overSeed, puffFeature[above], BROAD_OCTAVES, x, z) < amount;
        } else {
            // As the level above's own two noises share its cover, so that it is clouded over exactly that share.
            double patchAmount = amount * patchShare;
            double puffAmount = (amount - patchAmount) / (1.0 - patchAmount);
            clouded = flatNoise(over, overSeed, puffFeature[above], BROAD_OCTAVES, x, z) < puffAmount
                || flatNoise(over, LayeredNoise.hash(overSeed, 0xB16), patchFeature[above], BROAD_OCTAVES, x, z) < patchAmount;
        }
        double crowding = CROWDING * (1.0 - deck);
        return (clouded ? 1.0 - crowding : 1.0) / (1.0 - crowding * amount);
    }

    /**
     * The deck at a point as its lowest step (high byte) and the step over its top (low byte), or
     * 0 for none. Its underside is stepped: pockets where it is lifted a step or two, so from below a
     * storm's ceiling has terraces and lighter thin parts rather than one flat slab; it is thicker
     * toward a storm's middle and the stormier.
     */
    private int deckSpan(double x, double z, int octaves, LayeredWeather.Sample sample) {
        float amount = sample.deck * DECK_COVER;
        if (amount <= 0.0f) {
            return 0;
        }
        long deckSeed = LayeredNoise.hash(seed, 0xDEC4);
        double share = LayeredNoise.evenFractal(deckSeed, x / DECK_FEATURE, z / DECK_FEATURE, octaves);
        if (share >= amount) {
            return 0;
        }
        double inside = Math.clamp((amount - share) / 0.3, 0.0, 1.0);
        int lumps = LayeredNoise.octavesFor(DECK_UNDERSIDE, DECK_UNDERSIDE / 4.0);
        double underside = LayeredNoise.evenFractal(LayeredNoise.hash(deckSeed, 1), x / DECK_UNDERSIDE, z / DECK_UNDERSIDE, Math.min(octaves, lumps));
        double swell = LayeredNoise.evenFractal(LayeredNoise.hash(deckSeed, 2), x / (DECK_UNDERSIDE * 2.0), z / (DECK_UNDERSIDE * 2.0),
            Math.min(octaves, lumps));
        // Lifted most near the edge, where the deck thins out, and in pockets all over.
        int base = (int) Math.floor(underside * 2.6 + (1.0 - inside) * 0.8);
        base = Math.clamp(base, 0, 2);
        int thickness = 3 + (int) (inside * 3.0) + Math.round(sample.storm * 2.0f) + (int) Math.round((swell - 0.5) * 4.0);
        int top = Math.min(base + Math.max(thickness, 3), LayeredLevels.LOW_LEVEL_STEPS);
        return base << 8 | top;
    }

    /**
     * How much more cover rounded flat clouds ask for before their outlines are rounded, which trims them: so each level
     * covers what it did (RoundedShapesTest).
     */
    private static final double ROUNDED_COVER_GAIN = 1.08;
    /**
     * Since 1.6.0, how much more cover each level's rounded flat clouds ask for, so that with their crumbs left out and
     * the crowding each level covers what it did in 1.5.0 (CloudSizesTest).
     */
    private static final double[] SIZES_COVER_GAIN = {1.09, 1.01, 1.035, 1.06};
    /** The most of a level's sky its flat clouds may cover at a point. */
    private static final double MOST_FLAT_COVER = 0.92;

    /**
     * Since 1.6.0, the rounded sky's flat clouds are this much broader for their level: the puffs the most, the high
     * levels' finest the most of all, and the patches a little.
     */
    private static final double[] ROUNDED_PUFF_GROWTH = {1.4, 1.3, 1.6, 1.8};
    private static final double ROUNDED_PATCH_GROWTH = 1.15;
    /**
     * Since 1.6.0, the rounded sky's flat-cloud noise leaves out this many of its finest octaves, which made the ragged
     * crumbs of a box or two round the clouds' edges.
     */
    private static final int ROUNDED_FINEST_LEFT_OUT = 1;
    /** How many octaves a flat cloud's noise is read with to tell how broad the cloud is round a point, or the level above's. */
    private static final int BROAD_OCTAVES = 2;
    /** Since 1.6.0, the fewest of the 25 columns round a rounded flat cloud's column that hold cloud, or it is left out. */
    private static final int LEAST_CLOUD_COLUMNS = 8;
    /** Since 1.6.0: a flat cloud's column is a crumb, and left out, where its broad noise lies past this many times its cover. */
    private static final double CRUMB_REACH = 2.0;
    /**
     * Since 1.6.0: a low flat cloud's middle is a step thicker where its broad noise lies this share of its cover under the
     * cut, another for each further {@link #THICKER_STEP}, up to {@link #MOST_THICKER} steps.
     */
    private static final double THICKER_FROM = 0.6;
    private static final double THICKER_STEP = 0.25;
    private static final int MOST_THICKER = 2;
    /**
     * Since 1.6.0: how much less likely a level's cloud is under the level above's (a share, so 0.3 is 30 % less likely
     * there), made up for elsewhere. Mild on purpose: a level's clouds still often stand under the level above's.
     */
    static final double CROWDING = 0.3;
    /** The most the crowding ever raises a level's cover by at a point, where nothing is over it. */
    private static final double MOST_CROWDING_GAIN = 1.0 / (1.0 - CROWDING * MOST_FLAT_COVER);
    /** How many columns round itself a rounded flat cloud's column looks at to round its outline. */
    private static final int ROUNDING_REACH = 2;

    /** How many steps a level's flat clouds may stand up to over its floor: the low level's own share of its tall grid. */
    private static int room(LayeredLevels.Grid grid) {
        return grid.index() == 0 ? LayeredLevels.LOW_LEVEL_STEPS : grid.steps();
    }

    /** Whether a level's flat clouds ride the height wave: the low and middle levels; the high levels' wisps stay as they are. */
    static boolean waves(LayeredLevels.Grid grid) {
        return grid.index() <= 1;
    }

    /**
     * The height wave under a level's flat clouds at a point: a smooth field a few clouds long, cut into whole steps (0
     * to {@link #WAVE_STEPS} − 1 up from the level's floor), and how much of the flat cover is kept there. Where the
     * field crosses from one step to the next the cover thins to nothing in a lane a few boxes wide, so a cloud never
     * straddles two heights: every cloud is lifted whole. The cover is raised a little elsewhere to make up for the lanes.
     */
    Wave wave(LayeredLevels.Grid grid, double x, double z) {
        long waveSeed = LayeredNoise.hash(gridSeed(grid.index()), 0x3A7E);
        double size = grid.feature() * WAVE_LENGTH;
        double here = WAVE_STEPS * LayeredNoise.evenFractal(waveSeed, x / size, z / size, 1);
        int steps = Math.min((int) here, WAVE_STEPS - 1);
        // How far to the nearest change of step, in blocks: the field's distance to it over how fast it changes.
        double toChange = Double.MAX_VALUE;
        for (int change = 1; change < WAVE_STEPS; change++) {
            toChange = Math.min(toChange, Math.abs(here - change));
        }
        double nudge = grid.cell() * 0.5;
        double slopeX = (WAVE_STEPS * LayeredNoise.evenFractal(waveSeed, (x + nudge) / size, z / size, 1) - here) / nudge;
        double slopeZ = (WAVE_STEPS * LayeredNoise.evenFractal(waveSeed, x / size, (z + nudge) / size, 1) - here) / nudge;
        double slope = Math.hypot(slopeX, slopeZ);
        double blocks = slope > 0.0 ? toChange / slope : Double.MAX_VALUE;
        double clear = grid.cell() * WAVE_LANE_CLEAR;
        double t = Math.clamp((blocks - clear) / (grid.cell() * WAVE_LANE_RAMP), 0.0, 1.0);
        return new Wave(steps, t * t * (3.0 - 2.0 * t) * WAVE_COVER_GAIN[grid.index()]);
    }

    /** The wave at a point: how many steps up the flat cloud is lifted, and the share of its cover kept. */
    record Wave(int steps, double keep) {
    }

    /**
     * Which columns of a chunk, apron included (indexed as {@link ChunkVoxels#index}), are a body's or beside one through a
     * side.
     */
    private static boolean[] besideBodies(ChunkKey key, List<LayeredBodies.Body> overlapping) {
        int scale = key.scale();
        int span = ChunkVoxels.SPAN + 2;
        boolean[] body = new boolean[span * span];
        for (int z = -2; z <= ChunkKey.CELLS + 1; z++) {
            for (int x = -2; x <= ChunkKey.CELLS + 1; x++) {
                int cellX = (key.firstCellX() / scale + x) * scale + scale / 2;
                int cellZ = (key.firstCellZ() / scale + z) * scale + scale / 2;
                for (LayeredBodies.Body each : overlapping) {
                    if (each.covers(cellX, cellZ)) {
                        int column = each.index(cellX, cellZ);
                        if ((each.low()[column] | each.high()[column]) != 0L) {
                            body[(x + 2) + (z + 2) * span] = true;
                            break;
                        }
                    }
                }
            }
        }
        boolean[] beside = new boolean[ChunkVoxels.SPAN * ChunkVoxels.SPAN];
        for (int z = -1; z <= ChunkKey.CELLS; z++) {
            for (int x = -1; x <= ChunkKey.CELLS; x++) {
                int at = (x + 2) + (z + 2) * span;
                beside[ChunkVoxels.index(x, z)] = body[at] || body[at - 1] || body[at + 1] || body[at - span] || body[at + span];
            }
        }
        return beside;
    }

    /** How many whole steps the height wave spans: a flat cloud stands 0, 1 or 2 steps over its level's floor. */
    static final int WAVE_STEPS = 3;
    /** The wave's length against the level's flat-cloud size: a few clouds from one rise to the next. */
    private static final double WAVE_LENGTH = 5.0;
    /** Where the wave changes step, the cover is nothing for this many boxes either side, then comes back over this many. */
    private static final double WAVE_LANE_CLEAR = 2.0;
    private static final double WAVE_LANE_RAMP = 2.0;
    /**
     * How much more cover the low and middle levels ask for away from the lanes, so each covers what it did
     * (RoundedShapesTest): the low level's lanes take a larger share of its shorter wave.
     */
    private static final double[] WAVE_COVER_GAIN = {1.17, 1.09};

    /** The size of a deck's underside pockets, in blocks. */
    private static final double DECK_UNDERSIDE = 72.0;

    /** The bodies that can reach into a rectangle of cloud space, from both lattices. */
    private List<LayeredBodies.Body> bodiesOver(double minX, double minZ, double maxX, double maxZ, double box,
                                                LayeredWeather.Sample scratch) {
        List<LayeredBodies.Body> found = new ArrayList<>();
        double smallest = box * SMALLEST_BODY_SHARE;
        collect(false, LayeredBodies.FAIR_SPACING, fairFarthest(), minX, minZ, maxX, maxZ, smallest, scratch, found);
        // Storm bodies only stand where a storm is.
        double around = LayeredBodies.STORM_FARTHEST + LayeredBodies.STORM_SPACING;
        if (weather.touches(minX - around, minZ - around, maxX + around, maxZ + around)) {
            collect(true, LayeredBodies.STORM_SPACING, LayeredBodies.STORM_FARTHEST, minX, minZ, maxX, maxZ, smallest, scratch, found);
        }
        return found;
    }

    private void collect(boolean storm, int spacing, int farthest, double minX, double minZ, double maxX, double maxZ, double smallest,
                         LayeredWeather.Sample scratch, List<LayeredBodies.Body> into) {
        int fromX = (int) Math.floor((minX - farthest) / spacing);
        int fromZ = (int) Math.floor((minZ - farthest) / spacing);
        int toX = (int) Math.floor((maxX + farthest) / spacing);
        int toZ = (int) Math.floor((maxZ + farthest) / spacing);
        int cell = LayeredLevels.grid(0).cell();
        for (int latticeZ = fromZ; latticeZ <= toZ; latticeZ++) {
            for (int latticeX = fromX; latticeX <= toX; latticeX++) {
                LayeredBodies.Body body = bodies.get(seed, storm, latticeX, latticeZ, weather, levels, build, scratch, fair,
                    amounts, clearPatches, thinning, this::bodyCrowding);
                if (body == null || body.radiusBlocks() < smallest) {
                    continue;
                }
                double bodyMinX = (double) body.minX() * cell;
                double bodyMinZ = (double) body.minZ() * cell;
                if (bodyMinX > maxX || bodyMinZ > maxZ || bodyMinX + body.width() * cell < minX || bodyMinZ + body.depth() * cell < minZ) {
                    continue;
                }
                into.add(body);
            }
        }
    }

    /** The low level's {@link #crowding} at a clump's or middling body's middle, for {@link LayeredBodies#get}. */
    private double bodyCrowding(double x, double z, float deck) {
        return crowding(LayeredLevels.grid(0), x, z, deck);
    }

    private long gridSeed(int grid) {
        return LayeredNoise.hash(seed, 0x6A1D + grid);
    }
}
