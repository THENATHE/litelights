package com.thenathe.litelights.render.feature.weather.snow;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * Snow on ledges (snowledge133, the owner): in a stack where each block is narrower than the one
 * under it (a wall on a block, a fence post on the wall, a lightning rod on the post, iron bars on
 * the rod), the lower block's top shows round the upper one's foot, and snow lies on that ring. Of
 * blocks the same size stacked (five fence posts, whatever their wood) only the top one is snowed,
 * as before (far-snow-115), and a block as wide as the one under it or wider adds nothing.
 *
 * <p>"Narrower" is measured from what is drawn: each block state's {@link LedgeShape}, read from its
 * baked model's flat faces as the models bake ({@link #remember}), or from its outline where the
 * model draws nothing (a block entity's). A lightning rod's outline is as wide as a fence post, but
 * its stem is drawn half as wide, so the post shows a ring round it, as the owner sees it. What is
 * drawn counts only within the outline, so parts another mod's wrapper adds to the model (a snow
 * layer of its own in a fence's space) don't widen the block's foot (snow137).
 *
 * <p>The ring is drawn by the upper block, at the bottom of its own space (SnowGeometry), so only the
 * thin blocks that stand on another are wrapped; full blocks under them are only read. It takes the
 * season's snow by the same rule as any fake snow ({@link FakeSnow#layers}, open sky over the upper
 * block, cold enough there), and only the part of the ring that nothing higher up the column hangs
 * over ({@link #exposed}).
 */
final class SnowLedges {
    /** The variant read where a block has several (they differ in turn and texture, not in size). */
    private static final long VARIANT_SEED = 42L;
    private static final float FLAT = 1.0e-4f;
    private static final Map<BlockState, LedgeShape> SHAPES = new ConcurrentHashMap<>();
    /** One copy of each shape: most states share a handful (a full block's above all). */
    private static final Map<LedgeShape, LedgeShape> INTERNED = new ConcurrentHashMap<>();

    private SnowLedges() {
    }

    /** The models are loading again (a resource reload): shapes are read afresh. */
    static void forget() {
        SHAPES.clear();
        INTERNED.clear();
    }

    /** Reads a block state's shape from its model as it bakes, and keeps it. */
    static LedgeShape remember(BlockState state, BlockStateModel model) {
        return remember(state, fromModel(state, model));
    }

    /** Keeps a block state's shape (the bake, or a test standing in for it). */
    static LedgeShape remember(BlockState state, LedgeShape shape) {
        LedgeShape kept = INTERNED.computeIfAbsent(shape, same -> same);
        SHAPES.put(state, kept);
        return kept;
    }

    /** The shape of a block state: as its model was read, or its outline for a state no model was baked for. */
    static LedgeShape of(BlockState state) {
        LedgeShape shape = SHAPES.get(state);
        return shape != null ? shape : remember(state, fromOutline(state));
    }

    /** Whether a block state can show a ledge round its foot, so its model is wrapped. */
    static boolean standsNarrow(BlockState state, LedgeShape shape) {
        return shape.standsNarrow() && state.getFluidState().isEmpty() && !state.hasOffsetFunction();
    }

    /**
     * The sixteenths of the ledge round the foot of the block at {@code pos} that snow can reach, or
     * null for none: the block stands on a wider one, and no block higher up hangs over them. A block
     * that lets snow through, as the game's weather counts it (a torch, a candle, a flower pot), leaves
     * the block under it the top of its column, so where that block takes the visual snow on its own
     * top (a wall, a fence) it keeps that snow and gets no ring as well.
     */
    static long @Nullable [] exposed(BlockGetter world, BlockPos pos, BlockState state) {
        if (!standsNarrow(state, of(state))) {
            return null;
        }
        BlockPos below = pos.below();
        BlockState ground = world.getBlockState(below);
        if (ground.hasOffsetFunction() || RealSnow.vanillaLayers(ground) > 0 || ground.getBlock() instanceof PowderSnowBlock) {
            return null;
        }
        if (!FakeSnow.stopsSnow(state) && !SnowHosts.cached(ground).tops().isEmpty()) {
            return null;
        }
        long[] ledge = LedgeShape.ledge(of(ground), of(state));
        if (ledge == null) {
            return null;
        }
        BlockPos.MutableBlockPos above = pos.mutable();
        for (int step = 1; step <= FakeSnow.COLUMN_REACH; step++) {
            above.move(Direction.UP);
            BlockState over = world.getBlockState(above);
            if (step == 1 && over.is(state.getBlock())
                && over.getValueOrElse(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER) == DoubleBlockHalf.UPPER) {
                continue;
            }
            if (!FakeSnow.stopsSnow(over)) {
                continue;
            }
            if (!over.getFluidState().isEmpty() || !of(over).shelter(ledge)) {
                return null;
            }
        }
        return ledge;
    }

    private static LedgeShape fromModel(BlockState state, BlockStateModel model) {
        List<BlockStateModelPart> parts = new ArrayList<>();
        try {
            model.collectParts(RandomSource.create(VARIANT_SEED), parts);
        } catch (RuntimeException needsTheWorld) {
            return fromOutline(state);
        }
        LedgeShape.Builder builder = new LedgeShape.Builder();
        boolean drawn = false;
        for (BlockStateModelPart part : parts) {
            for (Direction direction : Direction.values()) {
                drawn |= addFlatFaces(builder, part.getQuads(direction));
            }
            drawn |= addFlatFaces(builder, part.getQuads(null));
        }
        return fromFaces(state, builder, drawn);
    }

    /**
     * A block state's shape from the flat faces its model draws ({@code drawn}: whether it draws
     * anything at all), read within its outline. A block one can't walk through whose model lies
     * flat nowhere (a chain's two crossed planes, in any of its three axes) is read by its outline,
     * so it stands, and keeps the snow off, by its own narrow footprint (snow137, the owner: "chains
     * should be a partial block like iron bars"); plants drawn the same way stay as they were, with
     * nothing to stand on or shelter.
     */
    static LedgeShape fromFaces(BlockState state, LedgeShape.Builder builder, boolean drawn) {
        if (!drawn || (!builder.hasFaces() && hasCollision(state))) {
            return fromOutline(state);
        }
        VoxelShape outline = outlineOf(state);
        if (outline != null) {
            outline.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> builder.outline(minX, minZ, maxX, maxZ));
        }
        return builder.build();
    }

    private static boolean hasCollision(BlockState state) {
        try {
            return !state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
        } catch (RuntimeException needsTheWorld) {
            return false;
        }
    }

    /** Adds the quads that lie flat, looking up or down; whether there were any quads at all. */
    private static boolean addFlatFaces(LedgeShape.Builder builder, List<BakedQuad> quads) {
        for (BakedQuad quad : quads) {
            Direction facing = quad.direction();
            if (facing != Direction.UP && facing != Direction.DOWN) {
                continue;
            }
            float minX = Float.MAX_VALUE;
            float minY = Float.MAX_VALUE;
            float minZ = Float.MAX_VALUE;
            float maxX = -Float.MAX_VALUE;
            float maxY = -Float.MAX_VALUE;
            float maxZ = -Float.MAX_VALUE;
            for (int vertex = 0; vertex < BakedQuad.VERTEX_COUNT; vertex++) {
                Vector3fc position = quad.position(vertex);
                minX = Math.min(minX, position.x());
                minY = Math.min(minY, position.y());
                minZ = Math.min(minZ, position.z());
                maxX = Math.max(maxX, position.x());
                maxY = Math.max(maxY, position.y());
                maxZ = Math.max(maxZ, position.z());
            }
            if (maxY - minY > FLAT) {
                continue;
            }
            if (square(quad, minX, minZ, maxX, maxZ)) {
                builder.face(minX, minZ, maxX, maxZ, minY, facing == Direction.UP, true);
            } else {
                float[] x = new float[BakedQuad.VERTEX_COUNT];
                float[] z = new float[BakedQuad.VERTEX_COUNT];
                for (int vertex = 0; vertex < BakedQuad.VERTEX_COUNT; vertex++) {
                    x[vertex] = quad.position(vertex).x();
                    z[vertex] = quad.position(vertex).z();
                }
                builder.slantedFace(x, z, minY, facing == Direction.UP);
            }
        }
        return !quads.isEmpty();
    }

    /** Whether every corner of a flat quad sits on its bounds' corners: not turned on the slant. */
    private static boolean square(BakedQuad quad, float minX, float minZ, float maxX, float maxZ) {
        for (int vertex = 0; vertex < BakedQuad.VERTEX_COUNT; vertex++) {
            Vector3fc position = quad.position(vertex);
            boolean onX = Math.abs(position.x() - minX) < FLAT || Math.abs(position.x() - maxX) < FLAT;
            boolean onZ = Math.abs(position.z() - minZ) < FLAT || Math.abs(position.z() - maxZ) < FLAT;
            if (!onX || !onZ) {
                return false;
            }
        }
        return true;
    }

    private static LedgeShape fromOutline(BlockState state) {
        VoxelShape shape = outlineOf(state);
        if (shape == null) {
            return LedgeShape.EMPTY;
        }
        LedgeShape.Builder builder = new LedgeShape.Builder();
        shape.forAllBoxes(builder::box);
        return builder.build();
    }

    private static @Nullable VoxelShape outlineOf(BlockState state) {
        try {
            return state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        } catch (RuntimeException needsTheWorld) {
            return null;
        }
    }
}
