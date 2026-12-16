package com.thenathe.litelights.mixin.farterrainsodium;

import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.feature.farterrain.land.SodiumHeightHook;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The sections Sodium draws are kept in a tree 64 sections tall whose floor is set one section
 * more than the render distance below the camera (AbstractSectionVisitor's base offsets), so
 * nothing lower can be drawn whatever the distance tests say. While far land is drawn the floor
 * moves down to the world's bottom where the tree's height allows (SodiumHeightHook), keeping the
 * render distance and more above the camera. Optional, as {@link SodiumSearchHeightMixin}.
 */
@Pseudo
@Mixin(targets = SodiumHeightMixinPlugin.TREE_CLASS, remap = false)
abstract class SodiumTreeWindowMixin {
    @Shadow(remap = false)
    @Final
    @Mutable
    protected int baseOffsetY;

    @Inject(method = "<init>" + SodiumHeightMixinPlugin.TREE_DESCRIPTOR, at = @At("RETURN"), require = 0)
    private void litelights$lowerTreeFloor(CallbackInfo callback, @Local(argsOnly = true) float buildDistance) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        baseOffsetY = SodiumHeightHook.treeFloor(baseOffsetY, buildDistance);
    }
}
