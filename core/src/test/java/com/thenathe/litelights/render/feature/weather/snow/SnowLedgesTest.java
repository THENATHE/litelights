package com.thenathe.litelights.render.feature.weather.snow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WallSide;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Snow on ledges (SnowLedges, snowledge133): a block standing on a wider one leaves a ring of the
 * lower block's top showing, and snow lies on it; posts of one size stacked show none between them,
 * whatever their wood; a wider block on a narrower one adds nothing; an arm over the ledge covers it.
 * Shapes are read from the game's own model files, as the bake reads them from the baked models.
 */
class SnowLedgesTest {
    private static BlockState lightningRod;
    private static BlockState fenceNorth;
    private static BlockState wallNorth;
    private static BlockState wallRun;
    private static BlockState wallRunEnd;
    private static BlockState wallCorner;
    private static BlockState fenceRun;
    private static BlockState fenceRunEnd;
    private static BlockState fenceCorner;

    private final Map<BlockPos, BlockState> blocks = new HashMap<>();
    private final BlockGetter world = (BlockGetter) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {BlockGetter.class},
        (proxy, method, args) -> switch (method.getName()) {
            case "getBlockState" -> blocks.getOrDefault((BlockPos) args[0], Blocks.AIR.defaultBlockState());
            case "getFluidState" -> blocks.getOrDefault((BlockPos) args[0], Blocks.AIR.defaultBlockState()).getFluidState();
            case "getBlockEntity" -> null;
            case "getHeight" -> 384;
            case "getMinY" -> -64;
            default -> method.isDefault() ? InvocationHandler.invokeDefault(proxy, method, args) : null;
        });

    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        lightningRod = Blocks.LIGHTNING_ROD.weathering().unaffected().defaultBlockState();
        fenceNorth = Blocks.OAK_FENCE.defaultBlockState().setValue(FenceBlock.NORTH, true);
        wallNorth = Blocks.COBBLESTONE_WALL.defaultBlockState().setValue(WallBlock.NORTH, WallSide.LOW);
        LedgeShape fencePost = ModelShapes.of("fence_post");
        for (BlockState fence : new BlockState[] {Blocks.OAK_FENCE.defaultBlockState(), Blocks.SPRUCE_FENCE.defaultBlockState(),
            Blocks.BIRCH_FENCE.defaultBlockState(), Blocks.DARK_OAK_FENCE.defaultBlockState(), Blocks.CRIMSON_FENCE.defaultBlockState()}) {
            SnowLedges.remember(fence, fencePost);
        }
        SnowLedges.remember(fenceNorth, ModelShapes.of("fence_post", "fence_side"));
        SnowLedges.remember(Blocks.COBBLESTONE_WALL.defaultBlockState(), ModelShapes.of("template_wall_post"));
        SnowLedges.remember(wallNorth, ModelShapes.of("template_wall_post", "template_wall_side"));
        SnowLedges.remember(lightningRod, ModelShapes.of("template_lightning_rod"));
        // A run of walls along x with fences on it, as the game shapes them: the fences' rails make
        // the walls' arms tall, and a straight wall with two tall arms drops its post.
        BlockState wall = Blocks.COBBLESTONE_WALL.defaultBlockState();
        wallRun = wall.setValue(WallBlock.UP, false).setValue(WallBlock.EAST, WallSide.TALL).setValue(WallBlock.WEST, WallSide.TALL);
        wallRunEnd = wall.setValue(WallBlock.EAST, WallSide.TALL);
        wallCorner = wall.setValue(WallBlock.WEST, WallSide.TALL).setValue(WallBlock.SOUTH, WallSide.TALL);
        SnowLedges.remember(wallRun, ModelShapes.of("template_wall_side_tall@90", "template_wall_side_tall@270"));
        SnowLedges.remember(wallRunEnd, ModelShapes.of("template_wall_post", "template_wall_side_tall@90"));
        SnowLedges.remember(wallCorner, ModelShapes.of("template_wall_post", "template_wall_side_tall@270", "template_wall_side_tall@180"));
        BlockState fence = Blocks.OAK_FENCE.defaultBlockState();
        fenceRun = fence.setValue(FenceBlock.EAST, true).setValue(FenceBlock.WEST, true);
        fenceRunEnd = fence.setValue(FenceBlock.EAST, true);
        fenceCorner = fence.setValue(FenceBlock.WEST, true).setValue(FenceBlock.SOUTH, true);
        SnowLedges.remember(fenceRun, ModelShapes.of("fence_post", "fence_side@90", "fence_side@270"));
        SnowLedges.remember(fenceRunEnd, ModelShapes.of("fence_post", "fence_side@90"));
        SnowLedges.remember(fenceCorner, ModelShapes.of("fence_post", "fence_side@270", "fence_side@180"));
        SnowLedges.remember(Blocks.IRON_BARS.defaultBlockState(), ModelShapes.of("template_bars_post_ends", "template_bars_post"));
        SnowLedges.remember(Blocks.END_ROD.defaultBlockState(), ModelShapes.of("end_rod"));
        SnowLedges.remember(Blocks.CANDLE.defaultBlockState(), ModelShapes.of("template_candle"));
    }

    private BlockPos put(int y, BlockState state) {
        BlockPos pos = new BlockPos(0, y, 0);
        blocks.put(pos, state);
        return pos;
    }

    private long[] ledge(int y) {
        BlockPos pos = new BlockPos(0, y, 0);
        return SnowLedges.exposed(world, pos, world.getBlockState(pos));
    }

    private static boolean snowed(long[] ledge, int x, int z) {
        return LedgeShape.has(ledge, z * LedgeShape.GRID + x);
    }

    @Test
    void theOwnersTowerShowsSnowAtEveryStep() {
        put(1, Blocks.STONE.defaultBlockState());
        put(2, Blocks.COBBLESTONE_WALL.defaultBlockState());
        put(3, Blocks.OAK_FENCE.defaultBlockState());
        put(4, lightningRod);
        put(5, Blocks.IRON_BARS.defaultBlockState());

        long[] aroundTheWall = ledge(2);
        assertNotNull(aroundTheWall, "the block round the wall");
        assertTrue(snowed(aroundTheWall, 1, 1));
        assertFalse(snowed(aroundTheWall, 4, 4), "not under the wall's post");

        long[] aroundTheFence = ledge(3);
        assertNotNull(aroundTheFence, "the wall's top round the fence post");
        assertTrue(snowed(aroundTheFence, 4, 4));
        assertTrue(snowed(aroundTheFence, 11, 8));
        assertFalse(snowed(aroundTheFence, 6, 6), "not under the post");
        assertFalse(snowed(aroundTheFence, 2, 2), "not past the wall's top");

        long[] aroundTheRod = ledge(4);
        assertNotNull(aroundTheRod, "the post's top round the rod's stem, drawn narrower than its outline");
        assertTrue(snowed(aroundTheRod, 6, 6));
        assertFalse(snowed(aroundTheRod, 7, 7), "not under the stem");
        assertEquals(12, SnowLedges.of(lightningRod).snowHeights(aroundTheRod, 16)[6 * 16 + 6],
            "deep snow is held under the rod's head");

        long[] aroundTheBars = ledge(5);
        assertNotNull(aroundTheBars, "the rod's head round the bars");
        assertTrue(snowed(aroundTheBars, 9, 6));
        assertFalse(snowed(aroundTheBars, 8, 8), "not under the bars");

        assertTrue(FakeSnow.topOfColumn(world, new BlockPos(0, 5, 0), world.getBlockState(new BlockPos(0, 5, 0))),
            "and the bars on top take the top's snow, as before");
    }

    @Test
    void postsOfOneSizeShowNoneBetweenThemWhateverTheWood() {
        put(10, Blocks.STONE.defaultBlockState());
        put(11, Blocks.OAK_FENCE.defaultBlockState());
        put(12, Blocks.SPRUCE_FENCE.defaultBlockState());
        put(13, Blocks.BIRCH_FENCE.defaultBlockState());
        put(14, Blocks.DARK_OAK_FENCE.defaultBlockState());
        put(15, Blocks.CRIMSON_FENCE.defaultBlockState());
        for (int y = 12; y <= 15; y++) {
            assertNull(ledge(y), "no ledge under the post at " + y);
        }
        assertNotNull(ledge(11), "the ground at the stack's foot (drawn as the base snow, which comes first)");
    }

    @Test
    void aWiderBlockOnANarrowerOneAddsNothing() {
        put(20, Blocks.OAK_FENCE.defaultBlockState());
        put(21, Blocks.COBBLESTONE_WALL.defaultBlockState());
        assertNull(ledge(21), "a wall on a fence post");
        put(30, Blocks.COBBLESTONE_WALL.defaultBlockState());
        put(31, Blocks.STONE.defaultBlockState());
        assertNull(ledge(31), "a block on a wall");
        put(40, Blocks.OAK_FENCE.defaultBlockState());
        put(41, Blocks.LANTERN.defaultBlockState());
        assertNull(ledge(41), "a lantern on a fence post");
        put(50, Blocks.OAK_FENCE.defaultBlockState());
        put(51, Blocks.END_ROD.defaultBlockState());
        assertNull(ledge(51), "an end rod's foot is as wide as the post");
    }

    @Test
    void anArmOverTheLedgeCoversIt() {
        put(60, Blocks.STONE.defaultBlockState());
        put(61, fenceNorth);
        long[] aroundTheFence = ledge(61);
        assertNotNull(aroundTheFence);
        assertTrue(snowed(aroundTheFence, 2, 2));
        assertFalse(snowed(aroundTheFence, 8, 2), "under the rails running north");
        assertTrue(snowed(aroundTheFence, 8, 12), "beside the post where no arm runs");

        put(70, Blocks.STONE.defaultBlockState());
        put(71, wallNorth);
        long[] aroundTheWall = ledge(71);
        assertNotNull(aroundTheWall);
        assertFalse(snowed(aroundTheWall, 6, 1), "under the wall's arm");
        assertTrue(snowed(aroundTheWall, 2, 1));

        put(80, fenceNorth);
        put(81, fenceNorth);
        assertNull(ledge(81), "posts with the same arms show none between them");
    }

    @Test
    void aWallsTopShowsBesideTheFencesOnIt() {
        put(140, Blocks.STONE_BRICKS.defaultBlockState());
        put(141, wallRun);
        put(142, fenceRun);
        long[] alongTheRun = ledge(142);
        assertNotNull(alongTheRun, "the wall's top beside a fence in a straight run");
        for (int z : new int[] {5, 6, 9, 10}) {
            assertTrue(snowed(alongTheRun, 2, z), "beside the rails, z " + z);
        }
        assertTrue(snowed(alongTheRun, 8, 5), "beside the post");
        assertTrue(snowed(alongTheRun, 8, 10));
        assertFalse(snowed(alongTheRun, 2, 7), "not under the rails");
        assertFalse(snowed(alongTheRun, 8, 8), "not under the post");
        assertFalse(snowed(alongTheRun, 2, 3), "not past the wall's top");

        put(150, Blocks.STONE_BRICKS.defaultBlockState());
        put(151, wallRunEnd);
        put(152, fenceRunEnd);
        long[] atTheEnd = ledge(152);
        assertNotNull(atTheEnd, "the end of the run");
        assertTrue(snowed(atTheEnd, 4, 8), "on the wall's post, beside the fence's");
        assertTrue(snowed(atTheEnd, 13, 5), "and along its arm");

        put(160, Blocks.STONE_BRICKS.defaultBlockState());
        put(161, wallCorner);
        put(162, fenceCorner);
        long[] atTheCorner = ledge(162);
        assertNotNull(atTheCorner, "a corner");
        assertTrue(snowed(atTheCorner, 11, 11), "the post's corner away from both arms");
        assertTrue(snowed(atTheCorner, 2, 5), "along the west arm");
        assertTrue(snowed(atTheCorner, 5, 13), "along the south arm");
    }

    /**
     * The owner's towers (snow137): a block, two walls and a fence post. With vanilla's models the
     * upper wall's top shows round the post. A wrapper of another mod that hands out a snow layer of
     * its own with the fence's model (a layer over the whole floor) made the post read as wide as
     * the block, so the wall under it showed nothing; read within the post's outline it shows again.
     */
    @Test
    void aFenceOnTwoWallsShowsTheUpperWallsTop() {
        put(170, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
        put(171, Blocks.COBBLESTONE_WALL.defaultBlockState());
        put(172, Blocks.COBBLESTONE_WALL.defaultBlockState());
        put(173, Blocks.DARK_OAK_FENCE.defaultBlockState());
        assertNotNull(ledge(171), "the block round the lower wall");
        assertNull(ledge(172), "nothing between walls of one size");
        long[] aroundThePost = ledge(173);
        assertNotNull(aroundThePost, "the upper wall's top round the post");
        assertTrue(snowed(aroundThePost, 4, 4));
        assertFalse(snowed(aroundThePost, 7, 7));

        BlockState wrappedFence = Blocks.JUNGLE_FENCE.defaultBlockState();
        LedgeShape withLayer = ModelShapes.of("fence_post", "snow_height2");
        assertFalse(withLayer.standsNarrow(), "read whole, the layer makes the post a whole block wide");
        SnowLedges.remember(wrappedFence, ModelShapes.within(new int[] {6, 6, 10, 10}, "fence_post", "snow_height2"));
        put(180, Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState());
        put(181, Blocks.COBBLESTONE_WALL.defaultBlockState());
        put(182, Blocks.COBBLESTONE_WALL.defaultBlockState());
        put(183, wrappedFence);
        long[] aroundTheWrappedPost = ledge(183);
        assertNotNull(aroundTheWrappedPost, "within its outline the post is a post again");
        assertTrue(snowed(aroundTheWrappedPost, 4, 11));
        assertFalse(snowed(aroundTheWrappedPost, 8, 8));
    }

    @Test
    void aBlockHigherUpKeepsTheSnowOffWhatItHangsOver() {
        put(90, Blocks.STONE.defaultBlockState());
        put(91, Blocks.OAK_FENCE.defaultBlockState());
        put(93, Blocks.STONE_SLAB.defaultBlockState());
        assertNull(ledge(91));
        put(100, Blocks.COBBLESTONE_WALL.defaultBlockState());
        put(101, Blocks.IRON_BARS.defaultBlockState());
        put(102, Blocks.OAK_FENCE.defaultBlockState());
        long[] aroundTheBars = ledge(101);
        assertNotNull(aroundTheBars, "a fence post over bars on a wall leaves the wall's edge open");
        assertTrue(snowed(aroundTheBars, 4, 4));
        assertFalse(snowed(aroundTheBars, 6, 7), "but not what the post hangs over");
    }

    @Test
    void blocksThatLetSnowThroughLeaveATopsSnowAlone() {
        assertFalse(new LedgeShape.Builder().box(0, 0.5, 0, 1, 1, 1).build().standsOn(), "a top slab hangs over");
        assertTrue(SnowLedges.standsNarrow(Blocks.CANDLE.defaultBlockState(), SnowLedges.of(Blocks.CANDLE.defaultBlockState())));
        assertFalse(SnowLedges.standsNarrow(Blocks.STONE.defaultBlockState(), SnowLedges.of(Blocks.STONE.defaultBlockState())));
        put(110, Blocks.OAK_FENCE.defaultBlockState());
        put(111, Blocks.TORCH.defaultBlockState());
        assertNull(ledge(111), "a torch lets the snow through, so the post keeps the top's snow");
        put(120, Blocks.COBBLESTONE_WALL.defaultBlockState());
        put(121, Blocks.CANDLE.defaultBlockState());
        assertNull(ledge(121), "and so does a candle, as the game's weather counts it");
        assertTrue(FakeSnow.topOfColumn(world, new BlockPos(0, 120, 0), world.getBlockState(new BlockPos(0, 120, 0))));
        put(130, Blocks.STONE.defaultBlockState());
        put(131, Blocks.CANDLE.defaultBlockState());
        long[] aroundTheCandle = ledge(131);
        assertNotNull(aroundTheCandle, "a block takes no snow of its own on its top, so a candle on it shows a ring");
        assertTrue(snowed(aroundTheCandle, 6, 8));
        assertFalse(snowed(aroundTheCandle, 8, 8));
    }
}
