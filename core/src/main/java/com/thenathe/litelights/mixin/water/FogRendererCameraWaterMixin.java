package com.thenathe.litelights.mixin.water;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.feature.water.CameraWaterBody;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanilla's fog for the frame, in a small body of water the camera is in (a fish tank): the air's,
 * so the sky, the clouds and the land outside keep their own fog; CameraWaterFog lays the water's
 * over the stretch of the view inside the body. In any other water, untouched.
 */
@Mixin(FogRenderer.class)
abstract class FogRendererCameraWaterMixin {
    @ModifyReturnValue(method = "getFogType", at = @At("RETURN"))
    private FogType litelights$smallBodyIsAir(FogType fogType) {
        if (VulkanOnly.switchedOff()) {
            return fogType;
        }
        // Vanilla's own fog type for the open air is ATMOSPHERIC (the camera's NONE).
        return CameraWaterBody.get().seenFluid(fogType) == FogType.NONE ? FogType.ATMOSPHERIC : fogType;
    }
}
