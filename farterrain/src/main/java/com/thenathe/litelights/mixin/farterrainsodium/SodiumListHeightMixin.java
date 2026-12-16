package com.thenathe.litelights.mixin.farterrainsodium;

import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.feature.farterrain.land.SodiumHeightHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Sodium's draw list takes a section found by the search only if it lies within the render
 * distance (TraversableTree.isWithinDistance, given the section's offsets across, up and along
 * and the distance): a cylinder capped above and below, or with Use Spherical Render Fog a
 * sphere. While far land is drawn the height reads as none (SodiumHeightHook), so either shape
 * takes every section within the circle across, however far below. Optional, as
 * {@link SodiumSearchHeightMixin}.
 */
@Pseudo
@Mixin(targets = SodiumHeightMixinPlugin.LIST_CLASS, remap = false)
abstract class SodiumListHeightMixin {
    @ModifyVariable(method = SodiumHeightMixinPlugin.LIST_METHOD + SodiumHeightMixinPlugin.LIST_DESCRIPTOR, at = @At("HEAD"),
        argsOnly = true, ordinal = 1, require = 0)
    private float litelights$noListHeight(float height) {
        if (VulkanOnly.switchedOff()) {
            return height;
        }
        return SodiumHeightHook.listHeight(height);
    }
}
