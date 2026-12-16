package com.thenathe.litelights.render.feature.weather.snow;

import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * The visual snow's geometry, added to a block's quads as its chunk mesh is built (VisualSnowModel):
 * fake snow at a block's base (the game's own snow layer model, so it is vanilla's snow to the
 * pixel), fake snow on the upward surfaces of its shape (boxes with the snow layer's texture, as
 * deep as the layers, their sides down to the shape below), and the snowy overlay: snow weeping a
 * little way down the faces under any snow's edge, ragged, in short drips (SnowDrips). Everything
 * is ordinary solid terrain, so it is lit, shadowed, fogged and shaded like the land around it, on
 * Sodium and on the vanilla renderer alike (both mesh through Fabric's renderer API).
 */
final class SnowGeometry {
    private static final float SIXTEENTH = 1.0f / 16.0f;
    private static final float FLAT = 1.0e-4f;
    /** How far the overlay's drips stand off the face they lie on, so they never fight it for depth. */
    private static final float DRIP_LIFT = 0.0025f;
    private static final int WHITE = 0xFFFFFFFF;

    private SnowGeometry() {
    }

    static void emit(SnowState snow, SnowHosts.Host host, boolean ledge, QuadEmitter emitter, BlockAndTintGetter region,
                     BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cullTest) {
        // Grass, flowers and the like are drawn shifted a little off their block by the game; the
        // renderer shifts everything this block emits alike, so the snow is shifted back onto the block.
        if (state.hasOffsetFunction()) {
            Vec3 offset = state.getOffset(pos);
            if (!offset.equals(Vec3.ZERO)) {
                float x = (float) -offset.x;
                float y = (float) -offset.y;
                float z = (float) -offset.z;
                emitter.pushTransform(quad -> {
                    for (int vertex = 0; vertex < 4; vertex++) {
                        quad.pos(vertex, quad.x(vertex) + x, quad.y(vertex) + y, quad.z(vertex) + z);
                    }
                    return true;
                });
                try {
                    emitUnshifted(snow, host, ledge, emitter, region, pos, state, random, cullTest);
                } finally {
                    emitter.popTransform();
                }
                return;
            }
        }
        emitUnshifted(snow, host, ledge, emitter, region, pos, state, random, cullTest);
    }

    private static void emitUnshifted(SnowState snow, SnowHosts.Host host, boolean ledge, QuadEmitter emitter,
                                      BlockAndTintGetter region, BlockPos pos, BlockState state, RandomSource random,
                                      Predicate<Direction> cullTest) {
        if (host.realSnow()) {
            if (snow.drips()) {
                dripsBelow(snow, emitter, region, pos, state.getValue(SnowLayerBlock.LAYERS));
            }
            return;
        }
        Holder<Biome> biome = region.getBiomeFabric(pos);
        if (biome == null) {
            return;
        }
        // Snow already at the block's foot, real or the visual snow's own layer, leaves no ledge to snow.
        boolean footSnowed = false;
        if (host.base()) {
            int real = RealSnow.layersAt(region, pos, state, snow.betterSnow());
            if (real > 0) {
                footSnowed = true;
                // LambdaBetterGrass draws this snow; the overlay still weeps from it.
                if (snow.drips() && real < SnowLayerRule.MOST_LAYERS) {
                    dripsBelow(snow, emitter, region, pos, real);
                }
            } else if (snow.blocks()) {
                int layers = FakeSnow.atBase(snow, region, biome, pos, state, true);
                if (layers > 0) {
                    footSnowed = true;
                    snowLayer(emitter, region, pos, layers, random, cullTest);
                }
            }
        }
        if (ledge && snow.blocks() && !footSnowed) {
            long[] ring = SnowLedges.exposed(region, pos, state);
            if (ring != null) {
                int layers = FakeSnow.onLedge(snow, region, biome, pos, true);
                if (layers > 0) {
                    ledgeSnow(snow, emitter, region, pos, SnowLedges.of(state), ring, layers);
                }
            }
        }
        if (snow.blocks() && !host.tops().isEmpty()) {
            SnowSurfaces reached = FakeSnow.openSurfaces(region, pos, state);
            int layers = reached == null ? 0 : FakeSnow.onOpenTop(snow, region, biome, pos, true);
            if (layers > 0) {
                tops(snow, emitter, region, pos, reached, layers, snow.drips() && SnowHosts.takesDrips(state));
            }
        }
        if (snow.blocks()) {
            RailSnow.Decal rail = RailSnow.of(state);
            if (rail != null) {
                rails(snow, emitter, region, biome, pos, state, rail);
            }
            SignBoards.Board board = SignBoards.of(state);
            if (board != null) {
                board(snow, emitter, region, biome, pos, state, board);
            }
            BlockPos space = FakeSnow.hungOver(region, pos, state);
            if (space != null) {
                hungGround(snow, emitter, region, biome, pos, space);
            }
        }
    }

    /**
     * Snow on a sign's board (snow137), on the board's top face as its model draws it, at any of its
     * angles (SignBoards): a slab of snow {@code layers} eighths deep over that face, with its four
     * sides. Only where nothing higher up hangs over any of the board (a hanging sign's own support
     * mostly does), and without the overlay, which would hang from a board a sixteenth thick.
     */
    private static void board(SnowState snow, QuadEmitter emitter, BlockAndTintGetter region, Holder<Biome> biome,
                              BlockPos pos, BlockState state, SignBoards.Board board) {
        long[] open = FakeSnow.openTop(region, pos, state);
        if (open == null) {
            return;
        }
        long[] under = board.footprint();
        for (int word = 0; word < under.length; word++) {
            if ((under[word] & ~open[word]) != 0L) {
                return;
            }
        }
        int layers = FakeSnow.onOpenTop(snow, region, biome, pos, true);
        if (layers <= 0) {
            return;
        }
        TextureAtlasSprite sprite = snow.sprite();
        float[] x = board.x();
        float[] z = board.z();
        float bottom = board.y();
        float top = bottom + layers * 2 * SIXTEENTH;
        int light = light(region, pos.above());
        // The model's face looks up; turned the other way round, its corners are read backwards.
        boolean backwards = (x[1] - x[0]) * (z[2] - z[0]) - (z[1] - z[0]) * (x[2] - x[0]) > 0.0f;
        int[] order = backwards ? new int[] {3, 2, 1, 0} : new int[] {0, 1, 2, 3};
        for (int vertex = 0; vertex < 4; vertex++) {
            int corner = order[vertex];
            emitter.pos(vertex, x[corner], top, z[corner]).uv(vertex, u(sprite, x[corner]), v(sprite, z[corner]));
        }
        finish(emitter, Direction.UP, light);
        for (int edge = 0; edge < 4; edge++) {
            int from = order[edge];
            int to = order[(edge + 1) % 4];
            float length = (float) Math.hypot(x[to] - x[from], z[to] - z[from]);
            float height = top - bottom;
            emitter.pos(0, x[from], top, z[from]).uv(0, u(sprite, 0.0f), v(sprite, 0.0f));
            emitter.pos(1, x[from], bottom, z[from]).uv(1, u(sprite, 0.0f), v(sprite, height));
            emitter.pos(2, x[to], bottom, z[to]).uv(2, u(sprite, length), v(sprite, height));
            emitter.pos(3, x[to], top, z[to]).uv(3, u(sprite, length), v(sprite, 0.0f));
            Direction facing = Direction.getApproximateNearest(z[from] - z[to], 0.0f, x[to] - x[from]);
            finish(emitter, facing, light);
        }
    }

    /**
     * Snow on a rail (RailSnow): on each part of the rail's face its texture leaves clear, level with
     * the snow round the rail ({@link RailSnow#lift}), with walls down to the face round every part,
     * so the rails and the sleepers show at the bottom of cut-outs in the snow, on the ground or up a
     * slope. On the ground the walls reach a sixteenth under the face, to the ground the rail lies
     * on; up a slope the snow fills the wedge under the face instead ({@link #railWedge}).
     */
    private static void rails(SnowState snow, QuadEmitter emitter, BlockAndTintGetter region, Holder<Biome> biome,
                              BlockPos pos, BlockState state, RailSnow.Decal rail) {
        int layers = RailSnow.layers(snow, region, biome, pos, state, true);
        if (layers <= 0) {
            return;
        }
        TextureAtlasSprite sprite = snow.sprite();
        float lift = RailSnow.lift(rail.lowest(), layers);
        boolean sloped = rail.sloped();
        float foot = sloped ? 0.0f : -SIXTEENTH;
        float[][] corners = new float[4][3];
        for (SnowSurfaces.Top part : rail.clear().tops()) {
            float s0 = part.minX() * SIXTEENTH;
            float s1 = part.maxX() * SIXTEENTH;
            float t0 = part.minZ() * SIXTEENTH;
            float t1 = part.maxZ() * SIXTEENTH;
            rail.at(s0, t0, corners[0]);
            rail.at(s0, t1, corners[1]);
            rail.at(s1, t1, corners[2]);
            rail.at(s1, t0, corners[3]);
            for (float[] corner : corners) {
                corner[1] += lift;
            }
            railTop(emitter, sprite, corners);
        }
        for (RailSnow.Wall wall : RailSnow.walls(rail.clear())) {
            railWall(emitter, region, pos, sprite, rail, wall, foot, lift);
        }
        if (sloped) {
            railWedge(snow, emitter, region, pos, sprite, rail);
        }
    }

    /**
     * One wall of a cut-out in a rail's snow, from {@code foot} to {@code lift} over the face (in
     * blocks), facing out of the snow. Left out on a side of the block against a solid block, while
     * it stays within the block's space.
     */
    private static void railWall(QuadEmitter emitter, BlockAndTintGetter region, BlockPos pos, TextureAtlasSprite sprite,
                                 RailSnow.Decal rail, RailSnow.Wall wall, float foot, float lift) {
        float edge = wall.plane() * SIXTEENTH;
        float from = wall.from() * SIXTEENTH;
        float to = wall.to() * SIXTEENTH;
        float[] start = new float[3];
        float[] end = new float[3];
        boolean alongS = wall.side().getAxis() == Direction.Axis.Z;
        if (alongS) {
            rail.at(from, edge, start);
            rail.at(to, edge, end);
        } else {
            rail.at(edge, from, start);
            rail.at(edge, to, end);
        }
        Direction blockSide = RailSnow.blockSide(start, end);
        if (blockSide != null && Math.max(start[1], end[1]) + lift <= 1.0f + FLAT
            && region.getBlockState(pos.relative(blockSide)).isSolidRender()) {
            return;
        }
        // Out of the snow is across the texture toward the wall's side, wherever the face turns it.
        float[] across = alongS ? rail.alongT() : rail.alongS();
        float outward = wall.side().getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0f : -1.0f;
        railSide(emitter, sprite, start, end, start[1] + foot, start[1] + lift, end[1] + foot, end[1] + lift,
            outward * across[0], outward * across[2]);
    }

    /**
     * The wedge of snow under a sloped rail's face, down to the block's floor: an upright side under
     * each edge of the face, up to the face (the snow over the face has its own walls). A side against
     * a solid block keeps only what stands above that block, and one against a snowy slope beside it
     * whose wedge meets this one there is left out.
     */
    private static void railWedge(SnowState snow, QuadEmitter emitter, BlockAndTintGetter region, BlockPos pos,
                                  TextureAtlasSprite sprite, RailSnow.Decal rail) {
        float[] middle = new float[3];
        rail.at(0.5f, 0.5f, middle);
        for (RailSnow.Edge edge : rail.edges()) {
            float bottom = 0.0f;
            Direction side = edge.blockSide();
            if (side != null) {
                BlockPos besidePos = pos.relative(side);
                BlockState beside = region.getBlockState(besidePos);
                if (beside.isSolidRender() || beside.isFaceSturdy(region, besidePos, side.getOpposite())) {
                    bottom = 1.0f;
                } else if (wedgeBeside(snow, region, besidePos, beside, edge, side)) {
                    continue;
                }
            }
            float[] start = edge.start();
            float[] end = edge.end();
            if (Math.max(start[1], end[1]) <= bottom + FLAT) {
                continue;
            }
            float outX = (start[0] + end[0]) * 0.5f - middle[0];
            float outZ = (start[2] + end[2]) * 0.5f - middle[2];
            if (Math.min(start[1], end[1]) < bottom) {
                // The face passes the bottom's height along this edge: only the part above it shows.
                float fraction = (bottom - start[1]) / (end[1] - start[1]);
                float[] crossing = new float[3];
                for (int axis = 0; axis < 3; axis++) {
                    crossing[axis] = start[axis] + (end[axis] - start[axis]) * fraction;
                }
                if (start[1] < bottom) {
                    start = crossing;
                } else {
                    end = crossing;
                }
            }
            railSide(emitter, sprite, start, end, bottom, start[1], bottom, end[1], outX, outZ);
        }
    }

    /**
     * Whether the block beside a slope's edge is a slope too, taking snow, whose wedge meets this one
     * along that edge, so neither draws the side between them.
     */
    private static boolean wedgeBeside(SnowState snow, BlockAndTintGetter region, BlockPos besidePos, BlockState beside,
                                       RailSnow.Edge edge, Direction side) {
        RailSnow.Decal other = RailSnow.of(beside);
        if (other == null || !other.sloped() || !other.meets(edge, side)) {
            return false;
        }
        Holder<Biome> biome = region.getBiomeFabric(besidePos);
        return biome != null && RailSnow.layers(snow, region, biome, besidePos, beside, false) > 0;
    }

    /** The top of a part of a rail's snow through four corners in blocks, turned to look up, with the block's own light. */
    private static void railTop(QuadEmitter emitter, TextureAtlasSprite sprite, float[][] corners) {
        boolean backwards = normal(corners)[1] < 0.0f;
        for (int vertex = 0; vertex < 4; vertex++) {
            float[] corner = corners[backwards ? 3 - vertex : vertex];
            emitter.pos(vertex, corner[0], corner[1], corner[2]).uv(vertex, u(sprite, corner[0]), v(sprite, corner[2]));
        }
        finish(emitter, Direction.UP, -1);
    }

    /**
     * An upright side of a rail's snow from {@code start} to {@code end} (points in blocks, their
     * heights aside), between the heights given at each end, turned to face {@code out}, with the
     * block's own light.
     */
    private static void railSide(QuadEmitter emitter, TextureAtlasSprite sprite, float[] start, float[] end, float startBottom,
                                 float startTop, float endBottom, float endTop, float outX, float outZ) {
        float alongX = end[0] - start[0];
        float alongZ = end[2] - start[2];
        // Read top, bottom, bottom, top from start to end, the corners face (-alongZ, alongX): the
        // left of the way along. Facing the other way, they are read from end to start.
        if (alongX * outZ - alongZ * outX < 0.0f) {
            railSide(emitter, sprite, end, start, endBottom, endTop, startBottom, startTop, outX, outZ);
            return;
        }
        float length = (float) Math.hypot(alongX, alongZ);
        float highest = Math.max(startTop, endTop);
        emitter.pos(0, start[0], startTop, start[2]).uv(0, u(sprite, 0.0f), v(sprite, highest - startTop));
        emitter.pos(1, start[0], startBottom, start[2]).uv(1, u(sprite, 0.0f), v(sprite, highest - startBottom));
        emitter.pos(2, end[0], endBottom, end[2]).uv(2, u(sprite, length), v(sprite, highest - endBottom));
        emitter.pos(3, end[0], endTop, end[2]).uv(3, u(sprite, length), v(sprite, highest - endTop));
        finish(emitter, Direction.getApproximateNearest(-alongZ, 0.0f, alongX), -1);
    }

    /** A quad's normal from its first three corners, as the game turns its faces (not made unit). */
    private static float[] normal(float[][] corners) {
        float abX = corners[1][0] - corners[0][0];
        float abY = corners[1][1] - corners[0][1];
        float abZ = corners[1][2] - corners[0][2];
        float acX = corners[2][0] - corners[0][0];
        float acY = corners[2][1] - corners[0][1];
        float acZ = corners[2][2] - corners[0][2];
        return new float[] {abY * acZ - abZ * acY, abZ * acX - abX * acZ, abX * acY - abY * acX};
    }

    /**
     * The ground's snow under a block hung over open air ({@link FakeSnow#hungOver}), lying on the
     * ground at the foot of the air below the block, round whatever hangs over it, with its rims and,
     * with the overlay on, its drips down the ground's open sides, as on a ledge. Drawn with the hung
     * block's mesh, moved down to the ground's space; its quads take that space's light, not the
     * hung block's, and no ambient occlusion from it.
     */
    private static void hungGround(SnowState snow, QuadEmitter emitter, BlockAndTintGetter region, Holder<Biome> biome,
                                   BlockPos pos, BlockPos space) {
        BlockPos groundPos = space.below();
        long[] open = FakeSnow.openTop(region, groundPos, region.getBlockState(groundPos));
        if (open == null) {
            return;
        }
        int layers = FakeSnow.meetNeighbours(FakeSnow.layers(snow, region, biome, pos, space, true), region, space);
        if (layers <= 0) {
            return;
        }
        float drop = space.getY() - pos.getY();
        int light = light(region, space);
        emitter.pushTransform(quad -> {
            for (int vertex = 0; vertex < 4; vertex++) {
                quad.pos(vertex, quad.x(vertex), quad.y(vertex) + drop, quad.z(vertex));
                if (quad.lightmap(vertex) == 0) {
                    quad.lightmap(vertex, light);
                }
            }
            quad.ambientOcclusion(TriState.FALSE);
            return true;
        });
        try {
            ledgeSnow(snow, emitter, region, space, LedgeShape.EMPTY, open, layers);
        } finally {
            emitter.popTransform();
        }
    }

    /**
     * The game's own snow layer of that depth, emitted from its model: its model is wrapped too, so
     * the overlay weeps from it as from a real snow layer.
     */
    private static void snowLayer(QuadEmitter emitter, BlockAndTintGetter region, BlockPos pos, int layers,
                                  RandomSource random, Predicate<Direction> cullTest) {
        BlockState snowState = Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers);
        BlockStateModel model = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(snowState);
        model.emitQuads(emitter, region, pos, snowState, random, cullTest);
    }

    /**
     * Snow on each upward surface of the shape, {@code layers} eighths of a block deep, with its sides,
     * and with {@code drips} the overlay down the shape's own faces.
     */
    private static void tops(SnowState snow, QuadEmitter emitter, BlockAndTintGetter region, BlockPos pos,
                             SnowSurfaces surfaces, int layers, boolean drips) {
        TextureAtlasSprite sprite = snow.sprite();
        int depth = layers * 2;
        int aboveLight = light(region, pos.above());
        for (SnowSurfaces.Top top : surfaces.tops()) {
            int base = top.top();
            int roof = base + depth;
            boolean outside = roof > SnowSurfaces.GRID;
            int topLight = outside ? aboveLight : -1;
            topQuad(emitter, sprite, top.minX(), top.minZ(), top.maxX(), top.maxZ(), roof, topLight);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                edge(snow, emitter, region, pos, surfaces, top, side, base, roof, topLight, drips);
            }
        }
    }

    /**
     * Snow on the ledge round the block's foot ({@code ring}, sixteenths of the top of the block under
     * it), from the bottom of the block's own space up, {@code layers} eighths of a block deep and no
     * higher than any part of the block over it: a ring round the foot that never passes through it.
     * Its rims are drawn wherever the ring ends, including against the foot, where they face into the
     * block and never show. With the overlay on, it weeps down the block below where the ring reaches
     * that block's edge, as from a snow layer lying on it.
     */
    private static void ledgeSnow(SnowState snow, QuadEmitter emitter, BlockAndTintGetter region, BlockPos pos,
                                  LedgeShape shape, long[] ring, int layers) {
        SnowSurfaces surfaces = SnowSurfaces.ofHeights(shape.snowHeights(ring, layers * 2));
        for (SnowSurfaces.Top top : surfaces.tops()) {
            topQuad(emitter, snow.sprite(), top.minX(), top.minZ(), top.maxX(), top.maxZ(), top.top(), -1);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                edge(snow, emitter, region, pos, surfaces, top, side, 0, top.top(), -1, false);
            }
        }
        if (snow.drips()) {
            ledgeDrips(snow, emitter, region, pos, surfaces);
        }
    }

    /**
     * Drips under a ledge's snow down the four sides of the block below, as {@link #dripsBelow}, but
     * only along the runs of the edge the ring reaches, each as deep as its snow.
     */
    private static void ledgeDrips(SnowState snow, QuadEmitter emitter, BlockAndTintGetter region, BlockPos pos,
                                   SnowSurfaces surfaces) {
        BlockPos below = pos.below();
        BlockState ground = region.getBlockState(below);
        if (!SnowHosts.takesDrips(ground)) {
            return;
        }
        BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (!ground.isFaceSturdy(region, below, side) || closedBeside(region, pos, side)) {
                continue;
            }
            BlockState next = region.getBlockState(beside.setWithOffset(below, side));
            if (next.isSolidRender() || next.isFaceSturdy(region, beside, side.getOpposite())) {
                continue;
            }
            int plane = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? SnowSurfaces.GRID : 0;
            int row = plane == 0 ? 0 : SnowSurfaces.GRID - 1;
            int light = light(region, beside);
            int start = 0;
            while (start < SnowSurfaces.GRID) {
                int depth = edgeHeight(surfaces, side, row, start);
                int end = start + 1;
                while (end < SnowSurfaces.GRID && edgeHeight(surfaces, side, row, end) == depth) {
                    end++;
                }
                if (depth > 0) {
                    SnowDrips.along(emitter, snow.sprite(), side, plane, start, end, 0, -SnowSurfaces.GRID, depth,
                        pos.getX(), pos.getY(), pos.getZ(), light);
                }
                start = end;
            }
        }
    }

    /** The snow's height on the row of sixteenths along one side of the block, at one sixteenth along it. */
    private static int edgeHeight(SnowSurfaces surfaces, Direction side, int row, int along) {
        return side.getAxis() == Direction.Axis.Z ? surfaces.heightAt(along, row) : surfaces.heightAt(row, along);
    }

    /**
     * One side of a surface's snow: its rim, from the surface (or the shape beside, if higher) up to
     * the snow's top, run by run of equal neighbour height; and under it, with the overlay on, drips
     * down the shape's own face where the shape steps down beside the surface.
     */
    private static void edge(SnowState snow, QuadEmitter emitter, BlockAndTintGetter region, BlockPos pos,
                             SnowSurfaces surfaces, SnowSurfaces.Top top, Direction side, int base, int roof, int topLight,
                             boolean drips) {
        boolean alongX = side.getAxis() == Direction.Axis.Z;
        int from = alongX ? top.minX() : top.minZ();
        int to = alongX ? top.maxX() : top.maxZ();
        int plane = switch (side) {
            case NORTH -> top.minZ();
            case SOUTH -> top.maxZ();
            case WEST -> top.minX();
            default -> top.maxX();
        };
        boolean atBlockSide = plane == 0 || plane == SnowSurfaces.GRID;
        if (atBlockSide && region.getBlockState(pos.relative(side)).isSolidRender()) {
            return;
        }
        boolean weeps = drips && !(atBlockSide && closedBeside(region, pos, side));
        int outsideLight = atBlockSide ? light(region, pos.relative(side)) : -1;
        int start = from;
        while (start < to) {
            int beside = besideHeight(surfaces, side, plane, start);
            int end = start + 1;
            while (end < to && besideHeight(surfaces, side, plane, end) == beside) {
                end++;
            }
            if (beside < roof) {
                int light = roof > SnowSurfaces.GRID ? topLight : outsideLight;
                sideQuad(emitter, snow.sprite(), side, plane, start, end, Math.max(base, beside), roof, light, roof - base);
            }
            if (weeps && beside < base) {
                SnowDrips.along(emitter, snow.sprite(), side, plane, start, end, base, beside, roof - base,
                    pos.getX(), pos.getY(), pos.getZ(), atBlockSide ? outsideLight : -1);
            }
            start = end;
        }
    }

    /** The shape's height just outside an edge, at one sixteenth along it. */
    private static int besideHeight(SnowSurfaces surfaces, Direction side, int plane, int along) {
        return switch (side) {
            case NORTH -> surfaces.heightAt(along, plane - 1);
            case SOUTH -> surfaces.heightAt(along, plane);
            case WEST -> surfaces.heightAt(plane - 1, along);
            default -> surfaces.heightAt(plane, along);
        };
    }

    /**
     * Drips under a snow layer of {@code layers} at {@code pos}: down the four sides of the block it
     * lies on, where that block's face shows to open air, unless that block keeps its own look for snow
     * ({@link SnowHosts#takesDrips}).
     */
    static void dripsBelow(SnowState snow, QuadEmitter emitter, BlockAndTintGetter region, BlockPos pos, int layers) {
        BlockPos below = pos.below();
        BlockState ground = region.getBlockState(below);
        if (!SnowHosts.takesDrips(ground)) {
            return;
        }
        BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (!ground.isFaceSturdy(region, below, side) || closedBeside(region, pos, side)) {
                continue;
            }
            BlockState next = region.getBlockState(beside.setWithOffset(below, side));
            if (next.isSolidRender() || next.isFaceSturdy(region, beside, side.getOpposite())) {
                continue;
            }
            int plane = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? SnowSurfaces.GRID : 0;
            SnowDrips.along(emitter, snow.sprite(), side, plane, 0, SnowSurfaces.GRID, 0, -SnowSurfaces.GRID, layers * 2,
                pos.getX(), pos.getY(), pos.getZ(), light(region, beside));
        }
    }

    /**
     * Whether the block beside the snow at {@code pos} closes its edge on that side (snow137, the
     * owner: "the "inner" side of blocks should not get the snow overlay"): a block standing at the
     * snow's own height with a whole face toward it, as where a higher block of a stepped wall juts
     * out over the one below. The snow there lies in an inside corner against that block rather than
     * on an edge, so nothing weeps from it down the face under the higher block. Outer edges, with
     * open air beside the snow, keep the overlay.
     */
    static boolean closedBeside(BlockGetter region, BlockPos pos, Direction side) {
        BlockPos besidePos = pos.relative(side);
        BlockState beside = region.getBlockState(besidePos);
        return beside.isSolidRender() || beside.isFaceSturdy(region, besidePos, side.getOpposite());
    }

    /** The light in a space, packed as a lightmap coordinate. */
    private static int light(BlockAndTintGetter region, BlockPos pos) {
        return LightCoordsUtil.pack(region.getBrightness(LightLayer.BLOCK, pos), region.getBrightness(LightLayer.SKY, pos));
    }

    /**
     * The top of a surface's snow, in sixteenths. {@code light} is the least light it takes (the light
     * of the space it is really in, for snow above the block's own space), or -1 to take the block's.
     */
    private static void topQuad(QuadEmitter emitter, TextureAtlasSprite sprite, int minX, int minZ, int maxX, int maxZ,
                                int y, int light) {
        float x0 = minX * SIXTEENTH;
        float x1 = maxX * SIXTEENTH;
        float z0 = minZ * SIXTEENTH;
        float z1 = maxZ * SIXTEENTH;
        float height = y * SIXTEENTH;
        emitter.pos(0, x0, height, z0).uv(0, u(sprite, x0), v(sprite, z0));
        emitter.pos(1, x0, height, z1).uv(1, u(sprite, x0), v(sprite, z1));
        emitter.pos(2, x1, height, z1).uv(2, u(sprite, x1), v(sprite, z1));
        emitter.pos(3, x1, height, z0).uv(3, u(sprite, x1), v(sprite, z0));
        finish(emitter, Direction.UP, light);
    }

    /**
     * A side face, in sixteenths: on the plane {@code plane} across the side's axis, from
     * {@code from} to {@code to} along it, from {@code bottom} up to {@code top}. The texture's lowest
     * {@code textureRows} rows, as a snow layer's side shows them.
     */
    static void sideQuad(QuadEmitter emitter, TextureAtlasSprite sprite, Direction side, int plane, int from, int to,
                         int bottom, int top, int light, int textureRows) {
        sideQuad(emitter, sprite, side, plane * SIXTEENTH, from * SIXTEENTH, to * SIXTEENTH, bottom * SIXTEENTH,
            top * SIXTEENTH, 1.0f - textureRows * SIXTEENTH, 1.0f, light, false);
    }

    /**
     * A side face in blocks, facing {@code side}, with the texture's rows from {@code vTop} (at the
     * top edge) to {@code vBottom}.
     */
    static void sideQuad(QuadEmitter emitter, TextureAtlasSprite sprite, Direction side, float plane, float from, float to,
                         float bottom, float top, float vTop, float vBottom, int light, boolean lifted) {
        float offset = lifted ? (side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? DRIP_LIFT : -DRIP_LIFT) : 0.0f;
        float at = plane + offset;
        float u0 = u(sprite, from);
        float u1 = u(sprite, to);
        float vt = sprite.getV0() + (sprite.getV1() - sprite.getV0()) * vTop;
        float vb = sprite.getV0() + (sprite.getV1() - sprite.getV0()) * vBottom;
        switch (side) {
            case NORTH -> {
                emitter.pos(0, to, top, at).uv(0, u1, vt);
                emitter.pos(1, to, bottom, at).uv(1, u1, vb);
                emitter.pos(2, from, bottom, at).uv(2, u0, vb);
                emitter.pos(3, from, top, at).uv(3, u0, vt);
            }
            case SOUTH -> {
                emitter.pos(0, from, top, at).uv(0, u0, vt);
                emitter.pos(1, from, bottom, at).uv(1, u0, vb);
                emitter.pos(2, to, bottom, at).uv(2, u1, vb);
                emitter.pos(3, to, top, at).uv(3, u1, vt);
            }
            case WEST -> {
                emitter.pos(0, at, top, from).uv(0, u0, vt);
                emitter.pos(1, at, bottom, from).uv(1, u0, vb);
                emitter.pos(2, at, bottom, to).uv(2, u1, vb);
                emitter.pos(3, at, top, to).uv(3, u1, vt);
            }
            default -> {
                emitter.pos(0, at, top, to).uv(0, u1, vt);
                emitter.pos(1, at, bottom, to).uv(1, u1, vb);
                emitter.pos(2, at, bottom, from).uv(2, u0, vb);
                emitter.pos(3, at, top, from).uv(3, u0, vt);
            }
        }
        finish(emitter, side, light);
    }

    /**
     * Ends a quad: white, untinted, solid. A quad given a light of its own lies outside the block's
     * space, where the block's ambient occlusion would darken it wrongly, so it takes none.
     */
    private static void finish(QuadEmitter emitter, Direction face, int light) {
        for (int vertex = 0; vertex < 4; vertex++) {
            emitter.color(vertex, WHITE);
            if (light >= 0) {
                emitter.lightmap(vertex, light);
            }
        }
        emitter.nominalFace(face);
        emitter.cullFace(null);
        emitter.tintIndex(-1);
        emitter.chunkLayer(ChunkSectionLayer.SOLID);
        emitter.ambientOcclusion(light >= 0 ? TriState.FALSE : TriState.DEFAULT);
        emitter.emit();
    }

    private static float u(TextureAtlasSprite sprite, float along) {
        return sprite.getU0() + (sprite.getU1() - sprite.getU0()) * Math.clamp(along, 0.0f, 1.0f);
    }

    private static float v(TextureAtlasSprite sprite, float along) {
        return sprite.getV0() + (sprite.getV1() - sprite.getV0()) * Math.clamp(along, 0.0f, 1.0f);
    }
}
