package com.thenathe.litelights.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.feature.upscale.WorldScale;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The glowing-entity outline under FSR 3 (render.feature.upscale.WorldScale): drawn at the render
 * size and blended in before the upscale, so FSR 3 resolves its jitter like the rest of the level.
 * Vanilla's blit of its window-size outline target after the level is skipped on those frames.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererScaleMixin {
    @ModifyExpressionValue(method = {"render", "executeOutline"},
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/LevelRenderer;entityOutlineTarget:Lcom/mojang/blaze3d/pipeline/RenderTarget;"))
    private RenderTarget litelights$renderScaleOutline(RenderTarget original) {
        if (VulkanOnly.switchedOff()) {
            return original;
        }
        return WorldScale.outlineTarget(original);
    }

    @Inject(method = "blitEntityOutline", at = @At("HEAD"), cancellable = true)
    private void litelights$outlineAlreadyBlended(CallbackInfo callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        if (WorldScale.get().outlineBlended()) {
            callback.cancel();
        }
    }
}
