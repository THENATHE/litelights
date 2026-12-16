package com.thenathe.litelights.render.feature.weather.snow;

import java.util.Map;
import java.util.TreeMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * QA (snowfix135): what lies on the top of each column of an area, and which rule left it bare.
 * The top of a column is the highest block the game's weather stops on (its motion-blocking
 * heightmap), as the real snow and the visual snow's own top snow both take it. Counted outcomes:
 * <ul>
 *   <li>{@code real snow}: a snow layer lies on it;</li>
 *   <li>{@code fake snow}: it takes the visual snow's top snow, and gets some;</li>
 *   <li>{@code fake refused: <rule>}: it takes the visual snow's top snow, but a rule gave it none;</li>
 *   <li>{@code bare full top: <why>}: real snow could lie on it but none does;</li>
 *   <li>{@code something on it: <block>}: a plant, a torch or the like stands on it (snow at
 *   that block's base, or a ledge, is another rule's);</li>
 *   <li>{@code no snow: <block>}: neither real snow nor the visual snow's tops can lie on it;</li>
 *   <li>{@code fluid}: water or lava.</li>
 * </ul>
 * And under the top, down to six blocks: {@code lower top: ...} for each block that takes the
 * visual snow's top snow under something thin that doesn't cover it whole (iron bars, a fence or
 * a chain hung over a slab), the walk stopping at anything that covers the column whole.
 */
public final class BareTops {
    /** Vanilla lays no snow where the block light is this or more (Biome.shouldSnow). */
    private static final int VANILLA_SNOW_LIGHT = 10;
    private static final int LOWER_REACH = 6;

    private BareTops() {
    }

    /** Outcomes counted over the columns from {@code minX, minZ} to {@code maxX, maxZ}, ends included. */
    public static Map<String, Integer> survey(ClientLevel level, int minX, int minZ, int maxX, int maxZ) {
        Map<String, Integer> counts = new TreeMap<>();
        SnowState snow = VisualSnow.state();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1, z);
                counts.merge(outcome(snow, level, top), 1, Integer::sum);
                lowerTops(snow, level, top, counts);
            }
        }
        return counts;
    }

    /**
     * The ledge round a block's foot: the block under it, the block, how many sixteenths of ring show
     * and the snow's layers on it; then the sixteenths of the lower block's top and of the block's
     * foot as read, whether it stands, and whether its model is wrapped for the snow.
     */
    public static String ledgeAt(ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        long[] ring = SnowLedges.exposed(level, pos, state);
        int cells = 0;
        if (ring != null) {
            for (long word : ring) {
                cells += Long.bitCount(word);
            }
        }
        int layers = ring == null ? 0 : FakeSnow.onLedge(VisualSnow.state(), level, level.getBiome(pos), pos, false);
        BlockState ground = level.getBlockState(pos.below());
        LedgeShape lower = SnowLedges.of(ground);
        LedgeShape upper = SnowLedges.of(state);
        int top = 0;
        int foot = 0;
        for (int z = 0; z < LedgeShape.GRID; z++) {
            for (int x = 0; x < LedgeShape.GRID; x++) {
                top += lower.inTop(x, z) ? 1 : 0;
                foot += upper.inFoot(x, z) ? 1 : 0;
            }
        }
        boolean wrapped = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state) instanceof VisualSnowModel;
        return ground + " | " + state + " | ring " + cells + " | layers " + layers + " | top below " + top + " | foot " + foot
            + " | stands " + upper.standsOn() + " | wrapped " + wrapped;
    }

    private static String outcome(SnowState snow, ClientLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockPos abovePos = pos.above();
        BlockState above = level.getBlockState(abovePos);
        if (!state.getFluidState().isEmpty() && SnowHosts.cached(state).tops().isEmpty()) {
            return "fluid";
        }
        if (RealSnow.vanillaLayers(above) > 0 || RealSnow.vanillaLayers(state) > 0) {
            return "real snow";
        }
        Holder<Biome> biome = level.getBiome(pos);
        if (!SnowHosts.cached(state).tops().isEmpty()) {
            return hostOutcome(snow, level, biome, pos, "");
        }
        if (!above.isAir()) {
            return "something on it: " + name(above.getBlock());
        }
        if (Blocks.SNOW.defaultBlockState().canSurvive(level, abovePos)) {
            if (!snow.climate().coldEnough(level, biome, abovePos)) {
                return "bare full top: not cold";
            }
            if (level.getBrightness(LightLayer.BLOCK, abovePos) >= VANILLA_SNOW_LIGHT) {
                return "bare full top: block light 10+ (vanilla lays none)";
            }
            return "bare full top: not snowed yet";
        }
        return "no snow: " + name(state.getBlock());
    }

    private static String hostOutcome(SnowState snow, ClientLevel level, Holder<Biome> biome, BlockPos pos, String prefix) {
        if (!snow.blocks()) {
            return prefix + "fake refused: Snow on blocks off";
        }
        if (FakeSnow.onTop(snow, level, biome, pos, false) > 0) {
            return prefix + "fake snow";
        }
        return prefix + "fake refused: " + refusal(snow, level, biome, pos, level.getBlockState(pos.above()));
    }

    /**
     * Blocks that take the visual snow's top snow under the column's top, down to {@link #LOWER_REACH}
     * blocks, until a block that covers the column whole. A block with another standing right on it
     * is left out: the one on it draws the snow round its foot, if any shows (SnowLedges).
     */
    private static void lowerTops(SnowState snow, ClientLevel level, BlockPos top, Map<String, Integer> counts) {
        if (coversWhole(level.getBlockState(top))) {
            return;
        }
        BlockPos.MutableBlockPos cursor = top.mutable();
        for (int step = 1; step <= LOWER_REACH; step++) {
            cursor.move(0, -1, 0);
            BlockState state = level.getBlockState(cursor);
            BlockState over = level.getBlockState(cursor.above());
            boolean standing = FakeSnow.stopsSnow(over) && LedgeShape.restsOn(SnowLedges.of(state), SnowLedges.of(over));
            if (!SnowHosts.cached(state).tops().isEmpty() && !standing) {
                BlockPos pos = cursor.immutable();
                counts.merge(hostOutcome(snow, level, level.getBiome(pos), pos, "lower top: "), 1, Integer::sum);
            }
            if (coversWhole(state)) {
                return;
            }
        }
    }

    private static boolean coversWhole(BlockState state) {
        if (!state.getFluidState().isEmpty()) {
            return true;
        }
        if (!FakeSnow.stopsSnow(state)) {
            return false;
        }
        LedgeShape shape = SnowLedges.of(state);
        for (int z = 0; z < LedgeShape.GRID; z++) {
            for (int x = 0; x < LedgeShape.GRID; x++) {
                if (!shape.inCover(x, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** The first of FakeSnow.onTop's rules that refuses a host's top. */
    private static String refusal(SnowState snow, ClientLevel level, Holder<Biome> biome, BlockPos pos, BlockState above) {
        if (!above.getFluidState().isEmpty() || above.isSolidRender()) {
            return "space above filled";
        }
        if (above.getBlock() instanceof CropBlock || above.getBlock() instanceof StemBlock) {
            return "a crop on it";
        }
        if (!FakeSnow.topOfColumn(level, pos, level.getBlockState(pos))) {
            return "something higher up";
        }
        if (level.getBrightness(LightLayer.SKY, pos.above()) < 15) {
            return "sky light under 15";
        }
        if (!snow.climate().coldEnough(level, biome, pos)) {
            return "not cold";
        }
        return "column point past the share " + snow.shares().cover(snow.areaFor(snow.climate().area(level, biome)));
    }

    private static String name(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).getPath();
    }
}
