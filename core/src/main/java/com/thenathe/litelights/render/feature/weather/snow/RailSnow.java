package com.thenathe.litelights.render.feature.weather.snow;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.BaseRailBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

/**
 * Snow on rails (snow137, the owner: snow around and between the rails with the metal showing).
 * A rail is one flat face with a cut-out texture, lying on the ground or up a slope, so the snow
 * follows that texture: it lies on the sixteenths of the face its texture leaves clear and none
 * on those it draws (the rails and the sleepers), read from the sprite's own pixels as the models
 * bake. Any rail of any mod or resource pack drawn that way gets snow in its own gaps, straight,
 * curved or sloped, whatever its texture.
 *
 * <p>The snow rises level with the snow round the rail (railsnow137, the owner: "the level of the
 * snow should match the surrounding snow with a deeper cutout for the rails"), so the metal and
 * the sleepers lie at the bottom of cut-outs in it ({@link #lift}), and up a slope it fills the
 * wedge under the face down to the block's floor ("the diagonals should have the bottom part
 * filled kinda like a triangle").
 */
final class RailSnow {
    /** The variant read where a block has several, as SnowLedges reads them. */
    private static final long VARIANT_SEED = 42L;
    private static final float FLAT = 1.0e-4f;
    private static final float SIXTEENTH = 1.0f / 16.0f;
    /** How far a face must rise across the block to count as a slope, with a wedge of snow under it. */
    private static final float SLOPED = SIXTEENTH / 2.0f;
    /** How close a corner must lie to a side of the block to count as on it. */
    private static final float ON_SIDE = 1.0e-3f;
    /**
     * How many rails beside a rail are looked past for the snow beyond them ({@link #layersBeside}):
     * tracks laid side by side, as in a station.
     */
    static final int RAIL_REACH = 4;
    private static final int GRID = SnowSurfaces.GRID;
    private static final Map<BlockState, Decal> DECALS = new ConcurrentHashMap<>();

    /**
     * A rail's face: the point of the face at each place of its texture ({@code s} and {@code t},
     * 0 to 1 across the sprite) is {@code origin + s * alongS + t * alongT}, in blocks; and the
     * sixteenths of the texture it leaves clear, where the snow lies (height 1, as rectangles).
     */
    record Decal(float[] origin, float[] alongS, float[] alongT, SnowSurfaces clear) {
        /** The face's point at a place of its texture, into {@code out}. */
        void at(float s, float t, float[] out) {
            for (int axis = 0; axis < 3; axis++) {
                out[axis] = origin[axis] + s * alongS[axis] + t * alongT[axis];
            }
        }

        /** The face's four edges, round its texture's corners in turn, each with the side of the block it lies on. */
        List<Edge> edges() {
            float[][] corners = new float[4][3];
            at(0.0f, 0.0f, corners[0]);
            at(1.0f, 0.0f, corners[1]);
            at(1.0f, 1.0f, corners[2]);
            at(0.0f, 1.0f, corners[3]);
            List<Edge> edges = new ArrayList<>(4);
            for (int corner = 0; corner < 4; corner++) {
                float[] start = corners[corner];
                float[] end = corners[(corner + 1) % 4];
                edges.add(new Edge(start, end, blockSide(start, end)));
            }
            return edges;
        }

        /** The height of the face's lowest corner, in blocks. */
        float lowest() {
            float lowest = Float.MAX_VALUE;
            for (Edge edge : edges()) {
                lowest = Math.min(lowest, edge.start()[1]);
            }
            return lowest;
        }

        /** Whether the face rises across the block, as a rail up a slope does. */
        boolean sloped() {
            float lowest = Float.MAX_VALUE;
            float highest = -Float.MAX_VALUE;
            for (Edge edge : edges()) {
                lowest = Math.min(lowest, edge.start()[1]);
                highest = Math.max(highest, edge.start()[1]);
            }
            return highest - lowest > SLOPED;
        }

        /**
         * Whether this face, in the block on {@code side} of another, has an edge on the side toward
         * it running exactly along {@code edge} of the other's face: two slopes side by side, whose
         * wedges of snow meet there.
         */
        boolean meets(Edge edge, Direction side) {
            for (Edge own : edges()) {
                if (own.blockSide() != side.getOpposite()) {
                    continue;
                }
                float[] start = {own.start()[0] + side.getStepX(), own.start()[1], own.start()[2] + side.getStepZ()};
                float[] end = {own.end()[0] + side.getStepX(), own.end()[1], own.end()[2] + side.getStepZ()};
                if (same(start, edge.start()) && same(end, edge.end()) || same(start, edge.end()) && same(end, edge.start())) {
                    return true;
                }
            }
            return false;
        }

        /**
         * The face through three corners, from their positions and their places on the texture
         * ({@code s}, {@code t}), or null where those places are in a line.
         */
        static @Nullable Decal through(float[][] positions, float[] s, float[] t, SnowSurfaces clear) {
            float ds1 = s[1] - s[0];
            float dt1 = t[1] - t[0];
            float ds2 = s[2] - s[0];
            float dt2 = t[2] - t[0];
            float determinant = ds1 * dt2 - ds2 * dt1;
            if (Math.abs(determinant) < FLAT) {
                return null;
            }
            float[] origin = new float[3];
            float[] alongS = new float[3];
            float[] alongT = new float[3];
            for (int axis = 0; axis < 3; axis++) {
                float dp1 = positions[1][axis] - positions[0][axis];
                float dp2 = positions[2][axis] - positions[0][axis];
                alongS[axis] = (dp1 * dt2 - dp2 * dt1) / determinant;
                alongT[axis] = (dp2 * ds1 - dp1 * ds2) / determinant;
                origin[axis] = positions[0][axis] - s[0] * alongS[axis] - t[0] * alongT[axis];
            }
            return new Decal(origin, alongS, alongT, clear);
        }
    }

    /** One edge of a rail's face, in blocks, and the side of the block it lies on (null where it lies inside). */
    record Edge(float[] start, float[] end, @Nullable Direction blockSide) {
    }

    /**
     * A wall of a cut-out in a rail's snow, in sixteenths of the texture: on the line {@code plane}
     * across the texture's side {@code side} (its {@code t} for north and south, its {@code s} for
     * west and east), from {@code from} to {@code to} along it, facing that side, out of the clear
     * part and into the drawn rail beside it, or off the texture's end.
     */
    record Wall(Direction side, int plane, int from, int to) {
    }

    /** Whether a texture's pixel is clear. */
    interface Pixels {
        boolean clear(int x, int y);
    }

    private RailSnow() {
    }

    /** The models are loading again (a resource reload): rails are read afresh. */
    static void forget() {
        DECALS.clear();
    }

    /** Reads a rail state's face from its model as it bakes, and keeps it; whether one was kept. */
    static boolean remember(BlockState state, BlockStateModel model) {
        if (!(state.getBlock() instanceof BaseRailBlock)) {
            return false;
        }
        List<BlockStateModelPart> parts = new ArrayList<>();
        try {
            model.collectParts(RandomSource.create(VARIANT_SEED), parts);
        } catch (RuntimeException needsTheWorld) {
            return false;
        }
        BakedQuad face = null;
        float steepest = 0.0f;
        for (BlockStateModelPart part : parts) {
            for (Direction direction : Direction.values()) {
                for (BakedQuad quad : part.getQuads(direction)) {
                    float up = upward(quad);
                    if (up > steepest) {
                        steepest = up;
                        face = quad;
                    }
                }
            }
            for (BakedQuad quad : part.getQuads(null)) {
                float up = upward(quad);
                if (up > steepest) {
                    steepest = up;
                    face = quad;
                }
            }
        }
        if (face == null) {
            return false;
        }
        TextureAtlasSprite sprite = face.materialInfo().sprite();
        SpriteContents contents = sprite.contents();
        SnowSurfaces clear;
        try {
            clear = clearCells(contents.width(), contents.height(), (x, y) -> contents.isTransparent(0, x, y));
        } catch (RuntimeException imageGone) {
            return false;
        }
        if (clear.isEmpty()) {
            return false;
        }
        float[][] positions = new float[3][];
        float[] s = new float[3];
        float[] t = new float[3];
        for (int vertex = 0; vertex < 3; vertex++) {
            Vector3fc position = face.position(vertex);
            positions[vertex] = new float[] {position.x(), position.y(), position.z()};
            long uv = face.packedUV(vertex);
            s[vertex] = (UVPair.unpackU(uv) - sprite.getU0()) / (sprite.getU1() - sprite.getU0());
            t[vertex] = (UVPair.unpackV(uv) - sprite.getV0()) / (sprite.getV1() - sprite.getV0());
        }
        Decal decal = Decal.through(positions, s, t, clear);
        if (decal == null) {
            return false;
        }
        DECALS.put(state, decal);
        return true;
    }

    /** The face read for a rail state, or null where none was. */
    static @Nullable Decal of(BlockState state) {
        return DECALS.get(state);
    }

    /**
     * How far the snow lies over a rail's face, in blocks, where the snow round the rail is
     * {@code layers} deep: level with that snow at the face's lowest corner ({@code lowest}, in
     * blocks), so on the ground it is as high as the snow beside the rail, and up a slope it runs
     * parallel to the face from the snow at its foot to the snow at its top. Never less than a
     * sixteenth, as thin as a rail's snow lies in a single layer.
     */
    static float lift(float lowest, int layers) {
        return Math.max(SIXTEENTH, layers * 2 * SIXTEENTH - lowest);
    }

    /**
     * Layers of snow round a rail, or 0: the snow at a block's base, as round a fence post
     * ({@link FakeSnow#atBase}), and at least as deep as the real snow beside it by the same rule of
     * two sides or more, looking past other rails ({@link #layersBeside}).
     */
    static int layers(SnowState snow, BlockAndLightGetter world, Holder<Biome> biome, BlockPos pos, BlockState state,
                      boolean record) {
        if (!FakeSnow.baseOpen(snow, world, pos, state)) {
            return 0;
        }
        int layers = FakeSnow.meetNeighbours(FakeSnow.layers(snow, world, biome, pos, pos, record), world, pos);
        if (world.getBrightness(LightLayer.SKY, pos) >= FakeSnow.FULL_SKY) {
            layers = Math.max(layers, Math.min(layersBeside(world, pos), SnowLayerRule.MOST_LAYERS));
        }
        return layers;
    }

    /**
     * The shallowest snow layer beside a rail on two of its sides or more, or 0, as
     * {@link RealSnow#shallowestOfTwoOrMoreBeside}, except that on each side up to
     * {@link #RAIL_REACH} rails in a row are looked past to the block beyond them. Tracks laid side by
     * side then each take the snow on both sides of the pair, where alone each would find snow on
     * one side only and lie lower than the field round them.
     */
    static int layersBeside(BlockGetter level, BlockPos pos) {
        int sides = 0;
        int shallowest = Integer.MAX_VALUE;
        BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            beside.set(pos);
            BlockState state = level.getBlockState(beside.move(side));
            for (int step = 0; step < RAIL_REACH && state.getBlock() instanceof BaseRailBlock; step++) {
                state = level.getBlockState(beside.move(side));
            }
            if (state.getBlock() instanceof SnowLayerBlock) {
                sides++;
                shallowest = Math.min(shallowest, state.getValue(SnowLayerBlock.LAYERS));
            }
        }
        return sides >= 2 ? shallowest : 0;
    }

    /**
     * The walls of the cut-outs in a rail's snow: wherever a clear sixteenth of the texture meets a
     * drawn one, or the texture's end, merged into the longest runs along each line, so a wall down
     * the side of a rail is one piece however the clear parts beside it are cut up.
     */
    static List<Wall> walls(SnowSurfaces clear) {
        List<Wall> walls = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            for (int line = 0; line < GRID; line++) {
                int start = -1;
                for (int along = 0; along <= GRID; along++) {
                    boolean wall = along < GRID && wallAt(clear, side, line, along);
                    if (wall && start < 0) {
                        start = along;
                    } else if (!wall && start >= 0) {
                        int plane = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? line + 1 : line;
                        walls.add(new Wall(side, plane, start, along));
                        start = -1;
                    }
                }
            }
        }
        return walls;
    }

    /** Whether the clear sixteenth on row or column {@code line} at {@code along} has a wall on {@code side}. */
    private static boolean wallAt(SnowSurfaces clear, Direction side, int line, int along) {
        boolean alongS = side.getAxis() == Direction.Axis.Z;
        int s = alongS ? along : line;
        int t = alongS ? line : along;
        return clear.heightAt(s, t) > 0 && clear.heightAt(s + side.getStepX(), t + side.getStepZ()) == 0;
    }

    /** The side of the block a line in blocks lies on, both its ends at that side, or null. */
    static @Nullable Direction blockSide(float[] start, float[] end) {
        if (near(start[0], 0.0f) && near(end[0], 0.0f)) {
            return Direction.WEST;
        }
        if (near(start[0], 1.0f) && near(end[0], 1.0f)) {
            return Direction.EAST;
        }
        if (near(start[2], 0.0f) && near(end[2], 0.0f)) {
            return Direction.NORTH;
        }
        if (near(start[2], 1.0f) && near(end[2], 1.0f)) {
            return Direction.SOUTH;
        }
        return null;
    }

    private static boolean near(float value, float to) {
        return Math.abs(value - to) < ON_SIDE;
    }

    private static boolean same(float[] a, float[] b) {
        return near(a[0], b[0]) && near(a[1], b[1]) && near(a[2], b[2]);
    }

    /**
     * The sixteenths of a texture {@code width} by {@code height} pixels it leaves wholly clear, as
     * rectangles of height 1 ({@code x} along the texture, {@code z} down it). A sixteenth with any
     * pixel drawn is the rail's, so a finer texture never has snow over a rail's edge, and a coarser
     * one gives each pixel the sixteenths it spans.
     */
    static SnowSurfaces clearCells(int width, int height, Pixels pixels) {
        int[] heights = new int[GRID * GRID];
        for (int cellZ = 0; cellZ < GRID; cellZ++) {
            int fromY = cellZ * height / GRID;
            int toY = Math.max(fromY + 1, (cellZ + 1) * height / GRID);
            for (int cellX = 0; cellX < GRID; cellX++) {
                int fromX = cellX * width / GRID;
                int toX = Math.max(fromX + 1, (cellX + 1) * width / GRID);
                heights[cellZ * GRID + cellX] = allClear(pixels, fromX, fromY, toX, toY) ? 1 : 0;
            }
        }
        return SnowSurfaces.ofHeights(heights);
    }

    private static boolean allClear(Pixels pixels, int fromX, int fromY, int toX, int toY) {
        for (int y = fromY; y < toY; y++) {
            for (int x = fromX; x < toX; x++) {
                if (!pixels.clear(x, y)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** How far a quad's face looks up (its normal's height, 0 where it doesn't look up at all). */
    private static float upward(BakedQuad quad) {
        Vector3fc a = quad.position(0);
        Vector3fc b = quad.position(1);
        Vector3fc c = quad.position(2);
        float abX = b.x() - a.x();
        float abY = b.y() - a.y();
        float abZ = b.z() - a.z();
        float acX = c.x() - a.x();
        float acY = c.y() - a.y();
        float acZ = c.z() - a.z();
        float normalX = abY * acZ - abZ * acY;
        float normalY = abZ * acX - abX * acZ;
        float normalZ = abX * acY - abY * acX;
        float length = (float) Math.sqrt(normalX * normalX + normalY * normalY + normalZ * normalZ);
        return length < FLAT ? 0.0f : Math.max(0.0f, normalY / length);
    }
}
