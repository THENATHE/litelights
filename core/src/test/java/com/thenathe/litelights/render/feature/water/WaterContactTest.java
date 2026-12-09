package com.thenathe.litelights.render.feature.water;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.Bootstrap;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagLoader;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * "In water" read from the world at an entity's feet (WaterContact), which splashes and wakes use
 * instead of the entity's own flag, so a mob whose tick another mod skips still splashes.
 */
class WaterContactTest {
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
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        // The game binds the water tag from its data; a bare bootstrap has no tags loaded.
        BuiltInRegistries.FLUID.prepareTagReload(new TagLoader.LoadResult<>(Registries.FLUID,
            Map.of(FluidTags.WATER, List.of(Fluids.WATER.builtInRegistryHolder())))).apply();
    }

    @BeforeEach
    void pond() {
        blocks.clear();
        // A pond two deep on stone: water at y 61 and 62, open sky above.
        blocks.put(new BlockPos(0, 60, 0), Blocks.STONE.defaultBlockState());
        blocks.put(new BlockPos(0, 61, 0), Blocks.WATER.defaultBlockState());
        blocks.put(new BlockPos(0, 62, 0), Blocks.WATER.defaultBlockState());
    }

    private boolean in(double feetY) {
        return WaterContact.feetInWater(world, 0.5, feetY, 0.5, cursor);
    }

    @Test
    void feetUnderTheSurfaceAreInWater() {
        assertTrue(in(61.0), "standing on the bottom");
        assertTrue(in(62.5), "swimming");
        // The top water block's surface is at 8/9 of the block: 62.89.
        assertTrue(in(62.85), "just under the surface");
    }

    @Test
    void feetAboveTheSurfaceAreNot() {
        assertFalse(in(62.95), "above the top block's surface");
        assertFalse(in(63.0), "standing on the water's level in air");
        assertFalse(in(64.5), "falling toward it");
        assertFalse(in(60.5), "inside the stone under it");
    }

    @Test
    void waterUnderMoreWaterFillsItsBlock() {
        blocks.put(new BlockPos(0, 63, 0), Blocks.WATER.defaultBlockState());
        assertTrue(in(62.95), "the top of a block with water above it");
    }

    @Test
    void waterloggedBlocksAndShallowFlowCount() {
        blocks.put(new BlockPos(0, 62, 0), Blocks.OAK_STAIRS.defaultBlockState().setValue(StairBlock.WATERLOGGED, true));
        assertTrue(in(62.5), "in a waterlogged stair");
        blocks.put(new BlockPos(0, 62, 0), Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 6));
        assertTrue(in(62.1), "low in a thin flow");
        assertFalse(in(62.6), "above a thin flow's surface");
    }

    @Test
    void lavaIsNotWater() {
        blocks.put(new BlockPos(0, 62, 0), Blocks.LAVA.defaultBlockState());
        assertFalse(in(62.5));
    }
}
