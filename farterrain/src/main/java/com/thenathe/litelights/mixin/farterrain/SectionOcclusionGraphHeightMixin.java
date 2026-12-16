package com.thenathe.litelights.mixin.farterrain;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.feature.farterrain.land.NearHeightLimit;
import net.minecraft.client.renderer.SectionOcclusionGraph;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla's visibility search steps to a neighbouring section only if it lies no more than the
 * render distance, in sections, above or below the camera's. While far land is drawn that height
 * limit is lifted (NearHeightLimit), so the loaded ground under a high camera is drawn as the
 * game's own chunks rather than left to far land. The limit across, the render distance's
 * circle, is left as it is.
 */
@Mixin(SectionOcclusionGraph.class)
abstract class SectionOcclusionGraphHeightMixin {
    @ModifyExpressionValue(method = "getRelativeFrom", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/ViewArea;getViewDistance()I"))
    private int litelights$noHeightLimitUnderFarLand(int viewDistance) {
        if (VulkanOnly.switchedOff()) {
            return viewDistance;
        }
        return NearHeightLimit.lifted() ? Integer.MAX_VALUE : viewDistance;
    }
}
