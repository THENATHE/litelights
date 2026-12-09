package com.thenathe.litelights.mixin.skyfog;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.feature.skyfog.LiteClouds;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Without Improved Transparency, LiteLights' clouds go in before the particles and whatever else
 * vanilla draws after translucent terrain (CloudRendererHooksMixin then skips the later call). With
 * it, 26.4 draws the clouds into a target of their own before the level, and there is nothing to move.
 */
@Mixin(LevelRenderer.class)
abstract class CloudHooksMixin {
    @WrapOperation(method = "executeClassicTransparency",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;executeTranslucentAfterTerrain(Lcom/mojang/renderpearl/api/commands/RenderPass;)V"))
    private void litelights$cloudsBeforeParticles(FeatureRenderDispatcher.PreparedFrame frame, RenderPass pass, Operation<Void> original) {
        if (!VulkanOnly.switchedOff() && LiteClouds.get().activeThisFrame()) {
            LiteClouds.get().renderBeforeParticles(pass);
        }
        original.call(frame, pass);
    }
}
