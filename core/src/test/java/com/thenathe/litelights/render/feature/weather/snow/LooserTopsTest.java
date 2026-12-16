package com.thenathe.litelights.render.feature.weather.snow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.litelights.api.SnowPoints;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The looser rules for the visual snow's top snow (snowfix135, the owner: spots "never getting
 * covered when the rest of the chunk is covered"): the measured share counts only what vanilla's
 * snowfall reaches, a share within its last step is whole, any block that stops the snow without
 * a full top takes snow on it, and something thin hung over a top keeps off only what it covers.
 */
class LooserTopsTest {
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

    private void put(int y, BlockState state) {
        blocks.put(new BlockPos(0, y, 0), state);
    }

    private long[] open(int y) {
        BlockPos pos = new BlockPos(0, y, 0);
        return FakeSnow.openTop(world, pos, world.getBlockState(pos));
    }

    private static boolean has(long[] mask, int x, int z) {
        return LedgeShape.has(mask, z * LedgeShape.GRID + x);
    }

    @Test
    void theMeasuredShareCountsOnlyWhatVanillasSnowfallReaches() {
        assertTrue(SnowShareMeter.snowable(false, true, 0), "a dark open spot");
        assertTrue(SnowShareMeter.snowable(false, true, 9));
        assertFalse(SnowShareMeter.snowable(false, true, 10), "by a torch vanilla lays no snow, so it isn't missing any");
        assertTrue(SnowShareMeter.snowable(true, true, 14), "snow that lies by a light still counts");
        assertFalse(SnowShareMeter.snowable(true, false, 0), "nor anything where it is too warm");
        assertEquals(8, SnowShareMeter.reach(12, 8), "no farther than the simulation distance, where snow falls");
        assertEquals(6, SnowShareMeter.reach(6, 12));
        assertEquals(12, SnowShareMeter.reach(12, 0), "before the server has sent it");
    }

    @Test
    void aShareWithinItsLastStepIsWhole() {
        assertEquals(1.0f, SnowPoints.quantize(31.0 / 32.0));
        assertEquals(1.0f, SnowPoints.quantize(0.987));
        assertEquals(30.0f / 32.0f, SnowPoints.quantize(0.96));
        assertEquals(0.5f, SnowPoints.quantize(0.51));
        assertEquals(0.0f, SnowPoints.quantize(0.0));
    }

    @Test
    void blocksThatStopTheSnowWithoutAFullTopTakeSnowOnIt() {
        for (BlockState odd : new BlockState[] {Blocks.FARMLAND.defaultBlockState(), Blocks.DIRT_PATH.defaultBlockState(),
            Blocks.CHEST.defaultBlockState(), Blocks.CAULDRON.defaultBlockState(),
            Blocks.COMPOSTER.defaultBlockState(), Blocks.LECTERN.defaultBlockState(), Blocks.ANVIL.defaultBlockState(),
            Blocks.STONECUTTER.defaultBlockState(), Blocks.ENCHANTING_TABLE.defaultBlockState(), Blocks.DAYLIGHT_DETECTOR.defaultBlockState()}) {
            assertFalse(SnowHosts.of(odd).tops().isEmpty(), odd.toString());
        }
        assertEquals(15, SnowHosts.of(Blocks.DIRT_PATH.defaultBlockState()).tops().heightAt(8, 8), "on the path, a sixteenth down");
        assertEquals(14, SnowHosts.of(Blocks.CHEST.defaultBlockState()).tops().heightAt(8, 8), "on the chest's lid");
        assertTrue(SnowHosts.of(Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, 3)).tops().isEmpty(),
            "not in a cauldron of water");
        assertTrue(SnowHosts.of(Blocks.LANTERN.defaultBlockState()).tops().isEmpty(), "not on a lantern, lit too bright for snow");
        assertTrue(SnowHosts.of(Blocks.CAMPFIRE.defaultBlockState().setValue(BlockStateProperties.LIT, true)).tops().isEmpty());
        assertTrue(SnowHosts.of(Blocks.STONE.defaultBlockState()).tops().isEmpty(), "a full top takes real snow");
        assertTrue(SnowHosts.of(Blocks.TORCH.defaultBlockState()).tops().isEmpty(), "nor anything the snow falls past");
    }

    @Test
    void somethingThinHungOverATopKeepsOffOnlyWhatItCovers() {
        put(1, Blocks.STONE_SLAB.defaultBlockState());
        assertNotNull(open(1), "open sky");
        put(3, Blocks.IRON_BARS.defaultBlockState());
        long[] underBars = open(1);
        assertNotNull(underBars, "bars two up");
        assertTrue(has(underBars, 2, 2));
        assertFalse(has(underBars, 8, 8), "but not under the bars");
        put(5, Blocks.OAK_PLANKS.defaultBlockState());
        assertNull(open(1), "a roof shelters it whole");

        put(11, Blocks.STONE_SLAB.defaultBlockState());
        put(13, Blocks.OAK_LEAVES.defaultBlockState());
        assertNull(open(11), "and so do leaves");

        put(21, Blocks.STONE_SLAB.defaultBlockState());
        put(22, Blocks.OAK_FENCE.defaultBlockState());
        long[] underFence = open(21);
        assertNotNull(underFence, "a fence over a bottom slab hangs over it, so the slab keeps its snow round the post (snow137)");
        assertTrue(has(underFence, 2, 2));
        assertFalse(has(underFence, 8, 8), "but not under the post");
        put(81, Blocks.STONE.defaultBlockState());
        put(82, Blocks.OAK_FENCE.defaultBlockState());
        assertNull(open(81), "a fence resting on a full top leaves it to the ledge round its foot");

        put(31, Blocks.OAK_FENCE.defaultBlockState());
        put(33, Blocks.OAK_FENCE.defaultBlockState());
        assertNotNull(open(31));
        assertNull(FakeSnow.openSurfaces(world, new BlockPos(0, 31, 0), Blocks.OAK_FENCE.defaultBlockState()),
            "but a post over a post of one size covers all of its top");
        assertFalse(FakeSnow.topOfColumn(world, new BlockPos(0, 1, 0), Blocks.STONE_SLAB.defaultBlockState()),
            "where the old rule left the slab under the bars bare");
    }
}
