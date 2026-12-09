package com.thenathe.litelights.render.feature.farterrain.seed;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.litelights.render.feature.farterrain.land.TileKey;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.BuiltinDimensionTypes;
import net.minecraft.world.level.dimension.DimensionType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The game's features placed on predicted land ({@link Decorations}) in vanilla's overworld, loaded
 * from the game's own data as a server's is: a forest gets its trees, placed the same every time,
 * and of a forest's features only underground ones need what predicted land hasn't got.
 */
class DecorationsTest {
    private static final long SEED = 20261125L;
    private static final int MIN_Y = -64;
    private static final int HEIGHT = 384;
    private static PredictionInputs inputs;
    private static DimensionType overworld;

    @BeforeAll
    static void load() {
        inputs = VanillaGenerationData.get().inputsFor("minecraft:overworld", SEED).orElseThrow();
        VanillaGenerationData.readyBlocks();
        overworld = inputs.access().lookupOrThrow(Registries.DIMENSION_TYPE).getValueOrThrow(BuiltinDimensionTypes.OVERWORLD);
    }

    @Test
    void aForestGetsItsTreesTheSameEveryTime() {
        TerrainColumns columns = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        long forest = forestTile(columns);
        Decorations decorations = Decorations.of(inputs, overworld);
        BlockState[][] first = decorated(columns, forest, decorations);
        int trees = 0;
        for (BlockState[] column : first) {
            for (BlockState state : column) {
                if (state != null && (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS))) {
                    trees++;
                }
            }
        }
        assertTrue(trees > 500, "leaves and logs in a forest's 96 by 96 blocks: " + trees + " placed " + decorations.placed() + " failing " + decorations.failingNames());
        assertTrue(decorations.placed() > 0);
        // Underground ones only, which ask for a chunk: nothing of them shows from afar.
        assertTrue(Set.of("minecraft:glow_lichen", "minecraft:lake_lava_underground").containsAll(decorations.failingFeatureNames().keySet()),
            "features left out: " + decorations.failingFeatureNames());
        BlockState[][] again = decorated(columns, forest, Decorations.of(inputs, overworld));
        for (int i = 0; i < first.length; i++) {
            assertArrayEquals(first[i], again[i], "column " + i + " the same the second time");
        }
    }

    @Test
    void sampledWithFeaturesTheTilesStayWhole() {
        TerrainColumns probe = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        long forest = forestTile(probe);
        TerrainSampler sampler = new TerrainSampler(inputs, MIN_Y, HEIGHT, new TerrainSamplerTest.TableIds(), null);
        var tiles = sampler.sampleDecorated(forest, Decorations.of(inputs, overworld));
        assertEquals(5, tiles.length);
        for (var tile : tiles) {
            assertNotNull(tile);
            assertTrue(tile.anyKnown());
        }
    }

    @Test
    void aStructureBuiltOfItsOwnPiecesStandsInItsChunks() {
        StructureStarts starts = new StructureStarts(inputs, net.minecraft.world.level.LevelHeightAccessor.create(MIN_Y, HEIGHT));
        // Structures that aren't made of templates, which a unit test has none of: temples and huts.
        java.util.List<String> wanted = java.util.List.of("desert_pyramid", "jungle_pyramid", "swamp_hut");
        net.minecraft.world.level.levelgen.structure.StructureStart found = null;
        for (int ring = 0; ring < 12 && found == null; ring++) {
            int reach = ring * 512;
            for (var start : starts.touching(-reach - 512, -reach - 512, reach + 511, reach + 511)) {
                String name = inputs.access().lookupOrThrow(Registries.STRUCTURE).getKey(start.getStructure()).getPath();
                if (wanted.contains(name)) {
                    found = start;
                    break;
                }
            }
        }
        assertNotNull(found, "a temple or hut within 6 km of the origin for seed " + SEED);
        var box = found.getBoundingBox();
        long tile = TileKey.of(1, Math.floorDiv(box.getCenter().getX(), 64), Math.floorDiv(box.getCenter().getZ(), 64));
        TerrainColumns columns = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        Decorations decorations = Decorations.of(inputs, overworld);
        BlockState[][] built = decorated(columns, tile, decorations);
        assertTrue(decorations.piecesBuilt() > 0, "pieces built: " + decorations.failingNames());
        int stone = 0;
        for (BlockState[] column : built) {
            for (BlockState state : column) {
                if (state != null && (state.is(net.minecraft.world.level.block.Blocks.CHISELED_SANDSTONE)
                    || state.is(net.minecraft.world.level.block.Blocks.MOSSY_COBBLESTONE)
                    || state.is(net.minecraft.world.level.block.Blocks.SPRUCE_PLANKS) || state.is(net.minecraft.world.level.block.Blocks.CUT_SANDSTONE))) {
                    stone++;
                }
            }
        }
        assertTrue(stone > 10, "the structure's own blocks in its tile: " + stone);
    }

    @Test
    void theGamesCarversCutCavesIntoTheSquare() {
        TerrainColumns columns = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        int cut = 0;
        for (int[] origin : new int[][] {{0, 0}, {1024, -2048}, {-3072, 512}}) {
            columns.sample(origin[0], origin[1], 96, 1);
            int before = airUnderTops(columns);
            columns.carving = true;
            columns.sample(origin[0], origin[1], 96, 1);
            columns.carving = false;
            cut += airUnderTops(columns) - before;
        }
        assertTrue(cut > 1000, "blocks cut out under the ground in three squares of 96 by 96: " + cut);
    }

    /** Blocks of air (and cave fluid) under each column's top, as far down as 0. */
    private static int airUnderTops(TerrainColumns columns) {
        int air = 0;
        for (int i = 0; i < columns.columns.length; i++) {
            BlockState[] column = columns.columns[i];
            for (int row = 0; row < columns.tops[i]; row++) {
                if (column[row].isAir()) {
                    air++;
                }
            }
        }
        return air;
    }

    /** A level-1 tile whose middle is a forest. */
    /**
     * Refining must never leave a forest bare (the owner's report, 2026-12-07: refining removed
     * trees): where a biome's tree features can't be placed on predicted land, its stand-ins stand.
     */
    @Test
    void whereTheGamesTreesCantBePlacedTheStandInsStand() {
        TerrainColumns columns = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        long forest = forestTile(columns);
        Canopies canopies = new Canopies(SEED);
        Decorations working = Decorations.of(inputs, overworld);
        decorated(columns, forest, working);
        int withTrees = treeBlocks(columns.columns);
        canopies.grow(columns, biome -> working.treesLeftOut(canopies.treeFeatures(biome)));
        assertEquals(withTrees, treeBlocks(columns.columns), "the game's trees placed: no stand-ins added");

        Decorations failing = Decorations.of(inputs, overworld);
        int middleX = TileKey.originX(forest) + 32;
        int middleZ = TileKey.originZ(forest) + 32;
        var forestBiome = columns.noiseBiome(middleX, 70, middleZ);
        assertTrue(!canopies.treeFeatures(forestBiome).isEmpty(), "a forest's tree features are known");
        canopies.treeFeatures(forestBiome).forEach(failing::leaveOut);
        decorated(columns, forest, failing);
        int bare = treeBlocks(columns.columns);
        // Its neighbours' trees reach in still.
        assertTrue(bare < withTrees * 0.6, "the forest's own tree features left out: " + bare + " tree blocks against " + withTrees);
        canopies.grow(columns, biome -> failing.treesLeftOut(canopies.treeFeatures(biome)));
        int standIns = treeBlocks(columns.columns);
        assertTrue(standIns > bare + 300, "stand-ins in their place: " + standIns + " tree blocks against " + bare);
    }

    private static int treeBlocks(BlockState[][] columns) {
        int trees = 0;
        for (BlockState[] column : columns) {
            for (BlockState state : column) {
                if (state != null && (state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS))) {
                    trees++;
                }
            }
        }
        return trees;
    }

    private static long forestTile(TerrainColumns columns) {
        for (int i = 0; i < 400; i++) {
            int x = (i % 20 - 10) * 7;
            int z = (i / 20 - 10) * 7;
            long key = TileKey.of(1, x, z);
            int middleX = TileKey.originX(key) + 32;
            int middleZ = TileKey.originZ(key) + 32;
            if (columns.noiseBiome(middleX, 70, middleZ).is(BiomeTags.IS_FOREST)) {
                return key;
            }
        }
        throw new AssertionError("no forest found near the origin for seed " + SEED);
    }

    private static BlockState[][] decorated(TerrainColumns columns, long key, Decorations decorations) {
        int originX = TileKey.originX(key) - 16;
        int originZ = TileKey.originZ(key) - 16;
        columns.fullDetailRulesToo = true;
        columns.sample(originX, originZ, 96, 1, 2);
        columns.fullDetailRulesToo = false;
        decorations.decorate(columns, originX >> 4, originZ >> 4, 6);
        BlockState[][] copy = new BlockState[columns.columns.length][];
        for (int i = 0; i < copy.length; i++) {
            copy[i] = columns.columns[i].clone();
        }
        return copy;
    }
}
