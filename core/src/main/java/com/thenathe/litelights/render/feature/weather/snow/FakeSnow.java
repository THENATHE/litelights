package com.thenathe.litelights.render.feature.weather.snow;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import org.jspecify.annotations.Nullable;

/**
 * How many layers of fake snow a block gets: the rule both the chunk meshes ({@link SnowGeometry})
 * and the water stream's column map (the snowy grass and the fanning) ask, so the two always agree.
 *
 * <p>A spot takes the season's snow where the snow would reach it (straight under the sky: full sky
 * light, as vanilla's snow lies on the highest block rain stops on) and the season makes it cold
 * enough there. How many layers is the layer rule ({@link SnowLayerRule}) on its area's shares at
 * the column's point, so the fake snow builds a second and third layer, and thaws, with the real
 * snow around it, by the same shares and the same 90 % rule. Where the season has no snow on that
 * area's open ground at all, yet real snow lies on two or more sides (snow that lies whatever the
 * season, or a world's own generated snow), the spot follows its shallowest neighbour instead.
 *
 * <p><b>Only the top of a column</b> (far-snow-115, the owner): fake snow goes only where snow would
 * really settle, on the highest block of its column that stops snow (as the game's weather counts
 * it: a block that blocks movement, or a fluid) with nothing over it, so in a stack of fences, walls,
 * panes, slabs or stairs only the top one is snowed ({@link #topOfColumn}). Snow at a block's base
 * lies on the ground under it, so it needs a full top there, and snow falls past the thin blocks
 * of a stack to reach it ({@link #groundOpen}, visual-snow-117). Where a block in a stack is
 * narrower than the one under it, the lower block's top shows round its foot and snow lies on that
 * ledge ({@link #onLedge}, SnowLedges, snowledge133); posts of one size stacked show none between them.
 * A block hung higher over a top keeps the snow off only what it covers ({@link #openTop},
 * snowfix135), so a slab under a chain or iron bars is snowed round them.
 */
public final class FakeSnow {
    static final int FULL_SKY = 15;
    /**
     * How many blocks over a spot are looked through for something that stops the snow. A chunk
     * mesh's region reaches at least this far above any of its blocks; anything that blocks the sky's
     * light higher up already rules the spot out by its light.
     */
    static final int COLUMN_REACH = 15;

    /**
     * How far below a hung block the ground may lie for that block to lay the ground's snow
     * ({@link #hungOver}): a sign or a fence beam at head height. The snow is drawn with the hung
     * block's mesh, so it stays close to it.
     */
    static final int HUNG_REACH = 4;

    private FakeSnow() {
    }

    /**
     * Layers of the season's snow at {@code pos} where it would reach {@code openTo} (the space whose
     * sky light says whether the sky is straight above), or 0.
     *
     * @param biome  the biome at {@code pos}, as the caller has it (a mesh's region, or the level)
     * @param record whether a chunk mesh is being built, so the section notes the column's point
     */
    public static int layers(SnowState snow, BlockAndLightGetter world, Holder<Biome> biome, BlockPos pos, BlockPos openTo,
                             boolean record) {
        ClientLevel level = snow.level();
        if (level == null) {
            return 0;
        }
        boolean open = world.getBrightness(LightLayer.SKY, openTo) >= FULL_SKY;
        boolean cold = open && snow.climate().coldEnough(level, biome, pos);
        int area = snow.areaFor(snow.climate().area(level, biome));
        double point = SnowLayerRule.point(pos.getX(), pos.getZ());
        if (record) {
            // Every host's section is noted, so a change of season or of a roof finds it; only a spot
            // the season's snow can reach now counts its point, so a share passing a step builds
            // again only the sections where it can change what is drawn.
            SnowSections.note(pos, area, SnowLayerRule.bucket(point), cold);
        }
        if (!open) {
            return 0;
        }
        int layers = cold ? snow.shares().layersAt(area, point) : 0;
        if (layers == 0 && !snow.shares().seasonal(area)) {
            // Snow that lies whatever the season (a snowfield's own, under Almanac in summer) lies
            // here too, warm or not, when it lies on two sides or more.
            layers = RealSnow.shallowestOfTwoOrMoreBeside(world, pos);
        }
        return Math.min(layers, SnowLayerRule.MOST_LAYERS);
    }

    /**
     * Layers of fake snow at the base of a block that stands in its space (a plant, a fence), or 0.
     * Where real snow is already there (LambdaBetterGrass's included) none is drawn, so the two never
     * double; where LambdaBetterGrass draws none, the visual snow's own rule fills in, so the two
     * leave no gap between them.
     */
    public static int atBase(SnowState snow, BlockAndLightGetter world, Holder<Biome> biome, BlockPos pos, BlockState state,
                             boolean record) {
        if (!baseOpen(snow, world, pos, state)) {
            return 0;
        }
        return meetNeighbours(layers(snow, world, biome, pos, pos, record), world, pos);
    }

    /**
     * Whether fake snow may lie at a block's base: no real snow in its space yet, the snow reaching
     * the ground at its foot ({@link #groundOpen}), and a full top under it.
     */
    static boolean baseOpen(SnowState snow, BlockGetter world, BlockPos pos, BlockState state) {
        if (RealSnow.layersAt(world, pos, state, snow.betterSnow()) > 0) {
            return false;
        }
        return groundOpen(world, pos, state) && world.getBlockState(pos.below()).isFaceSturdy(world, pos.below(), Direction.UP);
    }

    /**
     * Snow at a block's base rises to the snow around it (visual-snow-120): with real snow on two
     * sides or more, at least as deep as the shallowest of them, so a tuft of grass in a snowfield
     * stands in the field's snow, not in a dip, however the season's share falls at its own point.
     * Only where the sky is open over it, as all of the season's snow.
     */
    static int meetNeighbours(int layers, BlockAndLightGetter world, BlockPos pos) {
        if (world.getBrightness(LightLayer.SKY, pos) < FULL_SKY) {
            return layers;
        }
        return Math.min(Math.max(layers, RealSnow.shallowestOfTwoOrMoreBeside(world, pos)), SnowLayerRule.MOST_LAYERS);
    }

    /**
     * Whether nothing over a block stops the snow falling onto it: in the {@link #COLUMN_REACH}
     * blocks above, no block the game's weather heightmap counts (its blocks-motion tag, or a solid
     * block while the tags aren't bound) and no fluid, the upper half of the block itself (a door, a
     * tall plant) aside.
     */
    static boolean topOfColumn(BlockGetter world, BlockPos pos, BlockState state) {
        return nothingStops(world, pos, state, false);
    }

    /**
     * Whether snow reaches the ground at a thin block's foot (visual-snow-117, the owner): as
     * {@link #topOfColumn}, but snow falls past thin blocks standing over it (fences, walls, panes,
     * bars, gates, doors, lanterns, plants: the blocks that take snow at their base), so the ground
     * at the foot of a stack of posts is snowed like the ground beside it, while only the stack's top
     * takes snow on its own surfaces. A block that covers the column (stone, a slab) still keeps it off.
     */
    static boolean groundOpen(BlockGetter world, BlockPos pos, BlockState state) {
        return nothingStops(world, pos, state, true);
    }

    private static boolean nothingStops(BlockGetter world, BlockPos pos, BlockState state, boolean pastThinBlocks) {
        BlockPos.MutableBlockPos above = pos.mutable();
        for (int step = 1; step <= COLUMN_REACH; step++) {
            above.move(Direction.UP);
            BlockState over = world.getBlockState(above);
            if (step == 1 && over.is(state.getBlock())
                && over.getValueOrElse(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER) == DoubleBlockHalf.UPPER) {
                continue;
            }
            if (pastThinBlocks && SnowHosts.cached(over).base()) {
                continue;
            }
            if (stopsSnow(over)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Whether a block stops falling snow, as the game's weather heightmap counts it: its blocks-motion
     * tag, or a solid block while the tags aren't bound, or a fluid. Only while they aren't (snow137):
     * standing and wall signs count as solid, yet the game leaves them out of the tag and lets the
     * snow fall past them, so asking both made a sign shelter like a full block.
     */
    static boolean stopsSnow(BlockState state) {
        if (!state.getFluidState().isEmpty()) {
            return true;
        }
        return tagsBound() ? state.is(BlockTags.BLOCKS_MOTION_IN_HEIGHTMAP) : state.isSolid();
    }

    /** Whether the block tags are bound yet: stone always stops the snow once they are. */
    private static boolean tagsBound() {
        return Blocks.STONE.defaultBlockState().is(BlockTags.BLOCKS_MOTION_IN_HEIGHTMAP);
    }

    /**
     * The empty space over the ground under a block hung over open air, or null (snow137, the owner:
     * signs should "not be treated as a full block for the purposes of the snow underneath"). A hung
     * block that stops the snow (a hanging sign, the fence beam it hangs from, a chain or bars) leaves
     * the column under it with no real snow, as the game's weather lays none below the highest block
     * that stops it. The lowest such block lays the ground's snow itself, so the ground is snowed
     * round what hangs over it ({@link #openTop}) like the ground beside it. Only over a full top
     * real snow would lie on, with nothing but air between, up to {@link #HUNG_REACH} blocks down; a
     * slab or a stair under it takes its own snow on top as before.
     */
    static @Nullable BlockPos hungOver(BlockGetter world, BlockPos pos, BlockState state) {
        if (!stopsSnow(state) || !state.getFluidState().isEmpty()) {
            return null;
        }
        BlockPos.MutableBlockPos space = pos.mutable().move(Direction.DOWN);
        if (!world.getBlockState(space).isAir()) {
            return null;
        }
        for (int step = 1; step < HUNG_REACH && world.getBlockState(space.below()).isAir(); step++) {
            space.move(Direction.DOWN);
        }
        BlockPos groundPos = space.below();
        BlockState ground = world.getBlockState(groundPos);
        if (ground.isAir() || !stopsSnow(ground) || !ground.getFluidState().isEmpty()
            || !ground.isFaceSturdy(world, groundPos, Direction.UP) || ground.is(Blocks.SNOW_BLOCK) || ground.is(BlockTags.SNOW)
            || ground.is(BlockTags.CANNOT_SUPPORT_SNOW_LAYER)) {
            return null;
        }
        SnowHosts.Host host = SnowHosts.cached(ground);
        if (host.realSnow() || !host.tops().isEmpty()) {
            return null;
        }
        return space.immutable();
    }

    /**
     * Layers of fake snow on the ledge round a block's foot ({@link SnowLedges#exposed}), or 0: the
     * season's snow where the sky is open over the block, in the block's own space.
     */
    public static int onLedge(SnowState snow, BlockAndLightGetter world, Holder<Biome> biome, BlockPos pos, boolean record) {
        return layers(snow, world, biome, pos, pos, record);
    }

    /** Layers of fake snow on the upward surfaces of a block real snow can't lie on, or 0. */
    public static int onTop(SnowState snow, BlockAndLightGetter world, Holder<Biome> biome, BlockPos pos, boolean record) {
        return openSurfaces(world, pos, world.getBlockState(pos)) == null ? 0 : onOpenTop(snow, world, biome, pos, record);
    }

    /**
     * The part of a block's upward surfaces (SnowHosts) the falling snow reaches ({@link #openTop}),
     * or null for none.
     */
    static @Nullable SnowSurfaces openSurfaces(BlockGetter world, BlockPos pos, BlockState state) {
        SnowSurfaces tops = SnowHosts.cached(state).tops();
        long[] open = tops.isEmpty() ? null : openTop(world, pos, state);
        if (open == null) {
            return null;
        }
        SnowSurfaces reached = tops.within(open);
        return reached.isEmpty() ? null : reached;
    }

    /**
     * {@link #onTop} for a block whose top {@link #openSurfaces} has already found open: layers of
     * fake snow on it, or 0 where the space over it is filled.
     */
    static int onOpenTop(SnowState snow, BlockAndLightGetter world, Holder<Biome> biome, BlockPos pos, boolean record) {
        BlockPos above = pos.above();
        BlockState over = world.getBlockState(above);
        if (!over.getFluidState().isEmpty() || RealSnow.vanillaLayers(over) > 0 || over.isSolidRender()) {
            return 0;
        }
        if (over.getBlock() instanceof CropBlock || over.getBlock() instanceof StemBlock) {
            // Farmland with something growing on it stays bare, as the crops take no snow either.
            return 0;
        }
        return layers(snow, world, biome, pos, above, record);
    }

    /**
     * The sixteenths of a block's top the falling snow reaches, or null for none (snowfix135, the
     * owner: spots "never getting covered when the rest of the chunk is covered"). As
     * {@link #topOfColumn}, except that a block higher up the column keeps the snow off only what
     * it covers seen from the sky (its {@link LedgeShape} cover, as for the ledges), so a slab under
     * a fence, iron bars or a chain hung two blocks up is snowed round what hangs over it, while a
     * roof, leaves or a full block over it still shelter it whole. A block resting right on its top
     * leaves it none, as before: where that block is narrower, its ledge draws the snow round its
     * foot (SnowLedges). One over a top that falls short of the block above (a chain on a bottom
     * slab) only hangs over it. All bits set where nothing over the block stops the snow.
     */
    static long @Nullable [] openTop(BlockGetter world, BlockPos pos, BlockState state) {
        long[] open = {-1L, -1L, -1L, -1L};
        BlockPos.MutableBlockPos above = pos.mutable();
        for (int step = 1; step <= COLUMN_REACH; step++) {
            above.move(Direction.UP);
            BlockState over = world.getBlockState(above);
            if (step == 1 && over.is(state.getBlock())
                && over.getValueOrElse(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER) == DoubleBlockHalf.UPPER) {
                continue;
            }
            if (!stopsSnow(over)) {
                continue;
            }
            LedgeShape shape = SnowLedges.of(over);
            if (!over.getFluidState().isEmpty() || (step == 1 && LedgeShape.restsOn(SnowLedges.of(state), shape)) || !shape.shelter(open)) {
                return null;
            }
        }
        return open;
    }
}
