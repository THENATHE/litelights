package com.thenathe.litelights.render.feature.weather.snow;

import static org.junit.jupiter.api.Assertions.assertFalse;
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
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Snow over edges only on outer edges (snow137, the owner: "the "inner" side of blocks should not
 * get the snow overlay"). Snow lying against a block at its own height, where a higher block of a
 * stepped wall juts out over the one below, sits in an inside corner, and the face under it takes
 * no drips (SnowGeometry.closedBeside); open air or a block that leaves the snow's side open keeps
 * them.
 */
class InnerSidesTest {
    private static final BlockPos SNOW = new BlockPos(0, 65, 0);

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

    @Test
    void aHigherBlockJuttingOutBesideTheSnowClosesThatEdge() {
        blocks.put(SNOW.below(), Blocks.STONE_BRICKS.defaultBlockState());
        blocks.put(SNOW, Blocks.SNOW.defaultBlockState());
        blocks.put(SNOW.east(), Blocks.STONE_BRICKS.defaultBlockState());
        assertTrue(SnowGeometry.closedBeside(world, SNOW, Direction.EAST), "the face under the jutting block is an inner side");
        assertFalse(SnowGeometry.closedBeside(world, SNOW, Direction.WEST), "open air beside the snow is an outer edge");
        assertFalse(SnowGeometry.closedBeside(world, SNOW, Direction.NORTH));
    }

    @Test
    void aBlockThatLeavesTheSnowsSideOpenKeepsTheDrips() {
        blocks.put(SNOW.north(), Blocks.STONE_BRICK_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM));
        blocks.put(SNOW.south(), Blocks.OAK_FENCE.defaultBlockState());
        blocks.put(SNOW.east(), Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST));
        blocks.put(SNOW.west(), Blocks.STONE_BRICK_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST));
        assertFalse(SnowGeometry.closedBeside(world, SNOW, Direction.NORTH), "a bottom slab");
        assertFalse(SnowGeometry.closedBeside(world, SNOW, Direction.SOUTH), "a fence post");
        assertFalse(SnowGeometry.closedBeside(world, SNOW, Direction.EAST), "a stair's low side");
        assertTrue(SnowGeometry.closedBeside(world, SNOW, Direction.WEST), "a stair's back is a whole face");
    }
}
