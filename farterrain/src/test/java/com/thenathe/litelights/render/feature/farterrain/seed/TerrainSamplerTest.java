package com.thenathe.litelights.render.feature.farterrain.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.litelights.render.feature.farterrain.land.BlockKinds;
import com.thenathe.litelights.render.feature.farterrain.land.TileKey;
import com.thenathe.litelights.render.feature.farterrain.land.TileVoxels;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Predicted terrain against the game's own generation for the same seed, in vanilla's overworld
 * loaded from the game's own data the way {@link InstalledGenerationData} loads a server's: every sampled
 * column's height must be the game's noise height ({@code getBaseHeight}, the noise and aquifer
 * step a real chunk starts from) and every column's biome the biome source's.
 */
class TerrainSamplerTest {
    private static final long SEED = 20261125L;
    private static final int MIN_Y = -64;
    private static final int HEIGHT = 384;
    private static PredictionInputs inputs;

    @BeforeAll
    static void load() {
        inputs = VanillaGenerationData.get().inputsFor("minecraft:overworld", SEED).orElseThrow();
        // As in a running game, whatever order the tests run in (DecorationsTest needs it).
        VanillaGenerationData.readyBlocks();
    }

    @Test
    void blockColumnsMatchTheGamesNoiseHeights() {
        TerrainColumns columns = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        LevelHeightAccessor heights = LevelHeightAccessor.create(MIN_Y, HEIGHT);
        int mismatched = 0;
        int compared = 0;
        // A few level-0 squares spread over the land and the sea.
        for (int[] origin : new int[][] {{0, 0}, {1024, -2048}, {-3072, 512}, {4096, 4096}}) {
            columns.sample(origin[0], origin[1], 32, 1);
            for (int z = 0; z < 32; z += 3) {
                for (int x = 0; x < 32; x += 3) {
                    int expected = inputs.generator().getFirstFreeHeight(origin[0] + x, origin[1] + z, Heightmap.Types.WORLD_SURFACE_WG, heights,
                        inputs.randomState()) - 1 - MIN_Y;
                    compared++;
                    if (columns.tops[x + z * 32] != expected && !extended(columns, x + z * 32)) {
                        mismatched++;
                    }
                }
            }
        }
        assertEquals(0, mismatched, "columns whose height differs from the game's, of " + compared);
    }

    @Test
    void gridColumnsMatchTheGamesNoiseHeights() {
        gridColumnsMatchTheGamesNoiseHeights(false);
    }

    /** The coarse columns found round their ground (TerrainColumns.searchColumns) have the game's heights too. */
    @Test
    void searchedGridColumnsMatchTheGamesNoiseHeights() {
        gridColumnsMatchTheGamesNoiseHeights(true);
    }

    private void gridColumnsMatchTheGamesNoiseHeights(boolean search) {
        TerrainColumns columns = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        columns.surfaceSearch = search;
        LevelHeightAccessor heights = LevelHeightAccessor.create(MIN_Y, HEIGHT);
        int mismatched = 0;
        int compared = 0;
        for (int level = 2; level <= TileKey.MAX_LEVEL; level++) {
            int step = 1 << level;
            int origin = -TileKey.span(level) * 3;
            columns.sample(origin, origin, 33, step);
            for (int z = 0; z < 33; z += 4) {
                for (int x = 0; x < 33; x += 4) {
                    int expected = inputs.generator().getFirstFreeHeight(origin + x * step, origin + z * step, Heightmap.Types.WORLD_SURFACE_WG,
                        heights, inputs.randomState()) - 1 - MIN_Y;
                    compared++;
                    if (columns.tops[x + z * 33] != expected && !extended(columns, x + z * 33)) {
                        mismatched++;
                    }
                }
            }
        }
        assertEquals(0, mismatched, "grid columns whose height differs from the game's, of " + compared);
    }

    /** A column's biome is the one a 26.4 chunk keeps for its top block: the biome source's, zoomed as the game zooms it. */
    @Test
    void biomesAreTheBiomeSourcesAtTheColumnsTop() {
        TerrainColumns columns = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        NoiseBiomeResolver source = inputs.biomeSource().createUncachedResolver(inputs.randomState());
        BiomeManager zoom = new BiomeManager(source, BiomeManager.obfuscateSeed(SEED));
        columns.sample(2048, -1024, 33, 16);
        for (int i = 0; i < 33 * 33; i += 7) {
            int x = 2048 + (i % 33) * 16;
            int z = -1024 + (i / 33) * 16;
            int y = MIN_Y + Math.max(columns.tops[i], 0);
            Holder<Biome> expected = zoom.getBiome(x, y, z);
            assertEquals(expected, columns.biomes[i], "biome at " + x + ", " + z);
        }
    }

    @Test
    void surfacesTakeTheirBiomesMaterial() {
        TerrainColumns columns = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        columns.sample(0, 0, 33, 8);
        int grass = 0;
        int land = 0;
        for (int i = 0; i < columns.tops.length; i++) {
            int top = columns.tops[i];
            BlockState state = columns.columns[i][top];
            if (top + MIN_Y > inputs.seaLevel() && state.getFluidState().isEmpty()) {
                land++;
                if (!state.is(Blocks.STONE)) {
                    grass++;
                }
            }
        }
        // Above the sea the surface rules turn the top of nearly every column into something other
        // than bare stone (grass, sand, snow, gravel); only steep stony peaks keep it.
        assertTrue(land == 0 || grass * 10 >= land * 6, grass + " of " + land + " land columns have a surface block");
    }

    @Test
    void predictedTilesAreKnownAndLandedEverywhere() {
        TerrainSampler sampler = new TerrainSampler(inputs, MIN_Y, HEIGHT, new TableIds(), new Canopies(SEED));
        List<String> timings = new ArrayList<>();
        for (int level = 0; level <= 5; level++) {
            long key = TileKey.of(level, 1, -1);
            long started = System.nanoTime();
            TileVoxels tile = sampler.sample(key);
            double millis = (System.nanoTime() - started) / 1.0e6;
            timings.add(String.format(Locale.ROOT, "L%d %.1f ms", level, millis));
            int withLand = 0;
            for (int z = 0; z < TileVoxels.SIZE; z++) {
                for (int x = 0; x < TileVoxels.SIZE; x++) {
                    assertTrue(tile.known(x, z));
                    if (tile.top(x, z, sampler.ids()) >= 0) {
                        withLand++;
                    }
                }
            }
            assertEquals(TileVoxels.COLUMNS, withLand, "every column has something in it at level " + level);
        }
        System.out.println("Predicted tile times (first ones include warming up): " + timings);
    }

    /**
     * The surface rules run only on voxel rows that can show (seedgen-speed-115): every voxel the
     * mesher can draw a face of (beside air or water, or at the tile's edge, where the wall toward
     * land never seen is drawn) is the same block as with the rules on every row, as up to
     * 1.1.4, and so are every column's top and light. Only rock inside the land differs, and the
     * biome of a few columns on a climate border (see below). Since seedspeed-137 the edge's rows
     * under those sampled are left as the noise's plain rock too: the wall and curtain toward land
     * never seen end above them.
     */
    @Test
    void rulesOnlyWhereTheyShowGiveTheSameLand() {
        TableIds ids = new TableIds();
        TerrainSampler everyRow = new TerrainSampler(inputs, MIN_Y, HEIGHT, ids, new Canopies(SEED));
        everyRow.columns().rulesOnEveryRow = true;
        TerrainSampler whereSeen = new TerrainSampler(inputs, MIN_Y, HEIGHT, ids, new Canopies(SEED));
        long buriedDifferent = 0;
        long edgeUnderSampled = 0;
        long voxels = 0;
        long columns = 0;
        long biomesOtherwise = 0;
        for (int level = 1; level <= 5; level++) {
            for (int[] at : new int[][] {{1, -1}, {-7, 4}, {12, 9}}) {
                long key = TileKey.of(level, at[0] * (6 - level), at[1] * (6 - level));
                TileVoxels expected = everyRow.sample(key);
                TileVoxels made = whereSeen.sample(key);
                assertTrue(java.util.Arrays.equals(expected.light, made.light), "light at " + TileKey.describe(key));
                // Every column's top the same, and its biome but for a few at climate borders: the game's
                // climate sampler, with its caches, can answer a quart on a border either way depending on
                // what it was asked before (the rules ask it about the rock below the top).
                TerrainColumns before = everyRow.columns();
                TerrainColumns after = whereSeen.columns();
                int floorVoxel = after.floorRow() >> level;
                assertTrue(java.util.Arrays.equals(before.tops, after.tops), "tops at " + TileKey.describe(key));
                for (int i = 0; i < after.biomes.length; i++) {
                    columns++;
                    if (before.biomes[i] != after.biomes[i]) {
                        biomesOtherwise++;
                    }
                }
                for (int z = 0; z < TileVoxels.SIZE; z++) {
                    for (int x = 0; x < TileVoxels.SIZE; x++) {
                        int top = expected.top(x, z, ids);
                        assertEquals(top, made.top(x, z, ids), "top at " + x + ", " + z + " of " + TileKey.describe(key));
                        for (int y = 0; y < expected.height; y++) {
                            int index = TileVoxels.index(x, y, z);
                            voxels++;
                            if (expected.states[index] == made.states[index]) {
                                continue;
                            }
                            boolean edge = x == 0 || z == 0 || x == TileVoxels.SIZE - 1 || z == TileVoxels.SIZE - 1;
                            if (edge && y < floorVoxel) {
                                edgeUnderSampled++;
                            }
                            boolean shows = edge && y >= floorVoxel
                                || uncovered(expected, ids, x + 1, y, z) || uncovered(expected, ids, x - 1, y, z) || uncovered(expected, ids, x, y, z + 1)
                                || uncovered(expected, ids, x, y, z - 1) || uncovered(expected, ids, x, y + 1, z) || uncovered(expected, ids, x, y - 1, z);
                            assertTrue(!shows, "a voxel that can show differs at " + x + ", " + y + ", " + z + " of " + TileKey.describe(key)
                                + ": " + ids.state(expected.states[index]) + " against " + ids.state(made.states[index]));
                            buriedDifferent++;
                        }
                    }
                }
            }
        }
        System.out.println("Rock inside the land with another block than with the rules on every row: " + buriedDifferent + " of " + voxels
            + " voxels (" + edgeUnderSampled + " on the edge under the rows sampled); columns with the biome across a climate border: "
            + biomesOtherwise + " of " + columns);
        assertTrue(biomesOtherwise * 200 < columns, biomesOtherwise + " of " + columns + " columns with another biome");
    }

    /**
     * Level-0 tiles made with their level-1 parent (far-perf-120) against each sampled apart: the
     * parent and every child the same in every voxel a face can show (beside air or water, or on
     * the tile's edge within the wall's 16 blocks under its column's top), every top and every light
     * the same. Without trees, which differ only where a crown reaches across from a sibling.
     */
    @Test
    void levelZeroTilesMadeWithTheirParentAreTheSameLand() {
        TableIds ids = new TableIds();
        TerrainSampler apart = new TerrainSampler(inputs, MIN_Y, HEIGHT, ids, null);
        TerrainSampler together = new TerrainSampler(inputs, MIN_Y, HEIGHT, ids, null);
        for (int[] at : new int[][] {{1, -1}, {-9, 6}, {14, 11}}) {
            long parent = TileKey.of(1, at[0], at[1]);
            TileVoxels[] made = together.sampleWithChildren(parent);
            assertShowsTheSame(apart.sample(parent), made[0], ids, 1);
            for (int quadrant = 0; quadrant < 4; quadrant++) {
                assertShowsTheSame(apart.sample(TileKey.child(parent, quadrant)), made[quadrant + 1], ids, 0);
            }
        }
    }

    private static void assertShowsTheSame(TileVoxels expected, TileVoxels made, TableIds ids, int level) {
        assertEquals(level, made.level);
        assertTrue(java.util.Arrays.equals(expected.light, made.light), "light");
        int wall = Math.max(2, 16 >> level);
        for (int z = 0; z < TileVoxels.SIZE; z++) {
            for (int x = 0; x < TileVoxels.SIZE; x++) {
                int top = expected.top(x, z, ids);
                assertEquals(top, made.top(x, z, ids), "top at " + x + ", " + z);
                boolean edge = x == 0 || z == 0 || x == TileVoxels.SIZE - 1 || z == TileVoxels.SIZE - 1;
                for (int y = 0; y < expected.height; y++) {
                    int index = TileVoxels.index(x, y, z);
                    if (expected.states[index] == made.states[index]) {
                        continue;
                    }
                    boolean shows = edge && y > top - wall
                        || uncovered(expected, ids, x + 1, y, z) || uncovered(expected, ids, x - 1, y, z) || uncovered(expected, ids, x, y, z + 1)
                        || uncovered(expected, ids, x, y, z - 1) || uncovered(expected, ids, x, y + 1, z) || uncovered(expected, ids, x, y - 1, z);
                    assertTrue(!shows, "a voxel that can show differs at " + x + ", " + y + ", " + z + " (level " + level + "): "
                        + ids.state(expected.states[index]) + " against " + ids.state(made.states[index]));
                }
            }
        }
    }

    private static boolean uncovered(TileVoxels tile, TableIds ids, int x, int y, int z) {
        if (x < 0 || z < 0 || x >= TileVoxels.SIZE || z >= TileVoxels.SIZE) {
            // Across the tile's edge: its faces there follow the border's rules (the callers' own).
            return false;
        }
        if (y < 0 || y >= tile.height) {
            return y >= tile.height;
        }
        int index = TileVoxels.index(x, y, z);
        int state = tile.states[index];
        // A face beside unlit air (a closed cave) isn't meshed (FarMesher's cave culling), so it can't show.
        return (state == 0 || ids.kind(state) != BlockKinds.SOLID) && tile.skyLight(index) > 0;
    }

    /**
     * Each column's own aquifer on the widest grids (seedgen-124) gives the same blocks as one
     * aquifer over the whole grid, as up to 1.2.3: seas, lakes, lava and air alike.
     */
    @Test
    void anAquiferAColumnGivesTheSameBlocks() {
        TerrainColumns perColumn = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        TerrainColumns whole = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        whole.oneAquifer = true;
        for (int level = 6; level <= TileKey.MAX_LEVEL; level++) {
            int step = 1 << level;
            int origin = -TileKey.span(level) * 2;
            perColumn.sample(origin, origin, 33, step);
            whole.sample(origin, origin, 33, step);
            for (int index = 0; index < 33 * 33; index++) {
                assertEquals(whole.tops[index], perColumn.tops[index], "top of column " + index + " at level " + level);
                assertTrue(Arrays.equals(whole.columns[index], perColumn.columns[index]), "blocks of column " + index + " at level " + level);
            }
        }
    }

    /** Every predicted tile hands its steps' times to SeedTimings, under its level. */
    @Test
    void tilesCountTheirStepsTimes() {
        TerrainSampler sampler = new TerrainSampler(inputs, MIN_Y, HEIGHT, new TableIds(), new Canopies(SEED));
        SeedTimings.reset();
        sampler.sample(TileKey.of(3, 2, -2));
        sampler.sampleWithChildren(TileKey.of(1, 5, 4));
        Map<String, Object> timings = SeedTimings.snapshot();
        Map<?, ?> level3 = (Map<?, ?>) timings.get("L3");
        assertEquals(1L, level3.get("tiles"), String.valueOf(timings));
        for (String step : List.of("noise", "columns", "seenRows", "rules", "trees", "finish")) {
            assertTrue(((Number) level3.get(step)).doubleValue() > 0.0, step + " in " + timings);
        }
        assertTrue(timings.containsKey("L1+children"), String.valueOf(timings));
        assertEquals(Set.of("L3", "L1+children"), timings.keySet());
    }

    /**
     * Coarse tiles found round their ground show the same land as tiles sampled whole: the same
     * top in nearly every voxel column, and nearly every voxel a face can show the same block. What
     * may differ is land standing clear over a window's top and caves under it (none of which a
     * coarse voxel's top shows), counted here.
     */
    @Test
    void searchedCoarseTilesShowTheSameLand() {
        TableIds ids = new TableIds();
        TerrainSampler whole = new TerrainSampler(inputs, MIN_Y, HEIGHT, ids, null);
        whole.columns().surfaceSearch = false;
        TerrainSampler searched = new TerrainSampler(inputs, MIN_Y, HEIGHT, ids, null);
        long columns = 0;
        long topsOtherwise = 0;
        long showing = 0;
        long showingOtherwise = 0;
        for (int level = 3; level <= TileKey.MAX_LEVEL; level++) {
            for (int[] at : new int[][] {{1, -1}, {-7, 4}, {12, 9}, {-3, -11}}) {
                long key = TileKey.of(level, at[0] * (9 - level), at[1] * (9 - level));
                TileVoxels expected = whole.sample(key);
                TileVoxels made = searched.sample(key);
                for (int z = 0; z < TileVoxels.SIZE; z++) {
                    for (int x = 0; x < TileVoxels.SIZE; x++) {
                        columns++;
                        if (expected.top(x, z, ids) != made.top(x, z, ids)) {
                            topsOtherwise++;
                        }
                        for (int y = 0; y < expected.height; y++) {
                            boolean shows = uncovered(expected, ids, x + 1, y, z) || uncovered(expected, ids, x - 1, y, z)
                                || uncovered(expected, ids, x, y, z + 1) || uncovered(expected, ids, x, y, z - 1) || uncovered(expected, ids, x, y + 1, z);
                            int index = TileVoxels.index(x, y, z);
                            if (!shows || expected.states[index] == 0) {
                                continue;
                            }
                            showing++;
                            if (expected.states[index] != made.states[index]) {
                                showingOtherwise++;
                            }
                        }
                    }
                }
            }
        }
        System.out.println("Searched coarse tiles: tops otherwise in " + topsOtherwise + " of " + columns + " voxel columns, " + showingOtherwise
            + " of " + showing + " voxels that show otherwise; windows widened " + searched.columns().windowsWidened);
        assertTrue(topsOtherwise * 500 < columns, topsOtherwise + " of " + columns + " tops otherwise");
        assertTrue(showingOtherwise * 200 < showing, showingOtherwise + " of " + showing + " showing voxels otherwise");
    }

    /**
     * Near tiles sampled only in a band round their ground show the same land as tiles sampled
     * over the world's whole height: what the band leaves out is deep under the ground (caves, a
     * ravine's floor far down) or high over it, so a voxel a face can show is very rarely another.
     */
    @Test
    void bandedNearTilesShowTheSameLand() {
        TableIds ids = new TableIds();
        TerrainSampler whole = new TerrainSampler(inputs, MIN_Y, HEIGHT, ids, null);
        whole.columns().verticalBand = false;
        TerrainSampler banded = new TerrainSampler(inputs, MIN_Y, HEIGHT, ids, null);
        long columns = 0;
        long topsOtherwise = 0;
        long showing = 0;
        long showingOtherwise = 0;
        for (int level = 0; level <= 2; level++) {
            for (int[] at : new int[][] {{1, -1}, {-7, 4}, {12, 9}, {-3, -11}, {30, 2}, {-18, 25}}) {
                long key = TileKey.of(level, at[0] * (9 - level), at[1] * (9 - level));
                TileVoxels expected = whole.sample(key);
                TileVoxels made = banded.sample(key);
                for (int z = 0; z < TileVoxels.SIZE; z++) {
                    for (int x = 0; x < TileVoxels.SIZE; x++) {
                        columns++;
                        if (expected.top(x, z, ids) != made.top(x, z, ids)) {
                            topsOtherwise++;
                        }
                        for (int y = 0; y < expected.height; y++) {
                            boolean shows = uncovered(expected, ids, x + 1, y, z) || uncovered(expected, ids, x - 1, y, z)
                                || uncovered(expected, ids, x, y, z + 1) || uncovered(expected, ids, x, y, z - 1) || uncovered(expected, ids, x, y + 1, z);
                            int index = TileVoxels.index(x, y, z);
                            if (!shows || expected.states[index] == 0) {
                                continue;
                            }
                            showing++;
                            if (expected.states[index] != made.states[index]) {
                                showingOtherwise++;
                            }
                        }
                    }
                }
            }
        }
        System.out.println("Banded near tiles: tops otherwise in " + topsOtherwise + " of " + columns + " voxel columns, " + showingOtherwise
            + " of " + showing + " voxels that show otherwise; bands widened " + banded.columns().bandsWidened);
        assertTrue(topsOtherwise * 500 < columns, topsOtherwise + " of " + columns + " tops otherwise");
        assertTrue(showingOtherwise * 200 < showing, showingOtherwise + " of " + showing + " showing voxels otherwise");
    }

    /** Warm timings per level, when asked for ({@code -Plitelights.farterrain.probe=true}). */
    @Test
    void probeCostPerLevel() {
        org.junit.jupiter.api.Assumptions.assumeTrue(Boolean.getBoolean("litelights.farterrain.probe"));
        TerrainSampler sampler = new TerrainSampler(inputs, MIN_Y, HEIGHT, new TableIds(), new Canopies(SEED));
        for (int warm = 0; warm < 6; warm++) {
            sampler.sample(TileKey.of(warm % 4, warm, warm));
        }
        SeedTimings.reset();
        for (int level = 0; level <= TileKey.MAX_LEVEL; level++) {
            int tiles = 6;
            long started = System.nanoTime();
            for (int i = 0; i < tiles; i++) {
                sampler.sample(TileKey.of(level, 7 + i, -3 - i));
            }
            double millis = (System.nanoTime() - started) / 1.0e6 / tiles;
            double chunks = Math.pow(TileKey.span(level) / 16.0, 2);
            System.out.println(String.format(Locale.ROOT, "probe L%d: %.1f ms a tile, %.3f ms per chunk of ground, %.0f chunks a second a thread",
                level, millis, millis / chunks, chunks * 1000.0 / millis));
        }
        System.out.println("probe steps (ms a tile): " + SeedTimings.snapshot());
    }

    /**
     * Single-thread time per tile by level, the way up to 1.3.6 against now, when asked for
     * ({@code -Plitelights.farterrain.probe=true}): the same tiles, the two ways taken in turn, five
     * rounds, the median round of each.
     */
    @Test
    void probeBeforeAndAfter() {
        org.junit.jupiter.api.Assumptions.assumeTrue(Boolean.getBoolean("litelights.farterrain.probe"));
        TerrainSampler before = new TerrainSampler(inputs, MIN_Y, HEIGHT, new TableIds(), new Canopies(SEED));
        before.columns().rulesBesideHiddenOpenings = true;
        TerrainSampler after = new TerrainSampler(inputs, MIN_Y, HEIGHT, new TableIds(), new Canopies(SEED));
        for (int warm = 0; warm < 16; warm++) {
            before.sample(TileKey.of(warm % 8, warm, -warm));
            after.sample(TileKey.of(warm % 8, warm, -warm));
        }
        int rounds = 5;
        int tiles = 6;
        StringBuilder table = new StringBuilder();
        for (int level = 0; level <= TileKey.MAX_LEVEL + 1; level++) {
            boolean withChildren = level > TileKey.MAX_LEVEL;
            double[][] millis = new double[2][rounds];
            List<Map<String, Object>> steps = new ArrayList<>();
            for (int round = 0; round < rounds; round++) {
                for (int turn = 0; turn < 2; turn++) {
                    int way = (round + turn) % 2;
                    TerrainSampler sampler = way == 0 ? before : after;
                    SeedTimings.reset();
                    long started = System.nanoTime();
                    for (int i = 0; i < tiles; i++) {
                        if (withChildren) {
                            sampler.sampleWithChildren(TileKey.of(1, 7 + i, -3 - i));
                        } else {
                            sampler.sample(TileKey.of(level, 7 + i, -3 - i));
                        }
                    }
                    millis[way][round] = (System.nanoTime() - started) / 1.0e6 / tiles;
                    if (round == rounds / 2) {
                        steps.add(SeedTimings.snapshot());
                    }
                }
            }
            double was = median(millis[0]);
            double now = median(millis[1]);
            table.append(String.format(Locale.ROOT, "%n  %s: %.1f -> %.1f ms (%.0f%%)  before %s  after %s", withChildren ? "L1+children" : "L" + level,
                was, now, 100.0 * now / was, millis[0].length > 0 ? Arrays.toString(millis[0]) : "", Arrays.toString(millis[1])));
            table.append("\n    steps: ").append(steps);
        }
        System.out.println("probe before -> after, single thread, median of " + rounds + " rounds of " + tiles + " tiles:" + table);
    }

    private static double median(double[] values) {
        double[] sorted = values.clone();
        Arrays.sort(sorted);
        return sorted[sorted.length / 2];
    }

    /** Columns the game's badlands or iceberg extensions changed, which getBaseHeight doesn't run. */
    private static boolean extended(TerrainColumns columns, int index) {
        int top = columns.tops[index];
        return top >= 0 && (columns.columns[index][top].is(net.minecraft.world.level.block.Blocks.PACKED_ICE)
            || columns.columns[index][top].is(net.minecraft.world.level.block.Blocks.SNOW_BLOCK)
            || columns.columns[index][top].is(net.minecraft.tags.BlockTags.TERRACOTTA));
    }

    /** Ids by a table; water is water, leaves and anything with a solid face solid, the rest air. */
    static final class TableIds implements TileIds {
        private final Object2IntOpenHashMap<BlockState> ids = new Object2IntOpenHashMap<>();
        private final List<BlockState> states = new ArrayList<>(List.of(net.minecraft.world.level.block.Blocks.AIR.defaultBlockState()));
        private final Object2IntOpenHashMap<Holder<Biome>> biomes = new Object2IntOpenHashMap<>();

        @Override
        public synchronized int idOf(BlockState state) {
            if (state.isAir()) {
                return 0;
            }
            return ids.computeIfAbsent(state, key -> {
                states.add(state);
                return states.size() - 1;
            });
        }

        @Override
        public synchronized short biomeIdOf(Holder<Biome> biome) {
            return (short) biomes.computeIfAbsent(biome, key -> biomes.size());
        }

        synchronized BlockState state(int id) {
            return states.get(id);
        }

        @Override
        public synchronized int kind(int id) {
            BlockState state = states.get(id);
            if (state.isAir()) {
                return BlockKinds.AIR;
            }
            if (!state.getFluidState().isEmpty() && state.getFluidState().is(net.minecraft.tags.FluidTags.WATER)) {
                return BlockKinds.WATER;
            }
            return BlockKinds.SOLID;
        }
    }
}
