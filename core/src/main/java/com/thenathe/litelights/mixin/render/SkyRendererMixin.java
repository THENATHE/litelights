package com.thenathe.litelights.mixin.render;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.thenathe.litelights.render.LiteLightsRenderer;
import com.thenathe.litelights.render.api.LiteRenderEvents;
import com.thenathe.litelights.render.feature.upscale.WorldScale;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRenderer.class)
abstract class SkyRendererMixin {
    @Shadow
    @Final
    private RenderTarget renderTarget;

    /**
     * The sky renderer keeps the window's target from its construction instead of asking for the
     * main target; with the world at a render scale it draws into the render-size one like the rest
     * of the level (render.feature.upscale.WorldScale).
     */
    @ModifyExpressionValue(method = "render",
        at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/SkyRenderer;renderTarget:Lcom/mojang/blaze3d/pipeline/RenderTarget;"))
    private RenderTarget litelights$renderScaleTarget(RenderTarget original) {
        return WorldScale.mainTarget(original);
    }

    /** After the sky pass has closed (every return path), for LiteRenderEvents.AFTER_SKY. */
    @Inject(method = "render", at = @At("RETURN"))
    private void litelights$afterSky(GpuBufferSlice skyFog, SkyRenderState state, CallbackInfo callback) {
        LiteRenderEvents.AFTER_SKY.invoker().afterSky(WorldScale.mainTarget(renderTarget), LiteLightsRenderer.get().frame());
    }
}
