package com.thenathe.litelights.render.feature.weather.snow;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * The top of a sign's board, as its model draws it (snow137, the owner: "signs should also work with
 * diagonal"). Signs are baked block models on this version, a standing sign's board turned to any of
 * its sixteen ways and a hanging sign's to the slanted ones by rotated elements, so their tops don't
 * fit the grid of sixteenths the other tops are read on (SnowSurfaces). Each sign state keeps the
 * highest upward face of its model instead, corner by corner, and the snow lies on that face as it
 * is (SnowGeometry), at any angle and whatever shape a resource pack gives the board.
 */
final class SignBoards {
    /** The variant read where a block has several, as SnowLedges reads them. */
    private static final long VARIANT_SEED = 42L;
    private static final float FLAT = 1.0e-4f;
    private static final Map<BlockState, Board> BOARDS = new ConcurrentHashMap<>();

    /**
     * A board's top: its four corners in blocks, in the order the model draws them, at height
     * {@code y}.
     */
    record Board(float[] x, float[] z, float y) {
        /** Every sixteenth of the footprint the board's top reaches over, as a mask (LedgeShape's layout). */
        long[] footprint() {
            float minX = Math.min(Math.min(x[0], x[1]), Math.min(x[2], x[3]));
            float maxX = Math.max(Math.max(x[0], x[1]), Math.max(x[2], x[3]));
            float minZ = Math.min(Math.min(z[0], z[1]), Math.min(z[2], z[3]));
            float maxZ = Math.max(Math.max(z[0], z[1]), Math.max(z[2], z[3]));
            long[] mask = new long[LedgeShape.WORDS];
            int fromX = Math.clamp((int) Math.floor(minX * LedgeShape.GRID + FLAT), 0, LedgeShape.GRID - 1);
            int toX = Math.clamp((int) Math.ceil(maxX * LedgeShape.GRID - FLAT), fromX + 1, LedgeShape.GRID);
            int fromZ = Math.clamp((int) Math.floor(minZ * LedgeShape.GRID + FLAT), 0, LedgeShape.GRID - 1);
            int toZ = Math.clamp((int) Math.ceil(maxZ * LedgeShape.GRID - FLAT), fromZ + 1, LedgeShape.GRID);
            for (int cellZ = fromZ; cellZ < toZ; cellZ++) {
                for (int cellX = fromX; cellX < toX; cellX++) {
                    int cell = cellZ * LedgeShape.GRID + cellX;
                    mask[cell >>> 6] |= 1L << (cell & 63);
                }
            }
            return mask;
        }
    }

    private SignBoards() {
    }

    /** The models are loading again (a resource reload): boards are read afresh. */
    static void forget() {
        BOARDS.clear();
    }

    /** Reads a sign state's board from its model as it bakes, and keeps it; other blocks are left alone. */
    static void remember(BlockState state, BlockStateModel model) {
        if (!(state.getBlock() instanceof SignBlock)) {
            return;
        }
        List<BlockStateModelPart> parts = new ArrayList<>();
        try {
            model.collectParts(RandomSource.create(VARIANT_SEED), parts);
        } catch (RuntimeException needsTheWorld) {
            return;
        }
        Board highest = null;
        for (BlockStateModelPart part : parts) {
            for (Direction direction : new Direction[] {Direction.UP, null}) {
                for (BakedQuad quad : part.getQuads(direction)) {
                    Board board = upwardFace(quad);
                    if (board != null && (highest == null || board.y() > highest.y())) {
                        highest = board;
                    }
                }
            }
        }
        if (highest != null) {
            BOARDS.put(state, highest);
        }
    }

    /** The board read for a sign state, or null where none was (not a sign, or a model with no top). */
    static @Nullable Board of(BlockState state) {
        return BOARDS.get(state);
    }

    private static @Nullable Board upwardFace(BakedQuad quad) {
        if (quad.direction() != Direction.UP) {
            return null;
        }
        float[] x = new float[BakedQuad.VERTEX_COUNT];
        float[] z = new float[BakedQuad.VERTEX_COUNT];
        float y = quad.position(0).y();
        for (int vertex = 0; vertex < BakedQuad.VERTEX_COUNT; vertex++) {
            Vector3fc position = quad.position(vertex);
            if (Math.abs(position.y() - y) > FLAT) {
                return null;
            }
            x[vertex] = position.x();
            z[vertex] = position.z();
        }
        return new Board(x, z, y);
    }
}
