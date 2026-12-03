package com.thenathe.litelights.render.shadow;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.Strategy;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The merged faces of full opaque cubes, found a row of bits at a time, against the cell-by-cell
 * way they were found before: the same quads, in the same order, so the same bytes and hash.
 * Sections of stone, air and water only, which need no block models (water has none to draw).
 */
class CasterMeshBuilderTest {
    private static BlockState AIR;
    private static Strategy<BlockState> strategy;

    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        AIR = Blocks.AIR.defaultBlockState();
        strategy = Strategy.createForBlockStates(Block.BLOCK_STATE_REGISTRY);
    }

    private static PalettedContainer<BlockState> randomContainer(Random random, int kind) {
        PalettedContainer<BlockState> container = new PalettedContainer<>(AIR, strategy);
        BlockState stone = Blocks.STONE.defaultBlockState();
        BlockState water = Blocks.WATER.defaultBlockState();
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState state = switch (kind) {
                        // Ground: stone up to an uneven surface, with caves and a pond.
                        case 0 -> y < 6 + (x * 7 + z * 3) % 5 && random.nextInt(9) != 0 ? stone : y < 8 && x > 9 ? water : AIR;
                        // Speckled: any mix.
                        case 1 -> random.nextInt(3) == 0 ? AIR : random.nextInt(5) == 0 ? water : stone;
                        // All stone, or nearly.
                        case 2 -> random.nextInt(400) == 0 ? AIR : stone;
                        default -> AIR;
                    };
                    container.set(x, y, z, state);
                }
            }
        }
        return container;
    }

    @SuppressWarnings("unchecked")
    private static SectionSnapshot randomSection(Random random) {
        PalettedContainer<BlockState>[] neighbours = new PalettedContainer[6];
        for (int i = 0; i < 6; i++) {
            neighbours[i] = random.nextInt(4) == 0 ? null : randomContainer(random, random.nextInt(4));
        }
        return new SectionSnapshot(SectionPos.asLong(3, -2, 7), randomContainer(random, random.nextInt(3)), neighbours);
    }

    @Test
    void sameBytesAsCellByCell() {
        Random random = new Random(1234);
        CasterArrayPool arrays = new CasterArrayPool();
        CasterMeshBuilder builder = new CasterMeshBuilder(arrays);
        for (int trial = 0; trial < 300; trial++) {
            SectionSnapshot section = randomSection(random);
            CasterMesh built = builder.build(section, null);
            CasterMesh expected = CellByCell.build(section, new CasterMeshWriter(arrays));
            assertEquals(expected.quadCount(), built.quadCount(), "trial " + trial);
            assertEquals(expected.hash(), built.hash(), "trial " + trial);
            assertArrayEquals(Arrays.copyOf(expected.vertices(), expected.byteCount()), Arrays.copyOf(built.vertices(), built.byteCount()),
                "trial " + trial);
        }
    }

    @Test
    void aSolidSectionWithSolidNeighboursHasNoFaces() {
        PalettedContainer<BlockState> stone = new PalettedContainer<>(Blocks.STONE.defaultBlockState(), strategy);
        @SuppressWarnings("unchecked")
        PalettedContainer<BlockState>[] neighbours = new PalettedContainer[] {stone, stone, stone, stone, stone, stone};
        CasterMesh mesh = new CasterMeshBuilder(new CasterArrayPool()).build(new SectionSnapshot(0L, stone, neighbours), null);
        assertEquals(0, mesh.quadCount());
    }

    @Test
    void aLoneSolidSectionIsSixQuads() {
        PalettedContainer<BlockState> stone = new PalettedContainer<>(Blocks.STONE.defaultBlockState(), strategy);
        @SuppressWarnings("unchecked")
        PalettedContainer<BlockState>[] neighbours = new PalettedContainer[6];
        CasterMesh mesh = new CasterMeshBuilder(new CasterArrayPool()).build(new SectionSnapshot(0L, stone, neighbours), null);
        assertEquals(6, mesh.quadCount());
    }

    /** The merged faces as 1.1.9 found them: every cell of every slice, one direction at a time. */
    private static final class CellByCell {
        static CasterMesh build(SectionSnapshot section, CasterMeshWriter writer) {
            writer.reset();
            boolean[] solid = new boolean[4096];
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        solid[x + (z << 4) + (y << 8)] = solidCube(section.get(x, y, z));
                    }
                }
            }
            for (Direction direction : Direction.values()) {
                Direction.Axis axis = direction.getAxis();
                boolean positive = direction.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                for (int slice = 0; slice < 16; slice++) {
                    boolean[] mask = new boolean[256];
                    boolean any = false;
                    for (int v = 0; v < 16; v++) {
                        for (int u = 0; u < 16; u++) {
                            int x = axis == Direction.Axis.X ? slice : u;
                            int y = axis == Direction.Axis.X ? u : axis == Direction.Axis.Y ? slice : v;
                            int z = axis == Direction.Axis.Z ? slice : v;
                            boolean exposed = solid[x + (z << 4) + (y << 8)] && !neighbourSolid(section, solid, x, y, z, direction);
                            mask[u + v * 16] = exposed;
                            any |= exposed;
                        }
                    }
                    if (!any) {
                        continue;
                    }
                    float plane = positive ? slice + 1 : slice;
                    for (int rectangle : merge(mask)) {
                        emit(writer, axis, plane, rectangle);
                    }
                }
            }
            return writer.finish(section.sectionKey());
        }

        private static boolean solidCube(BlockState state) {
            return !state.isAir() && state.isSolidRender() && state.getRenderShape() == RenderShape.MODEL;
        }

        private static boolean neighbourSolid(SectionSnapshot section, boolean[] solid, int x, int y, int z, Direction direction) {
            int nx = x + direction.getStepX();
            int ny = y + direction.getStepY();
            int nz = z + direction.getStepZ();
            if (nx >= 0 && nx < 16 && ny >= 0 && ny < 16 && nz >= 0 && nz < 16) {
                return solid[nx + (nz << 4) + (ny << 8)];
            }
            return solidCube(section.neighbour(x, y, z, direction));
        }

        private static List<Integer> merge(boolean[] mask) {
            List<Integer> rectangles = new ArrayList<>();
            for (int v = 0; v < 16; v++) {
                for (int u = 0; u < 16; u++) {
                    if (!mask[u + v * 16]) {
                        continue;
                    }
                    int width = 1;
                    while (u + width < 16 && mask[u + width + v * 16]) {
                        width++;
                    }
                    int height = 1;
                    while (v + height < 16 && filled(mask, u, v + height, width)) {
                        height++;
                    }
                    for (int row = v; row < v + height; row++) {
                        for (int column = u; column < u + width; column++) {
                            mask[column + row * 16] = false;
                        }
                    }
                    rectangles.add(GreedyFaceMerger.pack(u, v, width, height));
                }
            }
            return rectangles;
        }

        private static boolean filled(boolean[] mask, int u, int v, int width) {
            for (int column = u; column < u + width; column++) {
                if (!mask[column + v * 16]) {
                    return false;
                }
            }
            return true;
        }

        private static void emit(CasterMeshWriter writer, Direction.Axis axis, float plane, int rectangle) {
            float u0 = GreedyFaceMerger.u(rectangle);
            float v0 = GreedyFaceMerger.v(rectangle);
            float u1 = u0 + GreedyFaceMerger.width(rectangle);
            float v1 = v0 + GreedyFaceMerger.height(rectangle);
            switch (axis) {
                case X -> {
                    writer.vertex(plane, u0, v0, 0, 0, 0);
                    writer.vertex(plane, u1, v0, 0, 0, 0);
                    writer.vertex(plane, u1, v1, 0, 0, 0);
                    writer.vertex(plane, u0, v1, 0, 0, 0);
                }
                case Y -> {
                    writer.vertex(u0, plane, v0, 0, 0, 0);
                    writer.vertex(u1, plane, v0, 0, 0, 0);
                    writer.vertex(u1, plane, v1, 0, 0, 0);
                    writer.vertex(u0, plane, v1, 0, 0, 0);
                }
                case Z -> {
                    writer.vertex(u0, v0, plane, 0, 0, 0);
                    writer.vertex(u1, v0, plane, 0, 0, 0);
                    writer.vertex(u1, v1, plane, 0, 0, 0);
                    writer.vertex(u0, v1, plane, 0, 0, 0);
                }
            }
            writer.endQuad();
        }
    }
}
