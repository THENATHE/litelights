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
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Chains as partial blocks, like iron bars (snow137, the owner: "chains should be a partial block
 * like iron bars"). Their model is two crossed planes with no flat face, so they are read by their
 * outline: a chain stands, and keeps the snow off, by its own narrow footprint in each of its three
 * axes, and takes snow at its base. Iron and copper chains alike.
 */
class ChainSnowTest {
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

    private static BlockState chain(Block block, Direction.Axis axis) {
        return block.defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
    }

    private static Block[] chains() {
        return new Block[] {Blocks.IRON_CHAIN, Blocks.COPPER_CHAIN.weathering().unaffected(),
            Blocks.COPPER_CHAIN.weathering().oxidized(), Blocks.COPPER_CHAIN.waxed().exposed()};
    }

    private static LedgeShape asBaked(BlockState state) {
        return SnowLedges.fromFaces(state, ModelShapes.builder("template_chain"), true);
    }

    private static int cells(LedgeShape shape, boolean cover) {
        int count = 0;
        for (int z = 0; z < LedgeShape.GRID; z++) {
            for (int x = 0; x < LedgeShape.GRID; x++) {
                count += (cover ? shape.inCover(x, z) : shape.inFoot(x, z)) ? 1 : 0;
            }
        }
        return count;
    }

    @Test
    void anUprightChainStandsOnItsOwnNarrowFoot() {
        for (Block block : chains()) {
            LedgeShape shape = asBaked(chain(block, Direction.Axis.Y));
            assertTrue(shape.standsNarrow(), block + " stands, narrower than a block");
            assertEquals(16, cells(shape, false), block + "'s foot is four sixteenths square");
            assertTrue(shape.inFoot(7, 8));
            assertFalse(shape.inFoot(5, 8));
            assertTrue(SnowHosts.of(chain(block, Direction.Axis.Y)).base(), block + " takes snow at its base, as bars do");
        }
    }

    @Test
    void aLyingChainHangsOverAStrip() {
        for (Direction.Axis axis : new Direction.Axis[] {Direction.Axis.X, Direction.Axis.Z}) {
            LedgeShape shape = asBaked(chain(Blocks.IRON_CHAIN, axis));
            assertFalse(shape.standsOn(), axis + ": it lies across the middle of its space");
            assertEquals(64, cells(shape, true), axis + ": it covers a strip four sixteenths wide");
            assertTrue(axis == Direction.Axis.X ? shape.inCover(0, 7) && shape.inCover(15, 8) : shape.inCover(7, 0) && shape.inCover(8, 15));
        }
    }

    @Test
    void aChainHungOverASlabKeepsTheSnowOffOnlyWhatItCovers() {
        SnowLedges.remember(chain(Blocks.IRON_CHAIN, Direction.Axis.Y), asBaked(chain(Blocks.IRON_CHAIN, Direction.Axis.Y)));
        SnowLedges.remember(chain(Blocks.IRON_CHAIN, Direction.Axis.X), asBaked(chain(Blocks.IRON_CHAIN, Direction.Axis.X)));
        BlockPos slab = new BlockPos(0, 70, 0);
        blocks.put(slab, Blocks.STONE_SLAB.defaultBlockState());
        blocks.put(slab.above(2), chain(Blocks.IRON_CHAIN, Direction.Axis.Y));
        long[] open = FakeSnow.openTop(world, slab, blocks.get(slab));
        assertNotNull(open, "an upright chain two up");
        assertTrue(LedgeShape.has(open, 2 * 16 + 2));
        assertFalse(LedgeShape.has(open, 8 * 16 + 8), "not under the chain");

        BlockPos lower = new BlockPos(0, 80, 0);
        blocks.put(lower, Blocks.STONE_SLAB.defaultBlockState());
        blocks.put(lower.above(), chain(Blocks.IRON_CHAIN, Direction.Axis.X));
        long[] beside = FakeSnow.openTop(world, lower, blocks.get(lower));
        assertNotNull(beside, "a chain lying just over the slab");
        assertTrue(LedgeShape.has(beside, 2 * 16 + 4), "beside the chain");
        assertFalse(LedgeShape.has(beside, 8 * 16 + 4), "under it");

        BlockPos block = new BlockPos(0, 90, 0);
        blocks.put(block, Blocks.STONE.defaultBlockState());
        blocks.put(block.above(), chain(Blocks.IRON_CHAIN, Direction.Axis.Y));
        long[] ring = SnowLedges.exposed(world, block.above(), blocks.get(block.above()));
        assertNotNull(ring, "a block round an upright chain's foot");
        assertNull(SnowLedges.exposed(world, lower.above(), blocks.get(lower.above())), "a lying chain stands on nothing");
        assertNull(FakeSnow.openTop(world, block, blocks.get(block)), "the ring, not the block's own top, takes the snow");
    }

    @Test
    void anUprightChainOnABottomSlabHangsOverIt() {
        SnowLedges.remember(chain(Blocks.IRON_CHAIN, Direction.Axis.Y), asBaked(chain(Blocks.IRON_CHAIN, Direction.Axis.Y)));
        BlockPos slab = new BlockPos(0, 100, 0);
        blocks.put(slab, Blocks.STONE_SLAB.defaultBlockState());
        blocks.put(slab.above(), chain(Blocks.IRON_CHAIN, Direction.Axis.Y));
        assertNull(SnowLedges.exposed(world, slab.above(), blocks.get(slab.above())), "no ring: the slab's top is half a block down");
        long[] open = FakeSnow.openTop(world, slab, blocks.get(slab));
        assertNotNull(open, "the slab keeps its own snow");
        assertTrue(LedgeShape.has(open, 2 * 16 + 2));
        assertFalse(LedgeShape.has(open, 8 * 16 + 8), "not under the chain");
    }
}
