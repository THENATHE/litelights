package com.thenathe.litelights.mixin.speedups;

import com.thenathe.litelights.speedups.RendererSlot;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Gives each block entity type a place to remember its renderer (speedups.RendererSlot). */
@Mixin(BlockEntityType.class)
abstract class BlockEntityTypeMixin implements RendererSlot {
    // Not volatile: the record's fields are final, so a thread that sees the record sees its
    // contents, and one that sees an older record (or none) just asks the map.
    @Unique
    private RendererSlot.@Nullable Remembered litelights$remembered;

    @Override
    public RendererSlot.@Nullable Remembered litelights$remembered() {
        return litelights$remembered;
    }

    @Override
    public void litelights$remember(RendererSlot.Remembered remembered) {
        litelights$remembered = remembered;
    }
}
