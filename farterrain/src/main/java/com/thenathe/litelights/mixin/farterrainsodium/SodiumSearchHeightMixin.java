package com.thenathe.litelights.mixin.farterrainsodium;

import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.feature.farterrain.land.SodiumHeightHook;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Sodium's visibility search steps to a section only if its box lies within the search distance
 * across and, separately, within it up or down (OcclusionCuller.isWithinCylinderDistance, given
 * the squared distance across, the height and the distance). While far land is drawn the height
 * reads as none (SodiumHeightHook), so the search reaches the land under a high camera; the test
 * across is left alone. Optional: named by string, never required, and let in only by
 * {@link SodiumHeightMixinPlugin} when Sodium's method is the one this was written for.
 */
@Pseudo
@Mixin(targets = SodiumHeightMixinPlugin.SEARCH_CLASS, remap = false)
abstract class SodiumSearchHeightMixin {
    @ModifyVariable(method = SodiumHeightMixinPlugin.SEARCH_METHOD + SodiumHeightMixinPlugin.SEARCH_DESCRIPTOR, at = @At("HEAD"),
        argsOnly = true, ordinal = 1, require = 0)
    private static float litelights$noSearchHeight(float height) {
        if (VulkanOnly.switchedOff()) {
            return height;
        }
        return SodiumHeightHook.searchHeight(height);
    }
}
