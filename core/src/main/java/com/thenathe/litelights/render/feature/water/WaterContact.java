package com.thenathe.litelights.render.feature.water;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.material.FluidState;

/**
 * Whether an entity is in water, read from the world at its feet rather than from the entity's own
 * in-water flag. The flag is only brought up to date in the entity's tick, and mods that skip the
 * tick of mobs out of view (EntityCulling's tick culling) leave it stale while the mob still moves,
 * so splashes and wakes that trusted it went missing for unseen mobs and came late when they came
 * back into view.
 *
 * <p>It looks at the block the feet are in, as vanilla's flag does for a box no wider than a block:
 * the feet are in water when that block holds water (a waterlogged block included) and they are
 * below its surface. A mob standing on the edge of a pool with only part of its box over the water
 * counts as out of it, which suits splashes and wakes, as both are placed at the feet.
 */
public final class WaterContact {
    private WaterContact() {
    }

    /** Whether feet at ({@code x}, {@code feetY}, {@code z}) are under water; {@code cursor} is scratch. */
    public static boolean feetInWater(BlockGetter level, double x, double feetY, double z, BlockPos.MutableBlockPos cursor) {
        cursor.set(x, feetY, z);
        FluidState fluid = level.getFluidState(cursor);
        return fluid.is(FluidTags.WATER) && feetY < cursor.getY() + fluid.getHeight(level, cursor);
    }
}
