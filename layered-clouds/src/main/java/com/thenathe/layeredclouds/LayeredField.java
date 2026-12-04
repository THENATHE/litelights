package com.thenathe.layeredclouds;

import java.util.ArrayList;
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
    /** Each level's flat clouds' noise sizes, in blocks: the puffs, and the large patches that only size variation brings. */
    private final double[] puffFeature = new double[LayeredLevels.GRIDS.size()];
    private final double[] patchFeature = new double[LayeredLevels.GRIDS.size()];
    private final double patchShare;
    private final double[] headingCos = new double[LayeredLevels.GRIDS.size()];
    private final double[] headingSin = new double[LayeredLevels.GRIDS.size()];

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
        this(seed, levels, weather, bodies, build, fair, FairAmounts.of(fair, levels));
    }

    /** With the amounts given, for tests that take one kind of cloud away. */
    LayeredField(long seed, int levels, LayeredWeather weather, LayeredBodies bodies, long build, FairClouds fair, FairAmounts amounts) {
        this.seed = seed;
        this.levels = Math.clamp(levels, 1, LayeredLevels.MOST_LEVELS);
        this.weather = weather;
        this.bodies = bodies;
        this.build = build;
        this.fair = fair;
        this.amounts = amounts;
        clearPatches = ClearPatches.of(seed, fair);
        double variation = fair.variation() / 100.0;
        double largest = fair.largest() / 100.0;
        patchShare = variation * LARGE_PATCH_SHARE;
        for (LayeredLevels.Grid grid : LayeredLevels.GRIDS) {
            // Without variation every flat cloud is scaled by the largest setting; with it, the puffs shrink toward
            // SMALLEST_PATCH of the level's size and the large patches keep the largest scale.
            puffFeature[grid.index()] = grid.feature() * (largest + (SMALLEST_PATCH - largest) * variation);
            patchFeature[grid.index()] = grid.feature() * largest;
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
        // The columns only need the storms over the chunk; each body reads the whole sky at its own
        // middle, so it comes out the same from whichever chunk asks for it.
        LayeredWeather near = weather.within(minX, minZ, maxX, maxZ);
        LayeredWeather.Sample sample = new LayeredWeather.Sample();
        int puffOctaves = LayeredNoise.octavesFor(puffFeature[grid.index()], box);
        int patchOctaves = LayeredNoise.octavesFor(patchFeature[grid.index()], box);
        int deckOctaves = LayeredNoise.octavesFor(DECK_FEATURE, box);
        List<LayeredBodies.Body> overlapping = key.grid() == 0 ? bodiesOver(minX, minZ, maxX, maxZ, box, sample) : List.of();

        for (int z = -1; z <= ChunkKey.CELLS; z++) {
            for (int x = -1; x <= ChunkKey.CELLS; x++) {
                int baseCellX = (key.firstCellX() / scale + x) * scale;
                int baseCellZ = (key.firstCellZ() / scale + z) * scale;
                double pointX = (baseCellX + scale * 0.5) * grid.cell();
                double pointZ = (baseCellZ + scale * 0.5) * grid.cell();
                near.sample(pointX, pointZ, sample);
                long low = 0L;
                long high = 0L;
                float storm = 0.0f;
                int flat = flatSteps(grid, pointX, pointZ, puffOctaves, patchOctaves, sample.deck);
                if (flat > 0) {
                    low = StepBits.lowRange(0, flat);
                    storm = sample.storm * 0.5f;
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
                    }
                    int cellX = baseCellX + scale / 2;
                    int cellZ = baseCellZ + scale / 2;
                    for (LayeredBodies.Body body : overlapping) {
                        if (body.covers(cellX, cellZ)) {
                            int index = body.index(cellX, cellZ);
                            if ((body.low()[index] | body.high()[index]) != 0L) {
                                low |= body.low()[index];
                                high |= body.high()[index];
                                storm = Math.max(storm, body.storm() / 31.0f);
                            }
                        }
                    }
                }
                int index = ChunkVoxels.index(x, z);
                into.low[index] = low;
                into.high[index] = high;
                into.storm[index] = (byte) Math.round(Math.clamp(storm, 0.0f, 1.0f) * 31.0f);
            }
        }
    }

    /**
     * How many steps thick a level's flat cloud is at a point, or 0 for none.
     *
     * @param deck the deck at the point, which thickens or thins the level by its numbers
     */
    int flatSteps(LayeredLevels.Grid grid, double x, double z, int puffOctaves, int patchOctaves, float deck) {
        long gridSeed = gridSeed(grid.index());
        double region = LayeredNoise.value(LayeredNoise.hash(gridSeed, 0x2E61), x / REGION_SIZE, z / REGION_SIZE);
        // The density thins or thickens the fair-weather cover; as the overcast closes in it goes back to the weather's own.
        double levelShare = (grid.index() == 0 ? amounts.lowFlat() : amounts.flat()) * clearPatches.keep(x, z);
        double fairShare = levelShare + (1.0 - levelShare) * deck;
        double amount = grid.cover() * fairShare * (0.25 + 1.5 * region);
        amount *= 1.0 + (grid.inRain() - 1.0) * deck;
        amount = Math.min(amount, 0.92);
        if (amount <= 0.0) {
            return 0;
        }
        if (patchShare == 0.0) {
            return layerSteps(grid, gridSeed, puffFeature[grid.index()], puffOctaves, amount, x, z);
        }
        // Two noises of different sizes, their covers chosen so that together (each lying independently of the
        // other) they cover the same share of the sky as one would.
        double patchAmount = amount * patchShare;
        double puffAmount = (amount - patchAmount) / (1.0 - patchAmount);
        int puffs = layerSteps(grid, gridSeed, puffFeature[grid.index()], puffOctaves, puffAmount, x, z);
        int patches = layerSteps(grid, LayeredNoise.hash(gridSeed, 0xB16), patchFeature[grid.index()], patchOctaves, patchAmount, x, z);
        return Math.max(puffs, patches);
    }

    /** How many steps thick one noise's flat cloud is at a point, or 0 for none, where it covers {@code amount} of the sky. */
    private int layerSteps(LayeredLevels.Grid grid, long noiseSeed, double feature, int octaves, double amount, double x, double z) {
        double cos = headingCos[grid.index()];
        double sin = headingSin[grid.index()];
        double stretchRoot = Math.sqrt(grid.stretch());
        double along = (x * cos + z * sin) / (feature * stretchRoot);
        double across = (z * cos - x * sin) / (feature / stretchRoot);
        double share = LayeredNoise.evenFractal(noiseSeed, along, across, octaves);
        if (share >= amount) {
            return 0;
        }
        // Thickest in the middle of a cloud, where the noise is furthest under the cut.
        int steps = 1 + (int) ((amount - share) / amount * grid.flatSteps() * 1.4);
        return Math.min(steps, grid.flatSteps());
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
                    amounts, clearPatches);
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

    private long gridSeed(int grid) {
        return LayeredNoise.hash(seed, 0x6A1D + grid);
    }
}
