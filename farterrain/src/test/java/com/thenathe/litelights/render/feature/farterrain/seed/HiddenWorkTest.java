package com.thenathe.litelights.render.feature.farterrain.seed;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.litelights.render.feature.farterrain.land.BlockKinds;
import com.thenathe.litelights.render.feature.farterrain.land.FarMesher;
import com.thenathe.litelights.render.feature.farterrain.land.TileKey;
import com.thenathe.litelights.render.feature.farterrain.land.TileVoxels;
import com.thenathe.litelights.render.feature.farterrain.seed.TerrainSamplerTest.TableIds;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The work seed generation leaves out because it can never show (seedspeed-137): the surface rules
 * on the rock under the rows sampled and on the walls of caves no light or shade reaches. Old and
 * new are sampled on the same tiles over varied land, every level, and must agree in every voxel
 * the mesher can draw a face of, every top, every light and each tile's commonest rock (the colour
 * of its cave walls).
 */
class HiddenWorkTest {
    private static final long SEED = 20261125L;
    private static final int MIN_Y = -64;
    private static final int HEIGHT = 384;
    private static PredictionInputs inputs;

    @BeforeAll
    static void load() {
        inputs = VanillaGenerationData.get().inputsFor("minecraft:overworld", SEED).orElseThrow();
        VanillaGenerationData.readyBlocks();
    }

    @Test
    void leavingOutHiddenRockChangesNothingThatShows() {
        long[] rulesBefore = new long[TileKey.MAX_LEVEL + 1];
        long[] rulesAfter = new long[TileKey.MAX_LEVEL + 1];
        Counts counts = new Counts();
        compareOldAndNew(inputs, SEED, places(), rulesBefore, rulesAfter, counts);
        StringBuilder rules = new StringBuilder();
        for (int level = 0; level <= TileKey.MAX_LEVEL; level++) {
            rules.append(String.format(Locale.ROOT, " L%d %d -> %d (%.0f%%)", level, rulesBefore[level], rulesAfter[level],
                100.0 * rulesAfter[level] / Math.max(1, rulesBefore[level])));
        }
        System.out.println("Surface rules run, before -> after:" + rules);
        System.out.println("Voxels that can show: " + counts.showing + " compared, all the same; cave mouth air " + counts.caveMouths
            + ", water over the sea " + counts.highWater + ", rock left plain where it can't show " + counts.leftPlain
            + ", rock that shows given its material where it hadn't been " + counts.missedBefore);
        assertTrue(counts.caveMouths > 0, "some cave mouths among the places");
        assertTrue(counts.highWater > 0, "some water over the sea's level among the places");
        for (int level = 0; level <= TileKey.MAX_LEVEL; level++) {
            assertTrue(rulesAfter[level] <= rulesBefore[level], "never more rules at level " + level);
        }
    }

    /**
     * Places in the QA world (seed "litelights") where 1.3.7's first try left rock plain that shows:
     * flooded caves beside a lit shaft, whose level-1 voxels touch where none of their blocks do,
     * so the light and shade got to them by voxel and a walk by block didn't.
     */
    @Test
    void cavesTheVoxelsReachThoughTheBlocksDont() {
        long seed = "litelights".hashCode();
        PredictionInputs world = VanillaGenerationData.get().inputsFor("minecraft:overworld", seed).orElseThrow();
        Map<String, int[]> places = new LinkedHashMap<>();
        places.put("flooded caves by a shaft", new int[] {528, 104});
        places.put("sandy cave by a shaft", new int[] {-14, 872});
        places.put("grove slope", new int[] {-518, -150});
        Counts counts = new Counts();
        compareOldAndNew(world, seed, places, new long[TileKey.MAX_LEVEL + 1], new long[TileKey.MAX_LEVEL + 1], counts);
        assertTrue(counts.showing > 0, "voxels that can show were compared");
    }

    private static void compareOldAndNew(PredictionInputs inputs, long seed, Map<String, int[]> places, long[] rulesBefore, long[] rulesAfter,
        Counts counts) {
        TableIds ids = new TableIds();
        TerrainSampler old = new TerrainSampler(inputs, MIN_Y, HEIGHT, ids, new Canopies(seed));
        old.columns().rulesBesideHiddenOpenings = true;
        TerrainSampler lean = new TerrainSampler(inputs, MIN_Y, HEIGHT, ids, new Canopies(seed));
        TerrainSampler everyBlock = new TerrainSampler(inputs, MIN_Y, HEIGHT, ids, new Canopies(seed));
        everyBlock.columns().rulesOnEveryBlock = true;
        int seaLevel = inputs.seaLevel();
        for (Map.Entry<String, int[]> place : places.entrySet()) {
            int[] at = place.getValue();
            for (int level = 0; level <= TileKey.MAX_LEVEL; level++) {
                int span = TileKey.span(level);
                long key = TileKey.of(level, Math.floorDiv(at[0], span), Math.floorDiv(at[1], span));
                long oldRules = old.columns().rulesRun;
                long leanRules = lean.columns().rulesRun;
                TileVoxels expected = old.sample(key);
                TileVoxels made = lean.sample(key);
                rulesBefore[level] += old.columns().rulesRun - oldRules;
                rulesAfter[level] += lean.columns().rulesRun - leanRules;
                String where = place.getKey() + " " + TileKey.describe(key);
                int floorVoxel = lean.columns().floorRow() >> level;
                assertShowsTheSame(expected, made, () -> everyBlock.sample(key), ids, seaLevel, floorVoxel, null, where, counts);
            }
            // A level-1 tile made with its level-0 children, which runs the rules for both.
            long parent = TileKey.of(1, Math.floorDiv(at[0], TileKey.span(1)), Math.floorDiv(at[1], TileKey.span(1)));
            TileVoxels[] expected = old.sampleWithChildren(parent);
            TileVoxels[] made = lean.sampleWithChildren(parent);
            int floorRow = lean.columns().floorRow();
            TileVoxels[][] truth = new TileVoxels[1][];
            Supplier<TileVoxels[]> everyBlockTiles = () -> {
                if (truth[0] == null) {
                    truth[0] = everyBlock.sampleWithChildren(parent);
                }
                return truth[0];
            };
            assertShowsTheSame(expected[0], made[0], () -> everyBlockTiles.get()[0], ids, seaLevel, floorRow >> 1, null,
                place.getKey() + " parent of " + TileKey.describe(parent), counts);
            Siblings siblings = new Siblings(parent, expected, ids);
            for (int quadrant = 0; quadrant < 4; quadrant++) {
                int tile = quadrant + 1;
                assertShowsTheSame(expected[tile], made[tile], () -> everyBlockTiles.get()[tile], ids, seaLevel, floorRow, siblings.across(quadrant),
                    place.getKey() + " child " + quadrant + " of " + TileKey.describe(parent), counts);
            }
        }
    }

    /** Without cave culling (the Nether, the End and any dimension without sky light) everything is as before. */
    @Test
    void withoutCaveCullingTheRulesRunAsBefore() {
        TableIds ids = new TableIds();
        TerrainSampler old = new TerrainSampler(inputs, MIN_Y, HEIGHT, ids, null);
        old.columns().rulesBesideHiddenOpenings = true;
        TerrainSampler unculled = new TerrainSampler(inputs, MIN_Y, HEIGHT, ids, null, false);
        for (int level = 0; level <= TileKey.MAX_LEVEL; level += 3) {
            long key = TileKey.of(level, 3, -2);
            assertArrayEquals(old.sample(key).states, unculled.sample(key).states, "level " + level);
            assertEquals(old.columns().rulesRun, unculled.columns().rulesRun, "rules run up to level " + level);
        }
    }

    /** Whether air or water across a tile's edge can be seen: null where the tile's square ends, as for a tile sampled alone. */
    private interface Across {
        Boolean open(int x, int y, int z);
    }

    /**
     * The four level-0 tiles made with their parent: across an edge inside the parent's square a
     * face shows only toward its sibling's open air or water (FarMesher's EdgeHollows), the
     * sibling being known land.
     */
    private static final class Siblings {
        private final boolean[][] open = new boolean[4][];
        private final int[] offsetX = new int[4];
        private final int[] offsetZ = new int[4];
        private final int height;

        Siblings(long parent, TileVoxels[] tiles, TableIds ids) {
            for (int quadrant = 0; quadrant < 4; quadrant++) {
                long child = TileKey.child(parent, quadrant);
                open[quadrant] = openToView(tiles[quadrant + 1], ids);
                offsetX[quadrant] = TileKey.originX(child) - TileKey.originX(parent);
                offsetZ[quadrant] = TileKey.originZ(child) - TileKey.originZ(parent);
            }
            height = tiles[1].height;
        }

        Across across(int quadrant) {
            return (x, y, z) -> {
                int squareX = offsetX[quadrant] + x;
                int squareZ = offsetZ[quadrant] + z;
                if (squareX < 0 || squareZ < 0 || squareX >= 2 * TileVoxels.SIZE || squareZ >= 2 * TileVoxels.SIZE) {
                    return null;
                }
                for (int sibling = 0; sibling < 4; sibling++) {
                    int inX = squareX - offsetX[sibling];
                    int inZ = squareZ - offsetZ[sibling];
                    if (inX >= 0 && inZ >= 0 && inX < TileVoxels.SIZE && inZ < TileVoxels.SIZE) {
                        return openAt(open[sibling], inX, y, inZ, height);
                    }
                }
                return null;
            };
        }
    }

    /**
     * Every voxel that can show is the same as before, or else as with the rules on every block:
     * the rock under water in a cave, which the rules left out before (under a fluid the depth
     * under the surface kept counting) and run on now that the water is known to be in view.
     */
    private static void assertShowsTheSame(TileVoxels expected, TileVoxels made, Supplier<TileVoxels> everyBlock, TableIds ids, int seaLevel,
        int floorVoxel, Across across, String where, Counts counts) {
        TileVoxels truth = null;
        assertArrayEquals(expected.light, made.light, "light at " + where);
        boolean[] open = openToView(expected, ids);
        int seaRow = (seaLevel - MIN_Y) >> expected.level;
        for (int z = 0; z < TileVoxels.SIZE; z++) {
            for (int x = 0; x < TileVoxels.SIZE; x++) {
                int top = expected.top(x, z, ids);
                assertEquals(top, made.top(x, z, ids), "top at " + x + ", " + z + " of " + where);
                for (int y = 0; y < expected.height; y++) {
                    int index = TileVoxels.index(x, y, z);
                    if (open[index]) {
                        int state = expected.states[index];
                        if (state == 0 && y < top) {
                            counts.caveMouths++;
                        } else if (state != 0 && ids.kind(state) == BlockKinds.WATER && y >= seaRow) {
                            counts.highWater++;
                        }
                    }
                    boolean shows = open[index] || y + 1 >= expected.height
                        || openAt(open, x, y + 1, z, expected.height) || openAt(open, x, y - 1, z, expected.height)
                        || besideShows(open, across, x + 1, y, z, floorVoxel) || besideShows(open, across, x - 1, y, z, floorVoxel)
                        || besideShows(open, across, x, y, z + 1, floorVoxel) || besideShows(open, across, x, y, z - 1, floorVoxel);
                    if (expected.states[index] == made.states[index]) {
                        if (shows) {
                            counts.showing++;
                        }
                        continue;
                    }
                    if (!shows) {
                        counts.leftPlain++;
                        continue;
                    }
                    if (truth == null) {
                        truth = everyBlock.get();
                    }
                    assertEquals(truth.states[index], made.states[index], "a voxel that can show differs at " + x + ", " + y + ", " + z + " of " + where
                        + ": " + ids.state(expected.states[index]) + " against " + ids.state(made.states[index]));
                    counts.missedBefore++;
                }
            }
        }
        assertEquals(commonRock(expected, ids), commonRock(made, ids), "commonest rock of " + where);
    }

    /**
     * Whether a voxel's face toward one beside it can show: toward open air or water, and across
     * the square's edge anywhere over the rows sampled (toward the neighbour's land, or the wall
     * and curtain toward land never seen).
     */
    private static boolean besideShows(boolean[] open, Across across, int x, int y, int z, int floorVoxel) {
        if (x >= 0 && z >= 0 && x < TileVoxels.SIZE && z < TileVoxels.SIZE) {
            return open[TileVoxels.index(x, y, z)];
        }
        Boolean sibling = across == null ? null : across.open(x, y, z);
        return sibling == null ? y >= floorVoxel : sibling;
    }

    private static boolean openAt(boolean[] open, int x, int y, int z, int height) {
        if (x < 0 || z < 0 || x >= TileVoxels.SIZE || z >= TileVoxels.SIZE || y < 0 || y >= height) {
            return false;
        }
        return open[TileVoxels.index(x, y, z)];
    }

    /**
     * Air and water the mesher can draw faces toward, or more: what the sky lights, and dark air or
     * water within the shade's reach of it (through either) or straight under a thin cover
     * (FarMesher's shade, which walks through air only and only under the column's top).
     */
    private static boolean[] openToView(TileVoxels tile, TableIds ids) {
        int height = tile.height;
        boolean[] open = new boolean[TileVoxels.COLUMNS * height];
        int[] distance = new int[open.length];
        java.util.Arrays.fill(distance, Integer.MAX_VALUE);
        ArrayDeque<Integer> frontier = new ArrayDeque<>();
        int thin = FarMesher.THIN_COVER_BLOCKS >> tile.level;
        for (int z = 0; z < TileVoxels.SIZE; z++) {
            for (int x = 0; x < TileVoxels.SIZE; x++) {
                int cover = 0;
                boolean underThin = false;
                for (int y = height - 1; y >= 0; y--) {
                    int index = TileVoxels.index(x, y, z);
                    int state = tile.states[index];
                    boolean passable = state == 0 || ids.kind(state) != BlockKinds.SOLID;
                    if (!passable || state != 0) {
                        cover++;
                        underThin = false;
                    } else if (cover > 0) {
                        underThin = cover <= thin;
                        cover = 0;
                    }
                    if (passable && (tile.skyLight(index) > 0 || underThin && state == 0)) {
                        distance[index] = 0;
                        frontier.add(index);
                    }
                }
            }
        }
        int reach = Math.max(1, FarMesher.SHADE_REACH_BLOCKS >> tile.level);
        while (!frontier.isEmpty()) {
            int index = frontier.poll();
            open[index] = true;
            if (distance[index] >= reach) {
                continue;
            }
            int x = index % TileVoxels.SIZE;
            int z = index / TileVoxels.SIZE % TileVoxels.SIZE;
            int y = index / TileVoxels.COLUMNS;
            int[][] steps = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
            for (int[] step : steps) {
                int nx = x + step[0];
                int ny = y + step[1];
                int nz = z + step[2];
                if (nx < 0 || nz < 0 || nx >= TileVoxels.SIZE || nz >= TileVoxels.SIZE || ny < 0 || ny >= height) {
                    continue;
                }
                int next = TileVoxels.index(nx, ny, nz);
                int state = tile.states[next];
                if ((state == 0 || ids.kind(state) != BlockKinds.SOLID) && distance[next] > distance[index] + 1) {
                    distance[next] = distance[index] + 1;
                    frontier.add(next);
                }
            }
        }
        return open;
    }

    /** As FarMesher picks the rock its closed caves' walls are drawn in: every fourth row under the tops. */
    private static int commonRock(TileVoxels tile, TableIds ids) {
        Map<Integer, Integer> rock = new HashMap<>();
        for (int z = 0; z < TileVoxels.SIZE; z++) {
            for (int x = 0; x < TileVoxels.SIZE; x++) {
                int top = Math.min(tile.top(x, z, ids), tile.height);
                for (int y = 0; y < top; y += 4) {
                    int state = tile.states[TileVoxels.index(x, y, z)];
                    if (state != 0 && ids.kind(state) == BlockKinds.SOLID) {
                        rock.merge(state, 1, Integer::sum);
                    }
                }
            }
        }
        return rock.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(0);
    }

    /** Block positions in each kind of land the owner named, for this seed. */
    private static Map<String, int[]> places() {
        Map<String, int[]> places = new LinkedHashMap<>();
        places.put("origin", new int[] {0, 0});
        places.put("mountains", findBiome(Biomes.JAGGED_PEAKS));
        places.put("coast", findBiome(Biomes.STONY_SHORE));
        places.put("deep ocean", findBiome(Biomes.DEEP_OCEAN));
        places.put("river", findBiome(Biomes.RIVER));
        places.put("badlands", findBiome(Biomes.ERODED_BADLANDS));
        places.put("jungle", findBiome(Biomes.JUNGLE));
        places.put("windswept hills", findBiome(Biomes.WINDSWEPT_HILLS));
        // A village's own pieces need the game's templates, which a unit test hasn't; they are only
        // built on the squares features are placed on, where nothing is left out. Its land stands in.
        places.put("village land", findBiome(Biomes.PLAINS));
        return places;
    }

    private static int[] findBiome(ResourceKey<Biome> wanted) {
        NoiseBiomeResolver biomes = inputs.biomeSource().createUncachedResolver(inputs.randomState());
        for (int ring = 0; ring < 200; ring++) {
            for (int i = 0; i < 8 * Math.max(ring, 1); i++) {
                double angle = i * Math.PI * 2 / (8 * Math.max(ring, 1));
                int chunkX = (int) Math.round(Math.cos(angle) * ring * 8);
                int chunkZ = (int) Math.round(Math.sin(angle) * ring * 8);
                if (biomes.getNoiseBiome(chunkX * 4 + 2, 16, chunkZ * 4 + 2).is(wanted)) {
                    return new int[] {chunkX * 16 + 8, chunkZ * 16 + 8};
                }
            }
        }
        throw new AssertionError("no " + wanted + " within 25 km for seed " + SEED);
    }

    private static final class Counts {
        long showing;
        long caveMouths;
        long highWater;
        long leftPlain;
        long missedBefore;
    }
}
