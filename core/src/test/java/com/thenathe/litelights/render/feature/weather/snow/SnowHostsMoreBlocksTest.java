package com.thenathe.litelights.render.feature.weather.snow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockAndLightGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The visual snow on the blocks the owner listed for visual-snow-120: unlit campfires, every
 * state of doors, trapdoors and fence gates, signs, upside-down stairs and shelves on top; vines
 * and other thin wall plants at their base; and snow at a base as deep as the snow around it.
 */
class SnowHostsMoreBlocksTest {
    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static SnowHosts.Host host(BlockState state) {
        return SnowHosts.of(state);
    }

    @Test
    void anUnlitCampfireIsSnowedOnItsLogsALitOneNot() {
        BlockState unlit = Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false);
        SnowSurfaces logs = host(unlit).tops();
        assertFalse(logs.isEmpty());
        assertEquals(7, logs.heightAt(8, 2), "the upper logs' top");
        assertEquals(4, logs.heightAt(2, 8), "the lower logs' top between the upper ones");
        assertTrue(host(unlit.setValue(BlockStateProperties.LIT, true)).tops().isEmpty());
        assertTrue(host(Blocks.SOUL_CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, false)).any());
        SnowSurfaces turned = host(unlit.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST)).tops();
        assertEquals(7, turned.heightAt(2, 8), "turned with the campfire");
    }

    @Test
    void everyStateOfDoorsTrapdoorsAndGatesHasSnowThatFitsIt() {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (boolean open : new boolean[] {false, true}) {
                for (DoorHingeSide hinge : DoorHingeSide.values()) {
                    BlockState upper = Blocks.OAK_DOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                        .setValue(BlockStateProperties.OPEN, open).setValue(BlockStateProperties.DOOR_HINGE, hinge)
                        .setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER);
                    assertFalse(host(upper).tops().isEmpty(), "the upper half's top edge: " + upper);
                    assertTrue(host(upper.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.LOWER)).tops().isEmpty());
                }
                for (Half half : Half.values()) {
                    BlockState trapdoor = Blocks.OAK_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                        .setValue(BlockStateProperties.OPEN, open).setValue(BlockStateProperties.HALF, half);
                    assertFalse(host(trapdoor).tops().isEmpty(), trapdoor.toString());
                }
                BlockState gate = Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                    .setValue(BlockStateProperties.OPEN, open);
                assertFalse(host(gate).tops().isEmpty(), gate.toString());
            }
            BlockState shut = Blocks.OAK_FENCE_GATE.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
            assertNotEquals(host(shut).tops().tops(), host(shut.setValue(BlockStateProperties.OPEN, true)).tops().tops(), "open isn't shut");
        }
    }

    @Test
    void signsUpsideDownStairsAndShelvesTakeSnowOnTop() {
        assertFalse(host(Blocks.OAK_SIGN.defaultBlockState()).tops().isEmpty());
        assertTrue(host(Blocks.OAK_SIGN.defaultBlockState().setValue(BlockStateProperties.ROTATION_16, 3)).tops().isEmpty(), "slanted: none");
        for (Block block : new Block[] {Blocks.OAK_WALL_SIGN, Blocks.OAK_HANGING_SIGN, Blocks.OAK_WALL_HANGING_SIGN, Blocks.OAK_SHELF}) {
            assertFalse(host(block.defaultBlockState()).tops().isEmpty(), block.toString());
        }
        SnowSurfaces upsideDown = host(Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HALF, Half.TOP)).tops();
        assertTrue(upsideDown.fullTop(), "its flat top, like a full block's");
        assertTrue(host(Blocks.OAK_SLAB.defaultBlockState().setValue(BlockStateProperties.SLAB_TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP))
            .tops().isEmpty(), "other full tops take real snow and none of their own");
    }

    @Test
    void thinWallAndCeilingPlantsTakeTheGroundsSnow() {
        for (Block block : new Block[] {Blocks.VINE, Blocks.GLOW_LICHEN, Blocks.SCULK_VEIN, Blocks.HANGING_ROOTS, Blocks.CAVE_VINES,
            Blocks.CAVE_VINES_PLANT}) {
            assertTrue(host(block.defaultBlockState()).base(), block.toString());
        }
    }

    @Test
    void snowAtABaseRisesToTheSnowAroundIt() {
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        BlockAndLightGetter world = (BlockAndLightGetter) Proxy.newProxyInstance(getClass().getClassLoader(),
            new Class<?>[] {BlockAndLightGetter.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getBlockState" -> blocks.getOrDefault((BlockPos) args[0], Blocks.AIR.defaultBlockState());
                case "getFluidState" -> blocks.getOrDefault((BlockPos) args[0], Blocks.AIR.defaultBlockState()).getFluidState();
                case "getBrightness" -> 15;
                case "getBlockEntity" -> null;
                case "getHeight" -> 384;
                case "getMinY" -> -64;
                default -> method.isDefault() ? InvocationHandler.invokeDefault(proxy, method, args) : null;
            });
        BlockPos plant = new BlockPos(0, 1, 0);
        blocks.put(plant.east(), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 3));
        assertEquals(1, FakeSnow.meetNeighbours(1, world, plant), "snow on one side only: as it was");
        blocks.put(plant.west(), Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 2));
        assertEquals(2, FakeSnow.meetNeighbours(1, world, plant), "the shallowest of the snow around it");
        assertEquals(3, FakeSnow.meetNeighbours(3, world, plant), "never less than the season's own");
    }
}
