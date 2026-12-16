package com.thenathe.litelights.render.feature.farterrain.seed;

import com.thenathe.litelights.render.feature.farterrain.land.FarMesher;
import com.thenathe.litelights.render.feature.farterrain.land.TileVoxels;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.BlockColumn;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseColumn;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.carver.WorldCarver;
import net.minecraft.world.level.levelgen.densityfunction.DensitySampler;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.densityfunction.ScopedDensityBuffer;
import net.minecraft.world.level.levelgen.material.MaterialRuleContext;
import net.minecraft.world.level.levelgen.material.MaterialSystem;
import net.minecraft.world.level.levelgen.material.rule.BlockRule;
import net.minecraft.world.level.levelgen.material.rule.MaterialRule;
import net.minecraft.world.level.levelgen.material.rule.RuleEvaluator;
import net.minecraft.world.level.levelgen.material.rule.SequenceRule;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

/**
 * A square of the game's terrain, column by column, worked out from the seed the way the game's
 * own terrain step works it out (ChunkTerrainBuilder.fillChunk since 26.4), without a chunk: the
 * dimension's compiled final density and aquifer give each block's substance (solid, water, lava
 * or air), then the dimension's material rules (the game's own rule evaluator) give the solid
 * blocks that can show their material, with the badlands and iceberg extensions the game adds
 * there. On the squares features are placed on, the game's carvers cut in during the same walk
 * down each column, as 26.4 cuts them. Features and structures are not run here
 * ({@link Decorations}); {@link Canopies} stands in for the trees.
 *
 * <p>Two shapes of square: every block column of an area (level 0 and 1 tiles, sampled as one
 * volume, which is how a chunk is sampled and gives the same values), or every {@code step}
 * blocks on a grid of corners (coarser tiles), each column sampled on its own at a noise-cell
 * corner, so only the cells' corners in that column are computed and nothing is interpolated
 * across the gaps. The game interpolates density within cells of 4 by 8 by 4 blocks (overworld),
 * so a column on a corner is exact in every block of its height.
 *
 * <p>One per worker thread: everything here is scratch room reused tile after tile.
 */
final class TerrainColumns {
    /** At full detail rules are run on every solid block this far under the column's top... */
    private static final int SURFACE_DEPTH = 12;
    /** ...on the blocks this close over a cave or overhang's ceiling (sandstone under sand and the like)... */
    private static final int CEILING_DEPTH = 4;
    /** From this grid step up each column gets an aquifer of its own (see {@link #sample(int, int, int, int, int)}). */
    private static final int COLUMN_AQUIFER_STEP = 64;
    /** Bits a long: the voxel row masks below are this many voxel rows a word. */
    private static final int ROWS_A_WORD = 64;
    /** From this grid step up (level 3, voxels of 8 blocks) a column is sampled only round its ground ({@link #searchColumns}). */
    static final int SEARCH_STEP = 8;
    /**
     * The window sampled round the router's estimate of the ground: from this far under it to this
     * far over it, in rows of the noise's own cells. Over 27,000 coarse columns of vanilla's
     * overworld the ground stood from 5 under the estimate to 47 over it in 98 of 100 (median 13 over).
     */
    private static final int WINDOW_BELOW = 16;
    private static final int WINDOW_ABOVE = 64;
    /** How much further a window reaches each time the ground isn't in it. */
    private static final int WIDEN = 64;
    /** The density's own cell height in the vanilla overworld; windows start and end on it, so they cut no cell. */
    private static final int CELL_HEIGHT = 8;
    /**
     * How far under the lowest estimate of a near tile's ground its band starts: the lowest
     * estimate over a square is already well under most of its columns, and this keeps the
     * mouths of caves and the floors of most ravines that open there.
     */
    private static final int BAND_BELOW = 32;

    private final PredictionInputs inputs;
    private final int minY;
    private final int height;
    private final NoiseGeneratorSettings settings;
    private final Aquifer.FluidPicker fluids;
    /** The aquifers' own randomness, as the game's NoiseChunk takes it; for the grid's columns, each with its own aquifer. */
    private final PositionalRandomFactory aquiferRandom;
    private final LevelHeightAccessor heights;
    private final VerticalAnchor.Context anchors;
    private final BlockState defaultBlock;
    private final NoiseBiomeResolver resolver;
    private final Long2ObjectOpenHashMap<Holder<Biome>> noiseBiomes = new Long2ObjectOpenHashMap<>();
    private final BiomeManager biomeManager;

    // The square last sampled.
    int size;
    int step;
    /** Blocks a voxel of the tile being made: only the top block of each voxel's rows is ever seen. */
    int voxel = 1;
    int originX;
    int originZ;
    /** Per column (x + z * size), its blocks from minY up. */
    BlockState[][] columns = new BlockState[0][];
    /** Per column, the row of its highest block that isn't air, -1 if none. */
    int[] tops = new int[0];
    /**
     * Per column, the biome at its top, as a chunk stores it: since 26.4 a chunk keeps every block's
     * zoomed biome, which is also the one features and the game's tints look up there.
     */
    @SuppressWarnings("unchecked")
    Holder<Biome>[] biomes = new Holder[0];
    /**
     * Coarse tiles only: per column, a bit per voxel row ({@link #wordsAColumn} longs a column) for
     * the rows where a voxel this column is part of could show a face, so the surface rules run
     * there and not in the rock no face of the tile will ever show ({@link #markSeenRows}).
     */
    private long[] seenRows = new long[0];
    private long[] openRows = new long[0];
    private long[] voxelOpen = new long[0];
    private int wordsAColumn;
    /** For the test that predicted land is the same: run the rules on every voxel's top row, as up to 1.1.4. */
    boolean rulesOnEveryRow;
    /** For the test that predicted land is the game's: the rules on every solid block, as the game runs them. */
    boolean rulesOnEveryBlock;
    /** For the test that predicted land is the same: one aquifer over the whole grid, as up to 1.2.3. */
    boolean oneAquifer;
    /**
     * A level-1 square whose level-0 tiles are made from it too (TerrainSampler.sampleWithChildren):
     * the rules also run where full detail runs them.
     */
    boolean fullDetailRulesToo;
    /**
     * A chunk-aligned square of every block column (Decorations' squares): the game's carvers (caves
     * and ravines) cut into it after its surfaces, as the game's terrain step cuts them.
     */
    boolean carving;
    /**
     * Coarse grids (step {@link #SEARCH_STEP} and up) sample each column only round its ground,
     * found from the router's own estimate (speed item 1): set by TerrainSampler, and taken only
     * where the dimension's estimate varies (not the Nether's or the End's constant).
     */
    boolean surfaceSearch;
    /** Coarse columns whose window had to reach further to find the ground, for tests and readings. */
    long windowsWidened;
    /**
     * Near tiles (steps under {@link #SEARCH_STEP}, refining's carved squares aside) sample their
     * volume only in a band of rows round the estimated ground (speed item 2): set by TerrainSampler.
     */
    boolean verticalBand;
    /** Near squares whose band had to be made taller to hold the ground, for tests and readings. */
    long bandsWidened;
    /**
     * Whether far terrain leaves out faces on unlit air where this land is drawn (dimensions with
     * sky light, FarMesher's cave culling): only there is a closed cave never seen, so only there
     * are the rules left out beside one. Set by TerrainSampler.
     */
    boolean caveCulling = true;
    /**
     * For the test that predicted land is the same: the rules beside every opening, closed caves
     * included, and on the rock under the rows sampled, as up to 1.3.6.
     */
    boolean rulesBesideHiddenOpenings;
    /** Material rules run, for tests and readings. */
    long rulesRun;
    /** Which blocks light or shade can reach, on a square of every block column whose rules level 0 needs ({@link #findReach}). */
    private final OpenReach reach = new OpenReach();
    /** Which voxels light or shade can reach, on a coarse tile's square ({@link #findReach}). */
    private final OpenReach voxelReach = new OpenReach();
    /** The sampled columns of one voxel column, scratch for {@link #findReachedVoxels}. */
    private int[] voxelSources = new int[4];
    /** Whether {@link #reach} and {@link #voxelReach} hold the square last sampled; off where closed caves may be seen or the old way is asked for. */
    private boolean reachKnown;
    /** The row a voxel under the lowest row any density was sampled in: under it is rock the noise never gave, and no rules run. */
    private int floorRow;
    /** The band of rows the square last sampled was sampled in. */
    private int bandBottom;
    private int bandTop;
    /** The router's estimate of the ground ({@code chunkSurfaceLevel}), sampled on its own for the bands. */
    private final DensitySampler.Bound groundEstimate;
    /** Whether the dimension's estimate of the ground varies (the search needs it; constant in the Nether and the End). */
    private final boolean estimateVaries;
    /** The searched columns' windows: where each starts, and its density row by row. */
    private int[] windowBottoms = new int[0];
    private float[][] windowDensities = new float[0][];

    private final BlockPos.MutableBlockPos scratch = new BlockPos.MutableBlockPos();
    /** Nanoseconds in each step ({@link SeedTimings.Step}) since the sampler last handed them on to SeedTimings. */
    final long[] stepNanos = new long[SeedTimings.Step.values().length];

    TerrainColumns(PredictionInputs inputs, int minY, int height) {
        this.inputs = inputs;
        this.minY = minY;
        this.height = height;
        this.settings = inputs.settings();
        this.fluids = fluidPicker(inputs.generator(), settings);
        this.aquiferRandom = inputs.randomState().getOrCreateRandomFactory(Identifier.withDefaultNamespace("aquifer"));
        this.heights = LevelHeightAccessor.create(minY, height);
        this.anchors = inputs.randomState().verticalAnchors();
        var estimateRange = settings.noiseRouter().chunkSurfaceLevel().range();
        this.estimateVaries = estimateRange.min() < estimateRange.max();
        this.groundEstimate = inputs.randomState().samplersWithContext(SamplerContext.EMPTY_UNCACHED).get(settings.noiseRouter().chunkSurfaceLevel());
        this.defaultBlock = restingMaterial(settings.materialRule().value());
        SamplerContext climateContext = SamplerContext.builder().enableCaches().build();
        NoiseBiomeResolver uncached = inputs.biomeSource().createResolver(inputs.randomState().createClimateSampler(climateContext));
        int lowestQuart = QuartPos.fromBlock(minY);
        int highestQuart = QuartPos.fromBlock(minY + height - 1);
        // Columns side by side share their quarts, and the material rules ask for the zoomed biome
        // of every block they look at (eight quarts each): kept per square, they are worked out once.
        // A chunk keeps the noise biomes of its own height only, and answers above and below with its
        // highest and lowest (NoiseBiomeChunk), so the zoom near the world's top and floor does too.
        this.resolver = (quartX, quartY, quartZ) -> {
            quartY = Math.clamp(quartY, lowestQuart, highestQuart);
            long key = BlockPos.asLong(quartX, quartY, quartZ);
            Holder<Biome> known = noiseBiomes.get(key);
            if (known == null) {
                known = uncached.getNoiseBiome(quartX, quartY, quartZ);
                noiseBiomes.put(key, known);
            }
            return known;
        };
        this.biomeManager = new BiomeManager(resolver, BiomeManager.obfuscateSeed(inputs.seed()));
    }

    int minY() {
        return minY;
    }

    int height() {
        return height;
    }

    /** The noise biome of a block, as a chunk stores it. */
    Holder<Biome> noiseBiome(int blockX, int blockY, int blockZ) {
        return resolver.getNoiseBiome(QuartPos.fromBlock(blockX), QuartPos.fromBlock(blockY), QuartPos.fromBlock(blockZ));
    }

    /**
     * The game's carvers over the square, chunk by chunk, as its terrain step runs them
     * (NoiseBasedChunkGenerator.generateCarvingMask): every carver of each chunk within eight
     * chunks round (by the biome at that chunk's corner, at y 0) that starts there, with the seed
     * the game gives it, cuts what reaches this chunk into the chunk's mask. Null for a chunk
     * nothing cuts into. The walk down each column then opens the cut blocks ({@link #surfaceColumn}).
     */
    private CarvingMask[] carvingMasks() {
        int chunks = size >> 4;
        CarvingMask[] masks = new CarvingMask[chunks * chunks];
        WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
        long seed = inputs.randomState().seed();
        int bottomY = Math.max(anchors.minY(), heights.getMinY()) + 1;
        int topY = Math.min(anchors.maxY(), heights.getMaxY()) - 7;
        for (int chunkZ = 0; chunkZ < chunks; chunkZ++) {
            for (int chunkX = 0; chunkX < chunks; chunkX++) {
                ChunkPos target = new ChunkPos((originX >> 4) + chunkX, (originZ >> 4) + chunkZ);
                CarvingMask mask = new CarvingMask(bottomY, topY);
                for (int dx = -8; dx <= 8; dx++) {
                    for (int dz = -8; dz <= 8; dz++) {
                        ChunkPos source = new ChunkPos(target.x() + dx, target.z() + dz);
                        Holder<Biome> biome = resolver.getNoiseBiome(QuartPos.fromBlock(source.getMinBlockX()), 0, QuartPos.fromBlock(source.getMinBlockZ()));
                        int index = 0;
                        for (Holder<WorldCarver> carver : biome.value().getGenerationSettings().getCarvers()) {
                            random.setLargeFeatureSeed(seed + index, source.x(), source.z());
                            if (carver.value().isStartChunk(random)) {
                                // The chunk being cut, then the chunk the carver starts in, as the game passes them.
                                carver.value().carve(anchors, random, target, source, mask);
                            }
                            index++;
                        }
                    }
                }
                masks[chunkX + chunkZ * chunks] = mask.isEmpty() ? null : mask;
            }
        }
        return masks;
    }

    /** The carving mask's column for a column of the square, or null where nothing cuts. */
    private static CarvingMask.@Nullable Column carvedColumn(CarvingMask @Nullable [] masks, int squareSize, int x, int z) {
        if (masks == null) {
            return null;
        }
        CarvingMask mask = masks[(x >> 4) + (z >> 4) * (squareSize >> 4)];
        return mask == null ? null : mask.getColumn(x & 15, z & 15);
    }

    /** Columns whose top the carvers lowered by {@link #OPENING_DEPTH} or more, for QA (TerrainSampler.openings). */
    private void noteOpenings(int[] before) {
        for (int i = 0; i < tops.length; i++) {
            if (before[i] - tops[i] >= OPENING_DEPTH) {
                TerrainSampler.noteOpening(originX + i % size, originZ + i / size, before[i] - tops[i]);
            }
        }
    }

    /** A column whose top the carvers lowered by this much or more opens the surface (a ravine, a cave's mouth). */
    private static final int OPENING_DEPTH = 8;

    /** For tests: the row under which the rules weren't run on the square last sampled (0 when they ran everywhere). */
    int floorRow() {
        return floorRow;
    }

    /** Each column's top, and the biome there, worked out again after something was placed on them (Decorations). */
    void findTops() {
        for (int i = 0; i < columns.length; i++) {
            BlockState[] column = columns[i];
            int top = -1;
            for (int row = column.length - 1; row >= 0; row--) {
                if (column[row] != null && !column[row].isAir()) {
                    top = row;
                    break;
                }
            }
            tops[i] = top;
            biomes[i] = zoomedBiome(originX + (i % size) * step, minY + Math.max(top, 0), originZ + (i / size) * step);
        }
    }

    /**
     * The biome the game's block-level lookups see (zoomed, fuzzed by the seed's hash), as a chunk
     * keeps it since 26.4 (CachedChunkBiomeResolver), heights outside the world taken at its edge.
     */
    Holder<Biome> zoomedBiome(int blockX, int blockY, int blockZ) {
        return biomeManager.getBiome(blockX, Math.clamp(blockY, minY, minY + height - 1), blockZ);
    }

    /**
     * Samples a square of {@code size} by {@code size} columns from (originX, originZ), {@code step}
     * blocks apart. With step 1 the square is one volume; otherwise every column stands on a
     * noise-cell corner (the origin and step must be multiples of the cell width).
     */
    void sample(int originX, int originZ, int size, int step) {
        sample(originX, originZ, size, step, step);
    }

    /** As above, for a tile whose voxels are {@code voxel} blocks: surface rules run only where a voxel's look comes from. */
    void sample(int originX, int originZ, int size, int step, int voxel) {
        this.voxel = voxel;
        this.originX = originX;
        this.originZ = originZ;
        this.size = size;
        this.step = step;
        int count = size * size;
        if (columns.length != count) {
            columns = new BlockState[count][];
            tops = new int[count];
            @SuppressWarnings("unchecked")
            Holder<Biome>[] made = new Holder[count];
            biomes = made;
        }
        for (int i = 0; i < count; i++) {
            if (columns[i] == null || columns[i].length != height) {
                columns[i] = new BlockState[height];
            }
        }
        noiseBiomes.clear();
        // On a wide grid the noise chunk is made for the first column only and each column gets an
        // aquifer of its own: an aquifer works out the surface level over its whole volume, every
        // four blocks, when it is made, which over a level-7 tile's 4,096 blocks square was most of
        // the tile's time (seedgen-124: 1.95 s a tile against 0.27). Its answers at a block don't
        // depend on the volume. On narrower grids one aquifer for all costs less.
        boolean aquiferPerColumn = step >= COLUMN_AQUIFER_STEP && !oneAquifer;
        boolean search = surfaceSearch && step >= SEARCH_STEP && estimateVaries;
        boolean banded = verticalBand && step < SEARCH_STEP && !carving && estimateVaries;
        bandBottom = minY;
        bandTop = minY + height - 1;
        if (banded) {
            estimateBand();
        }
        while (!sampleVolume(search, aquiferPerColumn, banded)) {
            bandsWidened++;
        }
        for (int i = 0; i < count; i++) {
            int top = tops[i];
            int blockX = originX + (i % size) * step;
            int blockZ = originZ + (i / size) * step;
            biomes[i] = zoomedBiome(blockX, minY + Math.max(top, 0), blockZ);
        }
    }

    /**
     * The square's columns and their surfaces from one noise chunk. False, with nothing finished,
     * when a banded square's ground reached out of its band: the band is widened for another try.
     */
    private boolean sampleVolume(boolean search, boolean aquiferPerColumn, boolean banded) {
        // Searched columns sample their own windows, so the noise chunk is only their samplers' home.
        DensityVolume volume = search ? new DensityVolume(1, 1, 1, originX, minY, originZ)
            : aquiferPerColumn ? new DensityVolume(1, height, 1, originX, minY, originZ)
            : new DensityVolume(size, bandTop - bandBottom + 1, size, originX, bandBottom, originZ, step, 1, step);
        // Since 26.4 the noise chunk samples its whole volume as it is made, so its columns are read
        // from it (the game's own NoiseChunk.prepareColumn) rather than sampled a second time. On the
        // stepped grid every column stands on a noise cell's corner, so its blocks are exact.
        long clock = System.nanoTime();
        try (NoiseChunk noise = new NoiseChunk(inputs.randomState(), volume, ContextMap.EMPTY, settings.noiseRouter().finalDensity(),
            settings.aquifers().orElse(null), fluids)) {
            clock = lap(SeedTimings.Step.NOISE, clock);
            if (search) {
                searchColumns(noise, aquiferPerColumn);
                clock = System.nanoTime();
            } else if (aquiferPerColumn) {
                DensitySampler.Bound finalDensity = noise.cachingSamplers().get(settings.noiseRouter().finalDensity());
                for (int z = 0; z < size; z++) {
                    for (int x = 0; x < size; x++) {
                        int blockX = originX + x * step;
                        int blockZ = originZ + z * step;
                        DensityVolume column = new DensityVolume(1, height, 1, blockX, minY, blockZ);
                        Aquifer columnAquifer = settings.aquifers().isPresent()
                            ? settings.aquifers().get().create(noise.cachingSamplers(), aquiferRandom, column, fluids) : noise.aquifer();
                        try (ScopedDensityBuffer density = finalDensity.sampleVolume(column)) {
                            fillColumn(x + z * size, blockX, blockZ, density, column, columnAquifer);
                        }
                    }
                }
                clock = lap(SeedTimings.Step.COLUMNS, clock);
            } else {
                int firstRow = bandBottom - minY;
                boolean groundAbove = false;
                boolean groundBelow = false;
                for (int z = 0; z < size; z++) {
                    for (int x = 0; x < size; x++) {
                        NoiseColumn column = noise.prepareColumn(x, z);
                        if (banded) {
                            groundAbove |= solidAtTop(column);
                            groundBelow |= noSolid(column);
                        }
                        fillColumn(x + z * size, originX + x * step, originZ + z * step, column, firstRow);
                    }
                }
                clock = lap(SeedTimings.Step.COLUMNS, clock);
                int worldTop = minY + height - 1;
                if (groundAbove && bandTop < worldTop || groundBelow && bandBottom > minY) {
                    if (groundAbove) {
                        bandTop = Math.min(worldTop, bandTop + WIDEN);
                    }
                    if (groundBelow) {
                        bandBottom = Math.max(minY, bandBottom - WIDEN);
                    }
                    return false;
                }
            }
            findReach(search);
            if (voxel > 1) {
                markSeenRows();
            }
            clock = lap(SeedTimings.Step.SEEN_ROWS, clock);
            CarvingMask[] masks = carving && step == 1 ? carvingMasks() : null;
            if (masks != null) {
                clock = lap(SeedTimings.Step.CARVERS, clock);
            }
            int[] uncut = masks != null ? tops.clone() : null;
            buildSurfaces(noise, masks);
            if (uncut != null) {
                noteOpenings(uncut);
            }
            lap(SeedTimings.Step.RULES, clock);
        }
        return true;
    }

    /**
     * Coarse columns found round their ground instead of sampled whole (seedgen-techniques, speed
     * item 1). The router's own estimate of the ground (chunkSurfaceLevel, the same smooth surface
     * the game's aquifers and material rules start from) is read for the whole grid at once; each
     * column's density is sampled only in a window from a little under it to well over it, cut on
     * the density's cells so every row is exact. Where the window's top is still solid the ground is
     * higher, and where nothing in it is solid (a cave's mouth, a ravine) it is lower: the window
     * reaches further that way until it holds the ground's top. Under the window the column is solid
     * rock and over it the open air or the sea, as the game's aquifers give them there; the aquifer
     * runs only in the window, over the band all the windows span. What this leaves out stays under
     * the ground or inside a coarse voxel: caves below the window, and land standing clear over the
     * window's top (an overhang more than 64 blocks over the estimate), which the tests count.
     */
    private void searchColumns(NoiseChunk noise, boolean aquiferPerColumn) {
        long clock = System.nanoTime();
        DensitySampler.Bound density = noise.cachingSamplers().get(settings.noiseRouter().finalDensity());
        DensitySampler.Bound estimate = noise.cachingSamplers().get(settings.noiseRouter().chunkSurfaceLevel());
        int count = size * size;
        if (windowBottoms.length != count) {
            windowBottoms = new int[count];
            windowDensities = new float[count][];
        }
        int worldTop = minY + height - 1;
        DensityVolume plane = new DensityVolume(size, 1, size, originX, 0, originZ, step, 1, step);
        int bandBottom = Integer.MAX_VALUE;
        int bandTop = Integer.MIN_VALUE;
        try (ScopedDensityBuffer estimates = estimate.sampleVolume(plane)) {
            for (int z = 0; z < size; z++) {
                for (int x = 0; x < size; x++) {
                    int index = x + z * size;
                    int blockX = originX + x * step;
                    int blockZ = originZ + z * step;
                    int ground = Mth.floor(estimates.get(plane.indexUnchecked(x, 0, z)));
                    int bottom = Math.max(minY, Math.floorDiv(ground - WINDOW_BELOW - minY, CELL_HEIGHT) * CELL_HEIGHT + minY);
                    int top = Math.min(worldTop, bottom + WINDOW_BELOW + WINDOW_ABOVE + CELL_HEIGHT - 1);
                    float[] window = sampleWindow(density, blockX, blockZ, bottom, top);
                    while (true) {
                        if (window[window.length - 1] > 0.0f && top < worldTop) {
                            top = Math.min(worldTop, top + WIDEN);
                        } else if (!anySolid(window) && bottom > minY) {
                            bottom = Math.max(minY, bottom - WIDEN);
                        } else {
                            break;
                        }
                        windowsWidened++;
                        window = sampleWindow(density, blockX, blockZ, bottom, top);
                    }
                    windowBottoms[index] = bottom;
                    windowDensities[index] = window;
                    bandBottom = Math.min(bandBottom, bottom);
                    bandTop = Math.max(bandTop, top);
                }
            }
        }
        clock = lap(SeedTimings.Step.NOISE, clock);
        Aquifer shared = aquiferPerColumn ? null
            : aquiferOver(noise, new DensityVolume(size, bandTop - bandBottom + 1, size, originX, bandBottom, originZ, step, 1, step));
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                int index = x + z * size;
                int blockX = originX + x * step;
                int blockZ = originZ + z * step;
                int bottom = windowBottoms[index];
                float[] window = windowDensities[index];
                Aquifer aquifer = shared != null ? shared : aquiferOver(noise, new DensityVolume(1, window.length, 1, blockX, bottom, blockZ));
                fillSearchedColumn(index, blockX, blockZ, bottom, window, aquifer);
            }
        }
        lap(SeedTimings.Step.COLUMNS, clock);
    }

    private float[] sampleWindow(DensitySampler.Bound density, int blockX, int blockZ, int bottom, int top) {
        DensityVolume window = new DensityVolume(1, top - bottom + 1, 1, blockX, bottom, blockZ);
        float[] values = new float[window.sizeY()];
        try (ScopedDensityBuffer sampled = density.sampleVolume(window)) {
            for (int row = 0; row < values.length; row++) {
                values[row] = sampled.get(window.indexUnchecked(0, row, 0));
            }
        }
        return values;
    }

    private static boolean anySolid(float[] window) {
        for (float value : window) {
            if (value > 0.0f) {
                return true;
            }
        }
        return false;
    }

    private Aquifer aquiferOver(NoiseChunk noise, DensityVolume volume) {
        return settings.aquifers().isPresent() ? settings.aquifers().get().create(noise.cachingSamplers(), aquiferRandom, volume, fluids)
            : Aquifer.createDisabled(fluids);
    }

    /** A searched column: rock under its window, the aquifer's substances in it, the open air or the sea over it. */
    private void fillSearchedColumn(int index, int blockX, int blockZ, int bottom, float[] window, Aquifer aquifer) {
        BlockState[] column = columns[index];
        int firstRow = bottom - minY;
        int lastRow = firstRow + window.length - 1;
        int top = -1;
        for (int row = height - 1; row >= 0; row--) {
            int blockY = minY + row;
            BlockState state;
            if (row > lastRow) {
                state = fluids.computeFluid(blockX, blockY, blockZ).at(blockY);
            } else if (row >= firstRow) {
                state = aquifer.computeSubstance(blockX, blockY, blockZ, window[row - firstRow]);
                if (state == NoiseColumn.SOLID) {
                    state = defaultBlock;
                }
            } else {
                state = defaultBlock;
            }
            column[row] = state;
            if (top < 0 && !state.isAir()) {
                top = row;
            }
        }
        tops[index] = top;
    }

    /** Adds the time since {@code since} to a step's count ({@link #stepNanos}) and returns now. */
    long lap(SeedTimings.Step step, long since) {
        long now = System.nanoTime();
        stepNanos[step.ordinal()] += now - since;
        return now;
    }

    /**
     * A column of the noise chunk's substances: air, fluids as they are, the solid blocks as
     * {@link #defaultBlock} until the rules run. A banded chunk's columns start {@code firstRow}
     * rows up; under the band is rock and over it the open air or the sea.
     */
    private void fillColumn(int index, int blockX, int blockZ, NoiseColumn noise, int firstRow) {
        BlockState[] column = columns[index];
        int lastRow = firstRow + noise.sizeY() - 1;
        int top = -1;
        for (int row = height - 1; row > lastRow; row--) {
            int blockY = minY + row;
            BlockState state = fluids.computeFluid(blockX, blockY, blockZ).at(blockY);
            column[row] = state;
            if (top < 0 && !state.isAir()) {
                top = row;
            }
        }
        int bandTop = noise.topIndexY();
        Arrays.fill(column, firstRow + bandTop + 1, lastRow + 1, Blocks.AIR.defaultBlockState());
        for (int row = bandTop; row >= 0; row--) {
            BlockState state = noise.getBlockForIndex(row);
            column[firstRow + row] = state == NoiseColumn.SOLID ? defaultBlock : state;
        }
        Arrays.fill(column, 0, firstRow, defaultBlock);
        if (top < 0) {
            // Nothing over the band; with the band empty, the rock under it is the top.
            top = bandTop >= 0 ? firstRow + bandTop : firstRow - 1;
        }
        tops[index] = top;
    }

    /** Whether a banded chunk's column is solid in the band's top row, so the ground reaches higher. */
    private static boolean solidAtTop(NoiseColumn noise) {
        return noise.topIndexY() == noise.sizeY() - 1 && noise.getBlockForIndex(noise.topIndexY()) == NoiseColumn.SOLID;
    }

    /** Whether a banded chunk's column has no solid block in the band, so its ground lies lower. */
    private static boolean noSolid(NoiseColumn noise) {
        for (int row = noise.topIndexY(); row >= 0; row--) {
            if (noise.getBlockForIndex(row) == NoiseColumn.SOLID) {
                return false;
            }
        }
        return true;
    }

    /**
     * The rows near tiles are sampled in (speed item 2): from a little under the lowest of the
     * router's estimates of the ground over the square to well over the highest, cut on the
     * density's cells. Sets {@link #bandBottom} and {@link #bandTop}.
     */
    private void estimateBand() {
        DensityVolume plane = new DensityVolume(size, 1, size, originX, 0, originZ, step, 1, step);
        float lowest = Float.POSITIVE_INFINITY;
        float highest = Float.NEGATIVE_INFINITY;
        try (ScopedDensityBuffer estimates = groundEstimate.sampleVolume(plane)) {
            for (int i = 0; i < plane.size(); i++) {
                float ground = estimates.get(i);
                lowest = Math.min(lowest, ground);
                highest = Math.max(highest, ground);
            }
        }
        int worldTop = minY + height - 1;
        bandBottom = Math.max(minY, Math.floorDiv(Mth.floor(lowest) - BAND_BELOW - minY, CELL_HEIGHT) * CELL_HEIGHT + minY);
        int over = Mth.floor(highest) + WINDOW_ABOVE;
        bandTop = Math.min(worldTop, Math.floorDiv(over - minY, CELL_HEIGHT) * CELL_HEIGHT + minY + CELL_HEIGHT - 1);
    }

    /** A column sampled on its own, with an aquifer of its own (the widest grids). */
    private void fillColumn(int index, int blockX, int blockZ, ScopedDensityBuffer density, DensityVolume volume, Aquifer aquifer) {
        BlockState[] column = columns[index];
        int top = -1;
        for (int row = height - 1; row >= 0; row--) {
            int blockY = minY + row;
            float value = density.get(volume.indexUnchecked(0, row, 0));
            BlockState state = aquifer.computeSubstance(blockX, blockY, blockZ, value);
            if (state == null) {
                state = defaultBlock;
            }
            column[row] = state;
            if (top < 0 && !state.isAir()) {
                top = row;
            }
        }
        tops[index] = top;
    }

    /**
     * The material half of the game's terrain step (ChunkTerrainBuilder.fillColumn), column by
     * column: the same walk down each column with the same solid depths and fluid heights, through
     * the dimension's own compiled rule, and on carved squares the carvers' cuts opened in the same
     * walk. The gradients the steep rule reads come from the columns either side, as the game takes
     * them from the chunk's noise heights (within the chunk at step 1, across the grid otherwise).
     */
    private void buildSurfaces(NoiseChunk noise, CarvingMask @Nullable [] masks) {
        MaterialSystem system = inputs.randomState().materialSystem();
        // A one-block expected volume: the rules' prefilled densities then fall back to sampling
        // per block, which the game does too wherever a block is outside its chunk's volume.
        DensityVolume expected = new DensityVolume(1, 1, 1, originX, minY, originZ);
        MaterialRuleContext context = MaterialContexts.create(system, inputs.randomState(), expected, noise.cachingSamplers(), this::zoomedBiome);
        RuleEvaluator rule = settings.materialRule().value().compile(context);
        int[] heightsBefore = Arrays.copyOf(tops, tops.length);
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                surfaceColumn(system, context, rule, x, z, heightsBefore, masks, noise.aquifer());
            }
        }
    }

    private void surfaceColumn(MaterialSystem system, MaterialRuleContext context, RuleEvaluator rule, int x, int z, int[] heightsBefore,
                               CarvingMask @Nullable [] masks, Aquifer aquifer) {
        int index = x + z * size;
        BlockState[] blocks = columns[index];
        int blockX = originX + x * step;
        int blockZ = originZ + z * step;
        CarvingMask.Column carved = carvedColumn(masks, size, x, z);
        int startingHeight = minY + tops[index] + 1;
        Holder<Biome> surfaceBiome = zoomedBiome(blockX, startingHeight, blockZ);
        if (surfaceBiome.is(Biomes.ERODED_BADLANDS)) {
            MaterialContexts.erodedBadlands(system, blocks, minY, blockX, blockZ, defaultBlock);
            tops[index] = topRow(blocks);
        }
        MaterialContexts.updateXZ(context, blockX, blockZ, gradientX(heightsBefore, x, z), gradientZ(heightsBefore, x, z));
        int solidAboveDepth = 0;
        int fluidHeight = Integer.MIN_VALUE;
        int nextCeilingY = Integer.MAX_VALUE;
        // The top solid block was cut away: the dirt the cut stops on is asked again as a top (it turns to grass).
        boolean carvedTopBlock = false;
        // The block above was cut open, so this one is a cave's floor and shows.
        boolean openedAbove = false;
        for (int row = tops[index]; row >= 0; row--) {
            int y = minY + row;
            boolean cut = carved != null && carved.isCarved(y);
            BlockState old = blocks[row];
            if (old.isAir()) {
                solidAboveDepth = 0;
                fluidHeight = Integer.MIN_VALUE;
                carvedTopBlock &= cut;
                openedAbove = false;
                continue;
            }
            if (!old.getFluidState().isEmpty()) {
                if (fluidHeight == Integer.MIN_VALUE) {
                    fluidHeight = y + 1;
                }
                carvedTopBlock &= cut;
                openedAbove = false;
                continue;
            }
            if (y <= nextCeilingY) {
                nextCeilingY = ceilingBelow(blocks, row);
            }
            solidAboveDepth++;
            int solidBelowDepth = y - nextCeilingY + 1;
            // The rules are the game's own and cost the most of all this; they are only run where a
            // voxel's look comes from: the top block of each voxel's rows (the one a coarse voxel
            // shows), at full detail every block a face can show, and every block a cut opens or bares.
            boolean shows = cut || carvedTopBlock || openedAbove || carvedBeside(masks, x, z, y)
                || seen(blocks, x, z, row, solidAboveDepth, solidBelowDepth);
            openedAbove = false;
            if (!shows) {
                continue;
            }
            MaterialContexts.updateY(context, solidAboveDepth, solidBelowDepth, fluidHeight, y);
            BlockState block = rule.tryApply(blockX, y, blockZ);
            rulesRun++;
            if (cut && (block == null || !block.is(BlockTags.UNCARVABLE))) {
                BlockState opened = aquifer.computeSubstance(blockX, y, blockZ, 0.0);
                if (opened != NoiseColumn.SOLID) {
                    carvedTopBlock |= solidAboveDepth == 1;
                    openedAbove = true;
                    blocks[row] = opened;
                    continue;
                }
            }
            if (carvedTopBlock) {
                if (block != null && block.is(Blocks.DIRT)) {
                    MaterialContexts.updateY(context, 1, solidBelowDepth, fluidHeight, y);
                    block = rule.tryApply(blockX, y, blockZ);
                }
                carvedTopBlock = false;
            }
            // A solid block no rule gives a material is left empty, as the game leaves it.
            blocks[row] = block != null ? block : Blocks.AIR.defaultBlockState();
        }
        tops[index] = topRow(blocks);
        if (surfaceBiome.is(Biomes.FROZEN_OCEAN) || surfaceBiome.is(Biomes.DEEP_FROZEN_OCEAN)) {
            MaterialContexts.icebergs(system, context.getMinSurfaceLevel(), surfaceBiome.value(), uncutColumn(blocks, carved), blockX, blockZ,
                startingHeight);
            tops[index] = topRow(blocks);
        }
    }

    /**
     * The lowest block of the solid run under a row, as the game finds the next cave or overhang's
     * ceiling below a block (NoiseColumn.getCeilingBelowIndex); far below the world when the run
     * reaches the floor.
     */
    private int ceilingBelow(BlockState[] blocks, int row) {
        for (int below = row - 1; below >= 0; below--) {
            if (!solid(blocks[below])) {
                return minY + below + 1;
            }
        }
        return DimensionType.WAY_BELOW_MIN_Y;
    }

    /** A block the carvers cut out of a column beside it at the same height: a cave's wall. */
    private boolean carvedBeside(CarvingMask @Nullable [] masks, int x, int z, int y) {
        if (masks == null) {
            return false;
        }
        return cutAt(masks, x - 1, z, y) || cutAt(masks, x + 1, z, y) || cutAt(masks, x, z - 1, y) || cutAt(masks, x, z + 1, y);
    }

    private boolean cutAt(CarvingMask[] masks, int x, int z, int y) {
        if (x < 0 || z < 0 || x >= size || z >= size) {
            return false;
        }
        CarvingMask.Column column = carvedColumn(masks, size, x, z);
        return column != null && column.isCarved(y);
    }

    /** A column of the square for the game's extensions to build in, leaving what the carvers cut alone as the game does. */
    private BlockColumn uncutColumn(BlockState[] blocks, CarvingMask.@Nullable Column carved) {
        return new BlockColumn() {
            @Override
            public BlockState getBlock(int blockY) {
                int row = blockY - minY;
                return row >= 0 && row < height ? blocks[row] : Blocks.AIR.defaultBlockState();
            }

            @Override
            public void setBlock(int blockY, BlockState state) {
                int row = blockY - minY;
                if (row >= 0 && row < height && (carved == null || !carved.isCarved(blockY))) {
                    blocks[row] = state;
                }
            }
        };
    }

    private boolean seen(BlockState[] blocks, int x, int z, int row, int stoneAboveDepth, int stoneBelowDepth) {
        if (rulesOnEveryBlock) {
            return true;
        }
        if (reachKnown && row < floorRow) {
            return false;
        }
        if (voxel > 1 && fullDetailRulesToo && fullDetailSeen(x, z, row, stoneAboveDepth, stoneBelowDepth)) {
            return true;
        }
        if (voxel > 1) {
            boolean showsForItsVoxel = (row + 1) % voxel == 0 || row + 1 >= height || !solid(blocks[row + 1]);
            return showsForItsVoxel && (rulesOnEveryRow || rowSeen(x + z * size, row / voxel));
        }
        return fullDetailSeen(x, z, row, stoneAboveDepth, stoneBelowDepth);
    }

    /**
     * Whether a solid block of a full-detail tile can show. Where the reach is known: beside an open
     * block light or shade reaches; on the square's edge, anywhere over the rock never sampled (a
     * face there looks across at the neighbour's land, or out over the curtain toward land never
     * seen, which shows the column's own blocks down past the tile's lowest lit cave); on the edge
     * of a level-0 tile inside a level-1 square, as deep under the surface as before (its sibling,
     * made with it, is never land unseen). Otherwise, as up to 1.3.6: near every surface, overhang
     * and opening, closed caves included.
     */
    private boolean fullDetailSeen(int x, int z, int row, int stoneAboveDepth, int stoneBelowDepth) {
        if (!reachKnown) {
            return stoneAboveDepth <= SURFACE_DEPTH || stoneBelowDepth <= CEILING_DEPTH || openSideways(x, z, row);
        }
        if (x == 0 || z == 0 || x == size - 1 || z == size - 1) {
            return true;
        }
        int column = x + z * size;
        if (fullDetailRulesToo && onChildEdge(x, z) && stoneAboveDepth <= SURFACE_DEPTH) {
            return true;
        }
        if (reach.reached(column, row + 1) || reach.reached(column, row - 1) || reach.reached(column - 1, row) || reach.reached(column + 1, row)
            || reach.reached(column - size, row) || reach.reached(column + size, row)) {
            return true;
        }
        // The rules can turn a floor into water (the game's swamp puddles at the sea's level), baring
        // the rock under it and beside it.
        return floorInView(column, row + 1) || floorInView(column - 1, row) || floorInView(column + 1, row)
            || floorInView(column - size, row) || floorInView(column + size, row);
    }

    /** A block that was solid before the rules with open air or water in view over it. */
    private boolean floorInView(int column, int row) {
        return !reach.isOpen(column, row) && reach.reached(column, row + 1);
    }

    /** A column on the edge of one of the level-0 tiles a level-1 square is cut into. */
    private static boolean onChildEdge(int x, int z) {
        int inX = x % TileVoxels.SIZE;
        int inZ = z % TileVoxels.SIZE;
        return inX == 0 || inZ == 0 || inX == TileVoxels.SIZE - 1 || inZ == TileVoxels.SIZE - 1;
    }

    /**
     * Where the rules can be left out (seedspeed-137; the owner: "no math or generation going on for
     * stuff we will nearly likely never see (like caves that dont reach the surface, anything
     * deepslate, etc)"): the rock under the rows sampled, which the noise never gave, and the walls
     * of caves no light or shade reaches. Only where far terrain leaves closed caves out
     * ({@link #caveCulling}), never on the squares features are placed on (features read the blocks
     * under the ground), not for the tests that run the rules on more, and only on a tile's own
     * shapes of square (not SelfCheck's lone columns).
     */
    private void findReach(boolean search) {
        boolean tileShaped = step == 1 || size == TileVoxels.SIZE + 1 && voxel == step;
        reachKnown = caveCulling && tileShaped && !carving && !rulesBesideHiddenOpenings && !rulesOnEveryBlock && !rulesOnEveryRow;
        floorRow = 0;
        if (!reachKnown) {
            return;
        }
        floorRow = Math.max(0, lowestSampledRow(search) - voxel);
        if (voxel == 1 || fullDetailRulesToo) {
            findReachedBlocks();
        }
        if (voxel > 1) {
            findReachedVoxels();
        }
    }

    /** The lowest row any density was sampled in: the band's, the lowest window's, or the world's floor. */
    private int lowestSampledRow(boolean search) {
        if (!search) {
            return bandBottom - minY;
        }
        int lowest = height;
        for (int i = 0; i < size * size; i++) {
            lowest = Math.min(lowest, windowBottoms[i] - minY);
        }
        return lowest;
    }

    /** How many voxels sky light carries through air at a level, from a voxel open to the sky (TerrainSampler.light). */
    private static int lightVoxels(int level) {
        return 14 / TerrainSampler.lightFall(level);
    }

    /** How many voxels shade reaches past the light at a level (FarMesher's shade). */
    private static int shadeVoxels(int level) {
        return Math.max(1, FarMesher.SHADE_REACH_BLOCKS >> level);
    }

    /**
     * Squares of every block column, for full detail's rules: every block a place, walked as far as
     * level 0's light and shade go with a little to spare. A coarser tile's voxels are walked by
     * voxel ({@link #findReachedVoxels}), level 1's too: two voxels can touch where none of their
     * blocks do, so a walk by block can miss water or air the voxels' light and shade get to.
     */
    private void findReachedBlocks() {
        reach.reset(size, size, height);
        for (int column = 0; column < size * size; column++) {
            BlockState[] blocks = columns[column];
            int highestSolid = floorRow - 1;
            for (int row = floorRow; row < height; row++) {
                BlockState state = blocks[row];
                if (solid(state)) {
                    highestSolid = row;
                    reach.cover(column, row);
                } else {
                    reach.open(column, row);
                    if (!state.isAir()) {
                        reach.cover(column, row);
                    }
                }
            }
            reach.seedFromTop(column, highestSolid + 1);
        }
        reach.seedUnderThinCovers(FarMesher.THIN_COVER_BLOCKS);
        reach.spread(lightVoxels(0) + shadeVoxels(0) + 2, shadeVoxels(0) + 2 + FarMesher.THIN_COVER_BLOCKS);
    }

    /**
     * Coarse tiles, level 1's included: a voxel is open where any block of its columns (its blocks
     * at step 1, its four corners on a grid) in its rows is, covered where it holds anything but
     * air, and lit from straight above while every voxel over it is air or water (the first that
     * isn't is its highest block's: TerrainSampler.voxelize).
     */
    private void findReachedVoxels() {
        int voxelRows = (height + voxel - 1) / voxel;
        voxelReach.reset(TileVoxels.SIZE, TileVoxels.SIZE, voxelRows);
        int floorVoxel = floorRow / voxel;
        if (voxelSources.length < voxel * voxel) {
            voxelSources = new int[voxel * voxel];
        }
        for (int vz = 0; vz < TileVoxels.SIZE; vz++) {
            for (int vx = 0; vx < TileVoxels.SIZE; vx++) {
                int voxelColumn = vx + vz * TileVoxels.SIZE;
                int sources = sourceColumns(vx, vz, voxelSources);
                boolean fromTop = true;
                int seedFrom = voxelRows;
                for (int vy = voxelRows - 1; vy >= floorVoxel; vy--) {
                    int bottom = vy * voxel;
                    int ceiling = Math.min(bottom + voxel, height) - 1;
                    int highestSolid = -1;
                    int highestFluid = -1;
                    boolean open = false;
                    for (int source = 0; source < sources; source++) {
                        BlockState[] blocks = columns[voxelSources[source]];
                        for (int row = ceiling; row >= bottom; row--) {
                            BlockState state = blocks[row];
                            if (solid(state)) {
                                highestSolid = Math.max(highestSolid, row);
                            } else {
                                open = true;
                                if (!state.isAir()) {
                                    highestFluid = Math.max(highestFluid, row);
                                }
                            }
                        }
                    }
                    if (open) {
                        voxelReach.open(voxelColumn, vy);
                    }
                    if (highestSolid >= 0 || highestFluid >= 0) {
                        voxelReach.cover(voxelColumn, vy);
                    }
                    if (fromTop && highestSolid <= highestFluid) {
                        seedFrom = vy;
                    } else {
                        fromTop = false;
                    }
                }
                voxelReach.seedFromTop(voxelColumn, seedFrom);
            }
        }
        int level = Integer.numberOfTrailingZeros(voxel);
        voxelReach.seedUnderThinCovers(FarMesher.THIN_COVER_BLOCKS >> level);
        voxelReach.spread(lightVoxels(level) + shadeVoxels(level) + 1, shadeVoxels(level) + 1);
    }

    /** The sampled columns voxel column {@code vx}, {@code vz} is made of, put in {@code into}; how many. */
    private int sourceColumns(int vx, int vz, int[] into) {
        if (step > 1) {
            into[0] = vx + vz * size;
            into[1] = vx + 1 + vz * size;
            into[2] = vx + (vz + 1) * size;
            into[3] = vx + 1 + (vz + 1) * size;
            return 4;
        }
        int count = 0;
        for (int z = vz * voxel; z < (vz + 1) * voxel; z++) {
            for (int x = vx * voxel; x < (vx + 1) * voxel; x++) {
                into[count++] = x + z * size;
            }
        }
        return count;
    }

    private boolean rowSeen(int column, int voxelRow) {
        return (seenRows[column * wordsAColumn + voxelRow / ROWS_A_WORD] & 1L << (voxelRow % ROWS_A_WORD)) != 0;
    }

    /**
     * Coarse tiles: which voxel rows of each column can show. The mesher draws a whole voxel's face
     * only toward a voxel that doesn't cover it (air or water), and the wall and curtain toward land
     * never seen only on the tile's edge, a predicted tile's every column being known; every other
     * voxel is inside the rock, and its block is never seen. A neighbour can be uncovered only if one
     * of its columns has air or fluid in its rows, so a voxel may show if it is at the tile's edge or
     * if it or any of its six neighbours has air or fluid in any of its columns: the rules run on
     * those voxels' rows, which is all a voxel's look comes from. Worked out from the substances
     * before the rules, which change rock to other rock only.
     *
     * <p>Up to 1.1.4 the rules ran on every voxel's top row down to the world's floor: at level 1
     * that was three quarters of a tile's time (DECISIONS, seedgen-speed-115).
     */
    private void markSeenRows() {
        int voxelRows = (height + voxel - 1) / voxel;
        wordsAColumn = (voxelRows + ROWS_A_WORD - 1) / ROWS_A_WORD;
        int count = size * size;
        int voxels = TileVoxels.SIZE * TileVoxels.SIZE;
        if (seenRows.length < count * wordsAColumn) {
            seenRows = new long[count * wordsAColumn];
            openRows = new long[count * wordsAColumn];
        }
        if (voxelOpen.length < voxels * wordsAColumn) {
            voxelOpen = new long[voxels * wordsAColumn];
        }
        Arrays.fill(seenRows, 0, count * wordsAColumn, 0L);
        Arrays.fill(openRows, 0, count * wordsAColumn, 0L);
        Arrays.fill(voxelOpen, 0, voxels * wordsAColumn, 0L);
        if (reachKnown && voxel > 1) {
            // On a coarse tile the reach is worked out by voxel: open where light or shade can get in.
            for (int voxelColumn = 0; voxelColumn < voxels; voxelColumn++) {
                for (int word = 0; word < wordsAColumn; word++) {
                    voxelOpen[voxelColumn * wordsAColumn + word] = voxelReach.reachedWord(voxelColumn, word);
                }
            }
        } else {
            for (int column = 0; column < count; column++) {
                BlockState[] blocks = columns[column];
                int at = column * wordsAColumn;
                for (int row = 0; row < height; row++) {
                    if (!solid(blocks[row])) {
                        int voxelRow = row / voxel;
                        openRows[at + voxelRow / ROWS_A_WORD] |= 1L << (voxelRow % ROWS_A_WORD);
                    }
                }
            }
            // A voxel is open in a row where any of its columns is.
            for (int vz = 0; vz < TileVoxels.SIZE; vz++) {
                for (int vx = 0; vx < TileVoxels.SIZE; vx++) {
                    int voxelAt = (vx + vz * TileVoxels.SIZE) * wordsAColumn;
                    forEachColumnOf(vx, vz, column -> {
                        for (int word = 0; word < wordsAColumn; word++) {
                            voxelOpen[voxelAt + word] |= openRows[column * wordsAColumn + word];
                        }
                    });
                }
            }
        }
        // On the tile's edge every row may show, but none under the rows sampled: those are rock the noise never gave.
        int floorVoxel = reachKnown ? floorRow / voxel : 0;
        long[] mayShow = new long[wordsAColumn];
        for (int vz = 0; vz < TileVoxels.SIZE; vz++) {
            for (int vx = 0; vx < TileVoxels.SIZE; vx++) {
                boolean edge = vx == 0 || vz == 0 || vx == TileVoxels.SIZE - 1 || vz == TileVoxels.SIZE - 1;
                int voxelAt = (vx + vz * TileVoxels.SIZE) * wordsAColumn;
                for (int word = 0; word < wordsAColumn; word++) {
                    if (edge) {
                        mayShow[word] = rowsFrom(floorVoxel, word);
                        continue;
                    }
                    long own = voxelOpen[voxelAt + word];
                    // The voxels over and under: this voxel's open rows a row down and a row up, carried across words.
                    long above = own >>> 1 | (word + 1 < wordsAColumn ? voxelOpen[voxelAt + word + 1] << 63 : 0L);
                    long below = own << 1 | (word > 0 ? voxelOpen[voxelAt + word - 1] >>> 63 : 0L);
                    mayShow[word] = own | above | below
                        | voxelOpen[voxelAt + word - wordsAColumn] | voxelOpen[voxelAt + word + wordsAColumn]
                        | voxelOpen[voxelAt + word - TileVoxels.SIZE * wordsAColumn] | voxelOpen[voxelAt + word + TileVoxels.SIZE * wordsAColumn];
                }
                forEachColumnOf(vx, vz, column -> {
                    for (int word = 0; word < wordsAColumn; word++) {
                        seenRows[column * wordsAColumn + word] |= mayShow[word];
                    }
                });
            }
        }
    }

    /** The bits of a word of voxel rows from {@code firstRow} up. */
    private static long rowsFrom(int firstRow, int word) {
        int first = firstRow - word * ROWS_A_WORD;
        if (first <= 0) {
            return -1L;
        }
        return first >= ROWS_A_WORD ? 0L : -1L << first;
    }

    /** The sampled columns a coarse tile's voxel column is made of (TerrainSampler.sourcesOf). */
    private void forEachColumnOf(int vx, int vz, java.util.function.IntConsumer action) {
        if (step == 1) {
            for (int z = vz * voxel; z < (vz + 1) * voxel; z++) {
                for (int x = vx * voxel; x < (vx + 1) * voxel; x++) {
                    action.accept(x + z * size);
                }
            }
        } else {
            action.accept(vx + vz * size);
            action.accept(vx + 1 + vz * size);
            action.accept(vx + (vz + 1) * size);
            action.accept(vx + 1 + (vz + 1) * size);
        }
    }

    /** A block with air or fluid beside it (a cliff's face); at the square's edge, taken as open. */
    private boolean openSideways(int x, int z, int row) {
        if (x == 0 || z == 0 || x == size - 1 || z == size - 1) {
            return true;
        }
        return !solid(columns[x - 1 + z * size][row]) || !solid(columns[x + 1 + z * size][row])
            || !solid(columns[x + (z - 1) * size][row]) || !solid(columns[x + (z + 1) * size][row]);
    }

    private static boolean solid(BlockState state) {
        return !state.isAir() && state.getFluidState().isEmpty();
    }

    private static int topRow(BlockState[] blocks) {
        for (int row = blocks.length - 1; row >= 0; row--) {
            if (!blocks[row].isAir()) {
                return row;
            }
        }
        return -1;
    }

    /**
     * The game's height difference across a column, two blocks wide, clamped inside the chunk:
     * the steep rule's input. Between grid columns {@code step} apart it is the slope scaled to two blocks.
     */
    private int gradientX(int[] heights, int x, int z) {
        if (step == 1) {
            int chunkStart = x - ((originX + x) & 15);
            int east = Math.min(x + 1, Math.min(chunkStart + 15, size - 1));
            int west = Math.max(x - 1, Math.max(chunkStart, 0));
            return heights[east + z * size] - heights[west + z * size];
        }
        int east = Math.min(x + 1, size - 1);
        int west = Math.max(x - 1, 0);
        return Math.round((heights[east + z * size] - heights[west + z * size]) * 2.0f / ((east - west) * step));
    }

    private int gradientZ(int[] heights, int x, int z) {
        if (step == 1) {
            int chunkStart = z - ((originZ + z) & 15);
            int south = Math.min(z + 1, Math.min(chunkStart + 15, size - 1));
            int north = Math.max(z - 1, Math.max(chunkStart, 0));
            return heights[x + south * size] - heights[x + north * size];
        }
        int south = Math.min(z + 1, size - 1);
        int north = Math.max(z - 1, 0);
        return Math.round((heights[x + south * size] - heights[x + north * size]) * 2.0f / ((south - north) * step));
    }

    /**
     * Snow and ice where the game's freeze-top-layer feature puts them: ice on still water at the
     * top of a column whose biome is too cold to rain there, a snow layer on solid ground where it
     * is cold enough to snow (folded onto the block under it, as far terrain stores a cover).
     */
    void freezeTops(int seaLevel, BlockState snowCover) {
        BlockState ice = Blocks.ICE.defaultBlockState();
        for (int i = 0; i < tops.length; i++) {
            int top = tops[i];
            if (top < 0) {
                continue;
            }
            BlockState[] blocks = columns[i];
            int blockX = originX + (i % size) * step;
            int blockZ = originZ + (i / size) * step;
            int blockY = minY + top;
            Biome biome = zoomedBiome(blockX, blockY, blockZ).value();
            BlockState state = blocks[top];
            if (state.getFluidState().is(Fluids.WATER) && state.getFluidState().isSource()) {
                if (!biome.warmEnoughToRain(scratch.set(blockX, blockY, blockZ), seaLevel)) {
                    blocks[top] = ice;
                }
            } else if (state.getFluidState().isEmpty() && !state.is(Blocks.ICE) && !state.is(Blocks.PACKED_ICE) && !state.is(Blocks.BLUE_ICE)
                && biome.coldEnoughToSnow(scratch.set(blockX, blockY + 1, blockZ), seaLevel)) {
                blocks[top] = snowCover;
            }
        }
    }

    /**
     * The block the dimension's material rule ends on, for rock no other rule claims (stone in the
     * overworld, netherrack in the Nether, end stone in the End): what solid rows the rules aren't
     * run on are left as. They are never seen; stone where the rule ends in something else.
     */
    static BlockState restingMaterial(MaterialRule rule) {
        MaterialRule last = rule;
        while (true) {
            if (last instanceof MaterialRule.HolderHolder(Holder<MaterialRule> held)) {
                last = held.value();
            } else if (last instanceof SequenceRule(List<MaterialRule> sequence) && !sequence.isEmpty()) {
                last = sequence.getLast();
            } else {
                break;
            }
        }
        return last instanceof BlockRule(BlockState state) ? state : Blocks.STONE.defaultBlockState();
    }

    /** The generator's own fluid rule (sea level water, lava deep down), or the game's default one if it can't be read. */
    static Aquifer.FluidPicker fluidPicker(NoiseBasedChunkGenerator generator, NoiseGeneratorSettings settings) {
        try {
            Field field = NoiseBasedChunkGenerator.class.getDeclaredField("globalFluidPicker");
            field.setAccessible(true);
            @SuppressWarnings("unchecked")
            Supplier<Aquifer.FluidPicker> supplier = (Supplier<Aquifer.FluidPicker>) field.get(generator);
            return supplier.get();
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            Aquifer.FluidStatus lava = new Aquifer.FluidStatus(-54, Blocks.LAVA.defaultBlockState());
            Aquifer.FluidStatus sea = new Aquifer.FluidStatus(settings.seaLevel(), settings.defaultFluid());
            return (x, y, z) -> y < Math.min(-54, settings.seaLevel()) ? lava : sea;
        }
    }
}
