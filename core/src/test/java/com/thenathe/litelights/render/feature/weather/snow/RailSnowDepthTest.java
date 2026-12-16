package com.thenathe.litelights.render.feature.weather.snow;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RailBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RailShape;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * How deep the snow on a rail lies (railsnow137, the owner: "the level of the snow should match the
 * surrounding snow"): as deep as the shallowest real snow beside it on two sides or more, the rule
 * for the snow round a fence post, looking past rails laid beside it.
 */
class RailSnowDepthTest {
    private static final BlockPos RAIL = new BlockPos(0, 65, 0);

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

    private void rail(BlockPos pos) {
        blocks.put(pos, Blocks.RAIL.defaultBlockState().setValue(RailBlock.SHAPE, RailShape.NORTH_SOUTH));
    }

    private void snow(BlockPos pos, int layers) {
        blocks.put(pos, Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers));
    }

    @Test
    void aTrackInAFieldTakesTheShallowerSnowBesideIt() {
        rail(RAIL);
        rail(RAIL.north());
        rail(RAIL.south());
        snow(RAIL.west(), 4);
        snow(RAIL.east(), 3);
        assertEquals(3, RailSnow.layersBeside(world, RAIL));
    }

    @Test
    void snowOnOneSideAloneLeavesTheRailAsTheSeasonLaysIt() {
        rail(RAIL);
        snow(RAIL.west(), 4);
        blocks.put(RAIL.east(), Blocks.STONE.defaultBlockState());
        assertEquals(0, RailSnow.layersBeside(world, RAIL), "as for a fence post: two sides or more");
    }

    @Test
    void tracksSideBySideTakeTheSnowOnBothSidesOfThem() {
        rail(RAIL);
        rail(RAIL.east());
        rail(RAIL.east(2));
        snow(RAIL.west(), 4);
        snow(RAIL.east(3), 4);
        assertEquals(4, RailSnow.layersBeside(world, RAIL));
        assertEquals(4, RailSnow.layersBeside(world, RAIL.east()), "the middle track, with no snow right beside it");
        assertEquals(4, RailSnow.layersBeside(world, RAIL.east(2)));
    }

    @Test
    void onlyAFewRailsAreLookedPast() {
        for (int step = 0; step <= RailSnow.RAIL_REACH + 1; step++) {
            rail(RAIL.east(step));
        }
        snow(RAIL.west(), 2);
        snow(RAIL.east(RailSnow.RAIL_REACH + 2), 2);
        assertEquals(0, RailSnow.layersBeside(world, RAIL), "the snow beyond too many rails is not looked for");
        assertEquals(2, RailSnow.layersBeside(world, RAIL.east()));
    }
}
