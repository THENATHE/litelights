package com.thenathe.litelights.render.shadow;

import com.thenathe.litelights.render.compat.SharedSpaces;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * Builds a section's depth-only shadow casters on a worker thread.
 *
 * <ul>
 *   <li>Full opaque cubes become merged rectangles: every exposed face of a slice is greedily
 *   merged, so flat ground costs a handful of quads.</li>
 *   <li>Every other block with a model (slabs, stairs, fences, plants, leaves) contributes its own
 *   model quads. Cutout quads keep their atlas coordinates so the shadow shader can alpha-test
 *   them; translucent quads (glass, ice, water) cast nothing.</li>
 *   <li>Block entities whose block model has no geometry (chests, banners, heads, shulker boxes:
 *   in 26.3 their block models carry only a particle texture) cast through their outline shape.</li>
 *   <li>A block space Joinery shares (SharedSpaces) casts every piece in it, where Joinery puts it.</li>
 * </ul>
 *
 * Model quad lists are only read, never kept or compared by identity: FerriteCore shares them
 * between models.
 */
public final class CasterMeshBuilder {
    private static final Direction[] DIRECTIONS = Direction.values();
    /** QA: cut-out quads cast as solid quads from the next build on, to tell their alpha test apart from the rest. */
    public static volatile boolean opaqueCutoutForQa;
    private static final int CELLS = 16 * 16 * 16;

    private final CasterMeshWriter writer;
    private final RandomSource random = RandomSource.create();
    private final List<BlockStateModelPart> parts = new ArrayList<>();
    /**
     * The full opaque cubes, one row of 16 bits per (y, z): bit x of {@code solidRows[y << 4 | z]}.
     * Faces are found a whole row at a time from these: a cell's face shows where the cell is
     * solid and its neighbour that way isn't.
     */
    private final int[] solidRows = new int[16 * 16];
    /** The slice being merged: 16 rows of 16 bits, u across and v down, as GreedyFaceMerger takes them. */
    private final int[] sliceRows = new int[GreedyFaceMerger.SIZE];
    /** East and west faces, gathered per slice x: bit y of {@code sideRows[x << 4 | z]}. */
    private final int[] sideRows = new int[16 * 16];
    /** Every other block that isn't air, by its index (y << 8 | z << 4 | x), in index order. */
    private final int[] modelCells = new int[CELLS];
    private final BlockState[] modelStates = new BlockState[CELLS];
    private int modelCount;
    /** The last state classified: sections are mostly long runs of one block. */
    private @Nullable BlockState lastState;
    private boolean lastStateSolid;
    private final BlockPos.MutableBlockPos worldPos = new BlockPos.MutableBlockPos();
    /**
     * The slice being merged, for {@link #rectangleEmitter}: one consumer for every slice instead of
     * a capturing lambda per slice.
     */
    private Direction.Axis sliceAxis = Direction.Axis.X;
    private float slicePlane;
    private final IntConsumer rectangleEmitter = rectangle -> emitRectangle(sliceAxis, slicePlane, rectangle);
    /** The shared space being emitted, for {@link #pieceEmitter}, as with the slice above. */
    private @Nullable BlockStateModelSet pieceModels;
    private int pieceX;
    private int pieceY;
    private int pieceZ;
    private final SharedSpaces.PieceVisitor pieceEmitter = this::emitPiece;

    /** Mesh arrays come from {@code arrays}; whoever takes a built mesh gives its array back there. */
    CasterMeshBuilder(CasterArrayPool arrays) {
        writer = new CasterMeshWriter(arrays);
    }

    public CasterMesh build(SectionSnapshot section, BlockStateModelSet models) {
        return build(section, models, null);
    }

    /**
     * {@code level} is the level the section was copied from. It is only handed to Joinery, to ask
     * what shares a block space; no block is read from it here. Without it (or without Joinery) a
     * shared space casts only its host, in its normal place.
     */
    public CasterMesh build(SectionSnapshot section, BlockStateModelSet models, @Nullable Level level) {
        writer.reset();
        if (sortBlocks(section)) {
            for (Direction direction : DIRECTIONS) {
                emitMergedFaces(section, direction);
            }
        }
        emitModelBlocks(section, models, level);
        Arrays.fill(modelStates, 0, modelCount, null);
        lastState = null;
        pieceModels = null;
        return writer.finish(section.sectionKey());
    }

    /**
     * One pass over the section: full opaque cubes into {@link #solidRows}, every other block that
     * isn't air into the model list. Returns whether there is any full opaque cube.
     */
    private boolean sortBlocks(SectionSnapshot section) {
        modelCount = 0;
        int anySolid = 0;
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                int row = 0;
                for (int x = 0; x < 16; x++) {
                    BlockState state = section.get(x, y, z);
                    if (state.isAir()) {
                        continue;
                    }
                    if (isSolid(state)) {
                        row |= 1 << x;
                    } else {
                        modelCells[modelCount] = y << 8 | z << 4 | x;
                        modelStates[modelCount++] = state;
                    }
                }
                solidRows[y << 4 | z] = row;
                anySolid |= row;
            }
        }
        return anySolid != 0;
    }

    private boolean isSolid(BlockState state) {
        if (state != lastState) {
            lastState = state;
            lastStateSolid = isFullOpaqueCube(state);
        }
        return lastStateSolid;
    }

    private static boolean isFullOpaqueCube(BlockState state) {
        return !state.isAir() && state.isSolidRender() && state.getRenderShape() == RenderShape.MODEL;
    }

    /**
     * Each slice along the direction becomes a mask of the faces that show on that side, which is
     * then merged. In-plane axes in X, Y, Z order: X faces use (u, v) = (y, z), Y faces (x, z), Z
     * faces (x, y). Up and down faces and north and south faces come straight from the rows; east
     * and west faces are gathered across the rows first.
     */
    private void emitMergedFaces(SectionSnapshot section, Direction direction) {
        Direction.Axis axis = direction.getAxis();
        boolean positive = direction.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        sliceAxis = axis;
        if (axis == Direction.Axis.X) {
            gatherSideFaces(section, direction);
        }
        for (int slice = 0; slice < 16; slice++) {
            int any = 0;
            for (int v = 0; v < 16; v++) {
                int row = switch (axis) {
                    case X -> sideRows[slice << 4 | v];
                    case Y -> exposedAlongY(section, direction, slice, v);
                    case Z -> exposedAlongZ(section, direction, v, slice);
                };
                sliceRows[v] = row;
                any |= row;
            }
            if (any == 0) {
                continue;
            }
            slicePlane = positive ? slice + 1 : slice;
            GreedyFaceMerger.merge(sliceRows, rectangleEmitter);
        }
    }

    /** Up or down faces in row (y, z), bits x. */
    private int exposedAlongY(SectionSnapshot section, Direction direction, int y, int z) {
        int row = solidRows[y << 4 | z];
        if (row == 0) {
            return 0;
        }
        int neighbourY = y + direction.getStepY();
        int beside = neighbourY >= 0 && neighbourY < 16 ? solidRows[neighbourY << 4 | z] : neighbourRow(section, direction, row, y, z);
        return row & ~beside;
    }

    /** North or south faces in row (y, z), bits x. */
    private int exposedAlongZ(SectionSnapshot section, Direction direction, int y, int z) {
        int row = solidRows[y << 4 | z];
        if (row == 0) {
            return 0;
        }
        int neighbourZ = z + direction.getStepZ();
        int beside = neighbourZ >= 0 && neighbourZ < 16 ? solidRows[y << 4 | neighbourZ] : neighbourRow(section, direction, row, y, z);
        return row & ~beside;
    }

    /**
     * The solid cells of the neighbouring section's row beside (y, z), across a section face, as
     * bits x. Only the cells this row needs (its solid ones) are looked up.
     */
    private int neighbourRow(SectionSnapshot section, Direction direction, int row, int y, int z) {
        int beside = 0;
        for (int bits = row; bits != 0; bits &= bits - 1) {
            int x = Integer.numberOfTrailingZeros(bits);
            if (isSolid(section.neighbour(x, y, z, direction))) {
                beside |= 1 << x;
            }
        }
        return beside;
    }

    /**
     * East or west faces for every slice x, into {@link #sideRows} as bit y of row (x, z): each row
     * (y, z) is compared with itself shifted by one block, the section's edge with its neighbour.
     */
    private void gatherSideFaces(SectionSnapshot section, Direction direction) {
        Arrays.fill(sideRows, 0);
        boolean east = direction == Direction.EAST;
        int edgeX = east ? 15 : 0;
        for (int y = 0; y < 16; y++) {
            for (int z = 0; z < 16; z++) {
                int row = solidRows[y << 4 | z];
                if (row == 0) {
                    continue;
                }
                int beside = east ? row >>> 1 : row << 1 & 0xFFFF;
                if ((row >> edgeX & 1) != 0 && isSolid(section.neighbour(edgeX, y, z, direction))) {
                    beside |= 1 << edgeX;
                }
                for (int faces = row & ~beside; faces != 0; faces &= faces - 1) {
                    int x = Integer.numberOfTrailingZeros(faces);
                    sideRows[x << 4 | z] |= 1 << y;
                }
            }
        }
    }

    /** Writes one merged rectangle, with u and v mapped to world axes as in emitMergedFaces. */
    private void emitRectangle(Direction.Axis axis, float plane, int rectangle) {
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

    private void emitModelBlocks(SectionSnapshot section, BlockStateModelSet models, @Nullable Level level) {
        // Full opaque cubes and blocks with a block entity are never the host of a shared space (a
        // bed can have a carpet under it, which it hides), so only the other blocks are asked about.
        boolean askJoinery = level != null && SharedSpaces.get().active();
        for (int i = 0; i < modelCount; i++) {
            int cell = modelCells[i];
            int x = cell & 15;
            int y = cell >> 8;
            int z = cell >> 4 & 15;
            BlockState state = modelStates[i];
            if (askJoinery && !state.hasBlockEntity() && emitPieces(section, models, level, state, x, y, z)) {
                continue;
            }
            boolean modelHasGeometry = state.getRenderShape() == RenderShape.MODEL
                && emitModel(section, models, state, x, y, z);
            if (!modelHasGeometry && castsThroughShape(state)) {
                emitShapeBoxes(state, x, y, z);
            }
        }
    }

    /** Emits a block's model quads; returns whether the model has any geometry at all, culled or not. */
    private boolean emitModel(SectionSnapshot section, BlockStateModelSet models, BlockState state, int x, int y, int z) {
        worldPos.set(section.originX() + x, section.originY() + y, section.originZ() + z);
        random.setSeed(state.getSeed(worldPos));
        parts.clear();
        models.get(state).collectParts(random, parts);
        // Grass, flowers, ferns, bamboo and the like are drawn shifted by a random amount per
        // position. The game's own offset function is used, as in its chunk meshing, so the shadow
        // always sits under the plant as drawn, whatever a mod makes that function return.
        Vec3 offset = state.getOffset(worldPos);
        float originX = x + (float) offset.x;
        float originY = y + (float) offset.y;
        float originZ = z + (float) offset.z;
        boolean hasGeometry = false;
        for (BlockStateModelPart part : parts) {
            for (Direction direction : DIRECTIONS) {
                List<BakedQuad> quads = part.getQuads(direction);
                hasGeometry |= !quads.isEmpty();
                if (!Block.shouldRenderFace(state, section.neighbour(x, y, z, direction), direction)) {
                    continue;
                }
                emitQuads(quads, originX, originY, originZ);
            }
            List<BakedQuad> unculled = part.getQuads(null);
            hasGeometry |= !unculled.isEmpty();
            emitQuads(unculled, originX, originY, originZ);
        }
        return hasGeometry;
    }

    /**
     * Emits every piece of a block space Joinery shares, the host among them; returns false for an
     * ordinary block, which is emitted as before.
     */
    private boolean emitPieces(SectionSnapshot section, BlockStateModelSet models, Level level, BlockState host, int x, int y, int z) {
        worldPos.set(section.originX() + x, section.originY() + y, section.originZ() + z);
        pieceModels = models;
        pieceX = x;
        pieceY = y;
        pieceZ = z;
        return SharedSpaces.get().forEachPiece(level, worldPos, host, pieceEmitter) > 0;
    }

    /**
     * One piece of a shared space, moved as Joinery says. Joinery's move takes the place of the random
     * shift flowers and grass get, so the block's offset isn't added, and the random source is seeded
     * as Joinery seeds it when it draws the piece. No face is culled: the neighbour test assumes a
     * block alone in its space and in its normal place, and these are a few small models.
     */
    private void emitPiece(BlockState piece, float offsetX, float offsetY, float offsetZ) {
        if (piece.getRenderShape() != RenderShape.MODEL) {
            return;
        }
        random.setSeed(piece.getSeed(worldPos));
        parts.clear();
        pieceModels.get(piece).collectParts(random, parts);
        float originX = pieceX + offsetX;
        float originY = pieceY + offsetY;
        float originZ = pieceZ + offsetZ;
        for (BlockStateModelPart part : parts) {
            for (Direction direction : DIRECTIONS) {
                emitQuads(part.getQuads(direction), originX, originY, originZ);
            }
            emitQuads(part.getQuads(null), originX, originY, originZ);
        }
    }

    /** Portals have outline shapes too, but they are light, not matter. */
    private static boolean castsThroughShape(BlockState state) {
        return state.hasBlockEntity() && !state.is(BlockTags.PORTALS);
    }

    /**
     * Block entities drawn without block model geometry (chests, banners, heads, shulker boxes) cast
     * through their outline shape. That covers vanilla's own renderers, which the cached map can't
     * replay, and mods such as Better Block Entities, which draw these blocks into chunk meshes in
     * their own way. Only the stateless shape is used, so no level access is needed.
     */
    private void emitShapeBoxes(BlockState state, int x, int y, int z) {
        for (AABB box : state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()) {
            float x0 = (float) (x + box.minX);
            float y0 = (float) (y + box.minY);
            float z0 = (float) (z + box.minZ);
            float x1 = (float) (x + box.maxX);
            float y1 = (float) (y + box.maxY);
            float z1 = (float) (z + box.maxZ);
            boxFace(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
            boxFace(x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
            boxFace(x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
            boxFace(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
            boxFace(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
            boxFace(x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0);
        }
    }

    private void boxFace(float ax, float ay, float az, float bx, float by, float bz,
                         float cx, float cy, float cz, float dx, float dy, float dz) {
        writer.vertex(ax, ay, az, 0, 0, 0);
        writer.vertex(bx, by, bz, 0, 0, 0);
        writer.vertex(cx, cy, cz, 0, 0, 0);
        writer.vertex(dx, dy, dz, 0, 0, 0);
        writer.endQuad();
    }

    private void emitQuads(List<BakedQuad> quads, float x, float y, float z) {
        for (int i = 0, count = quads.size(); i < count; i++) {
            BakedQuad quad = quads.get(i);
            ChunkSectionLayer layer = quad.materialInfo().layer();
            if (layer.translucent()) {
                continue;
            }
            int flags = layer == ChunkSectionLayer.CUTOUT && !opaqueCutoutForQa ? CasterMesh.FLAG_ALPHA_TEST : 0;
            for (int vertex = 0; vertex < 4; vertex++) {
                Vector3fc position = quad.position(vertex);
                long uv = quad.packedUV(vertex);
                writer.vertex(x + position.x(), y + position.y(), z + position.z(), UVPair.unpackU(uv), UVPair.unpackV(uv), flags);
            }
            writer.endQuad();
        }
    }
}
