package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.thenathe.litelights.render.feature.farterrain.seed.VanillaBlocksForTests;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.Test;

/**
 * Investigation probe: holes in the meshes of a far land store a game left (a copy of a QA run's
 * store: opening it may write), by kind and level, meshed as up to 1.3.3 and with the hollows across
 * each edge, and each edge hole as a SPOT line for {@code farholes133-spots}. The store's folder
 * comes from {@code LITELIGHTS_HOLES_STORE}; Gradle doesn't see it change, so run with {@code --rerun}.
 */
class StoredHolesProbeTest {
    private static final int MAX_TILES_PER_LEVEL = 600;

    @Test
    void probeStoredHoles() throws Exception {
        String folder = System.getenv("LITELIGHTS_HOLES_STORE");
        assumeTrue(folder != null && Files.isDirectory(Path.of(folder)));
        VanillaBlocksForTests.ready();
        FarStore store = new FarStore(Path.of(folder));
        store.open();
        StoredLooks looks = new StoredLooks(store.blocks());
        for (int level = 0; level <= 4; level++) {
            for (boolean withHollows : new boolean[] {false, true}) {
                probeLevel(store, looks, level, withHollows);
            }
        }
    }

    private static void probeLevel(FarStore store, StoredLooks looks, int level, boolean withHollows) throws Exception {
        Random random = new Random(11);
        Map<String, Integer> total = new LinkedHashMap<>();
        int holes = 0;
        int tiles = 0;
        long quads = 0;
        List<String> lines = new ArrayList<>();
        for (long key : store.revisions().keySet()) {
            if (TileKey.level(key) != level || store.meta(key).empty() || tiles >= MAX_TILES_PER_LEVEL) {
                continue;
            }
            TileVoxels[] around = new TileVoxels[9];
            for (int i = 0; i < 9; i++) {
                long neighbour = TileKey.neighbour(key, i % 3 - 1, i / 3 - 1);
                around[i] = store.meta(neighbour) == null ? null : store.read(neighbour);
            }
            SeeThrough view = SeeThrough.of(around, looks, true, withHollows);
            List<SeeThrough.Hole> found = new ArrayList<>();
            found.addAll(view.cast(random, 6000, 2, 40));
            found.addAll(view.cast(random, 3000, 40, 88));
            tiles++;
            holes += found.size();
            for (int count : view.mesh(1, 1).quadCount()) {
                quads += count;
            }
            SeeThrough.byKind(found).forEach((kind, count) -> total.merge(kind, count, Integer::sum));
            if (!withHollows) {
                printSpots(key, around[4], found);
            }
            if (!found.isEmpty()) {
                lines.add(TileKey.describe(key) + " " + found.size() + " " + SeeThrough.byKind(found) + " e.g. " + found.get(0));
            }
        }
        System.out.println("Level " + level + (withHollows ? " (with hollows)" : " (tops only)") + ": " + tiles + " tiles, " + holes + " holes of "
            + tiles * 9000 + " lines, " + quads + " quads, " + total);
        lines.stream().sorted((a, b) -> Integer.parseInt(b.split(" ")[2]) - Integer.parseInt(a.split(" ")[2])).limit(8)
            .forEach(line -> System.out.println("   " + line));
    }

    /**
     * Each edge hole as a place to look from: the hole's middle in world blocks, the line's
     * direction and the tile's hole count, for a QA run's cameras.
     */
    private static void printSpots(long key, TileVoxels middle, List<SeeThrough.Hole> found) {
        int size = TileKey.span(TileKey.level(key)) / TileVoxels.SIZE;
        for (SeeThrough.Hole hole : found) {
            if (!hole.kind().endsWith("at edge")) {
                continue;
            }
            double x = TileKey.originX(key) + (hole.x() - TileVoxels.SIZE + 0.5) * size;
            double y = middle.minY + (hole.y() + 0.5) * size;
            double z = TileKey.originZ(key) + (hole.z() - TileVoxels.SIZE + 0.5) * size;
            System.out.printf(Locale.ROOT, "SPOT %s %d %.1f %.1f %.1f %.4f %.4f %.4f %d%n", TileKey.describe(key).replace(' ', '_'),
                TileKey.level(key), x, y, z, hole.dx(), hole.dy(), hole.dz(), found.size());
        }
    }

    /** Kinds as the game reads them ({@link BlockLooks#kindOf}), every solid block a whole voxel. */
    static final class StoredLooks implements FaceLooks {
        private final NameTable names;
        private final Map<Integer, BlockState> states = new HashMap<>();

        StoredLooks(NameTable names) {
            this.names = names;
        }

        BlockState state(int id) {
            return states.computeIfAbsent(id, key -> {
                if (key == 0) {
                    return Blocks.AIR.defaultBlockState();
                }
                try {
                    return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, names.nameOf(key), false).blockState();
                } catch (Exception unknown) {
                    return Blocks.STONE.defaultBlockState();
                }
            });
        }

        @Override
        public int kind(int state) {
            BlockState blockState = state(state);
            // Thin covers (snow layers, carpets) are whole voxels, as BlockLooks makes them.
            if (blockState.is(Blocks.SNOW) || blockState.is(BlockTags.WOOL_CARPETS) || blockState.is(Blocks.MOSS_CARPET)) {
                return BlockKinds.SOLID;
            }
            return BlockLooks.kindOf(blockState);
        }

        @Override
        public int appearance(int state, int face) {
            return (state * 8 + face + 1) & 0xFFFF;
        }

        @Override
        public int tint(int state, int face, int biome) {
            return 0xFFFFFF;
        }

        @Override
        public FarShape shape(int state) {
            return kind(state) == BlockKinds.SOLID ? FarShape.WHOLE : FarShape.EMPTY;
        }

        @Override
        public int lightEmission(int state) {
            return state(state).getLightEmission();
        }

        @Override
        public int lightColour(int state) {
            return 0xFFB46A;
        }
    }
}
