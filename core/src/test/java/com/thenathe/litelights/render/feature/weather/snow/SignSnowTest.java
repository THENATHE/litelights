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
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Signs (snow137, the owner: "signs should also work with diagonal and not be treated as a full
 * block for the purposes of the snow underneath a sign"): their boards take snow by their model's
 * own top face (SignBoards), wall and hanging signs low enough stand in the snow, and the ground
 * under a sign hung over open air is snowed round what hangs over it.
 */
class SignSnowTest {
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
    }

    private static BlockState hangingSign(int rotation) {
        return Blocks.SPRUCE_HANGING_SIGN.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, rotation);
    }

    @Test
    void signsTakeNoGridTopsAndWallAndHangingSignsStandInTheSnow() {
        for (int rotation = 0; rotation < 16; rotation++) {
            BlockState standing = Blocks.OAK_SIGN.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, rotation);
            assertTrue(SnowHosts.of(standing).tops().isEmpty(), "the board's own face instead, turned " + rotation);
            assertFalse(SnowHosts.of(standing).base(), "the ring round its post instead");
        }
        for (Block block : new Block[] {Blocks.OAK_WALL_SIGN, Blocks.OAK_HANGING_SIGN, Blocks.OAK_WALL_HANGING_SIGN}) {
            assertTrue(SnowHosts.of(block.defaultBlockState()).tops().isEmpty(), block.toString());
            assertTrue(SnowHosts.of(block.defaultBlockState()).base(), block + " stands in the snow");
        }
    }

    @Test
    void aBoardsFootprintIsEverySixteenthItsTopReachesOver() {
        SignBoards.Board alongX = new SignBoards.Board(new float[] {0, 0, 1, 1},
            new float[] {7.33f / 16, 8.67f / 16, 8.67f / 16, 7.33f / 16}, 17.33f / 16);
        long[] mask = alongX.footprint();
        assertTrue(LedgeShape.has(mask, 7 * 16));
        assertTrue(LedgeShape.has(mask, 8 * 16 + 15));
        assertFalse(LedgeShape.has(mask, 6 * 16 + 4));
        assertFalse(LedgeShape.has(mask, 9 * 16 + 4));
        int cells = 0;
        for (long word : mask) {
            cells += Long.bitCount(word);
        }
        assertEquals(32, cells, "two rows of sixteen");
    }

    @Test
    void aBoardTurnedOnTheSlantCoversAThinBandNotTheSquareRoundIt() {
        double half = 8.0 / 16;
        double thick = 0.67 / 16;
        double angle = Math.toRadians(45);
        float[] x = new float[4];
        float[] z = new float[4];
        double[][] corners = {{-half, -thick}, {-half, thick}, {half, thick}, {half, -thick}};
        for (int corner = 0; corner < 4; corner++) {
            x[corner] = (float) (0.5 + corners[corner][0] * Math.cos(angle) - corners[corner][1] * Math.sin(angle));
            z[corner] = (float) (0.5 + corners[corner][0] * Math.sin(angle) + corners[corner][1] * Math.cos(angle));
        }
        LedgeShape board = new LedgeShape.Builder().slantedFace(x, z, 9.33 / 16, false).build();
        int covered = 0;
        for (int cellZ = 0; cellZ < LedgeShape.GRID; cellZ++) {
            for (int cellX = 0; cellX < LedgeShape.GRID; cellX++) {
                covered += board.inCover(cellX, cellZ) ? 1 : 0;
            }
        }
        assertTrue(board.inCover(8, 8) && board.inCover(3, 3) && board.inCover(12, 12), "along the diagonal");
        assertFalse(board.inCover(12, 3) || board.inCover(3, 12), "not the square's other corners");
        assertTrue(covered < 40, covered + " sixteenths: a band, not the square of about 140 round it");
        assertEquals(9, board.headroom(8, 8), "snow under it no deeper than its underside");
        LedgeShape stick = new LedgeShape.Builder().slantedFace(new float[] {0.49f, 0.5f, 0.51f, 0.5f},
            new float[] {0.5f, 0.51f, 0.5f, 0.49f}, 0, false).build();
        assertTrue(stick.standsOn() && stick.inFoot(8, 8), "a post too thin for any middle still stands on its own");
    }

    @Test
    void theGroundUnderAHungSignIsSnowedRoundIt() {
        BlockPos grass = new BlockPos(0, 70, 0);
        blocks.put(grass, Blocks.GRASS_BLOCK.defaultBlockState());
        blocks.put(grass.above(3), Blocks.SPRUCE_FENCE.defaultBlockState());
        blocks.put(grass.above(2), hangingSign(0));
        BlockPos space = FakeSnow.hungOver(world, grass.above(2), hangingSign(0));
        assertEquals(grass.above(), space, "the air over the grass");
        assertNull(FakeSnow.hungOver(world, grass.above(3), Blocks.SPRUCE_FENCE.defaultBlockState()),
            "only the lowest hung block lays it");
        long[] open = FakeSnow.openTop(world, grass, blocks.get(grass));
        assertNotNull(open);
        assertTrue(LedgeShape.has(open, 2 * 16 + 8), "beside the board");
        assertFalse(LedgeShape.has(open, 8 * 16 + 3), "under the board");
        assertFalse(LedgeShape.has(open, 8 * 16 + 8), "under the fence post");
    }

    @Test
    void onlyBlocksThatStopTheSnowHungOverAirOnAFullTop() {
        BlockPos grass = new BlockPos(0, 90, 0);
        blocks.put(grass, Blocks.GRASS_BLOCK.defaultBlockState());
        assertNull(FakeSnow.hungOver(world, grass.above(2), Blocks.TORCH.defaultBlockState()), "the snow falls past a torch");
        assertNull(FakeSnow.hungOver(world, grass.above(), hangingSign(0)), "a sign right on the grass hangs over no air");
        assertNull(FakeSnow.hungOver(world, grass.above(6), hangingSign(0)), "too far up");

        BlockPos slab = new BlockPos(0, 110, 0);
        blocks.put(slab, Blocks.STONE_SLAB.defaultBlockState());
        assertNull(FakeSnow.hungOver(world, slab.above(2), hangingSign(0)), "a slab takes its own snow on top");

        BlockPos snow = new BlockPos(0, 130, 0);
        blocks.put(snow, Blocks.SNOW_BLOCK.defaultBlockState());
        assertNull(FakeSnow.hungOver(world, snow.above(2), hangingSign(0)), "snow is white already");

        BlockState chain = Blocks.IRON_CHAIN.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y);
        assertEquals(grass.above(), FakeSnow.hungOver(world, grass.above(3), chain), "a chain hung two over the grass");
    }
}
