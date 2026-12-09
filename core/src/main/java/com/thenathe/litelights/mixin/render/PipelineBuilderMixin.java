package com.thenathe.litelights.mixin.render;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.pipeline.PipelineBuilder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.ShaderSource;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.thenathe.litelights.LiteLightsClient;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.api.RenderFeature;
import com.thenathe.litelights.render.api.RenderFeatureStatus;
import com.thenathe.litelights.render.pipeline.PipelineOwners;
import com.thenathe.litelights.render.pipeline.PipelineVariants;
import com.thenathe.litelights.render.startup.StartupTrace;
import org.spongepowered.asm.mixin.Mixin;

/**
 * If a pipeline using a LiteLights shader fails to compile, reports it on the settings row of the
 * feature that owns the pipeline ({@link PipelineOwners}). Where the shader stands in for vanilla's
 * or Sodium's, the pipeline is compiled again with the original shader, so a shader problem (a
 * driver quirk, a resource pack replacing an include) costs LiteLights' shading on that pipeline
 * and never the game. LiteLights' own pipelines (post passes, shadow casters) have no original;
 * their feature checks for a missing pipeline and stays off. Either way the feature is tried again
 * ({@link RenderFeatureStatus#compileFailed}), and every resource reload starts afresh.
 *
 * <p>Every compile is also timed for the start-up log ({@link StartupTrace}); the pipeline it
 * returns is the same.
 *
 * <p>Since 26.4 pipelines are compiled by the pipeline builder, once per subpass they are drawn in;
 * its asynchronous compile runs this one on the executor, so both are covered here.
 *
 * <p>While LiteLights is switched off (VulkanOnly), a pipeline that was built with LiteLights'
 * shaders before the backend was known (vanilla's and Sodium's, built as their classes load) is
 * compiled with its original shaders, so the game draws exactly as without LiteLights.
 */
@Mixin(PipelineBuilder.class)
abstract class PipelineBuilderMixin {
    @WrapMethod(method = "compilePipeline(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout$Subpass;Lcom/mojang/blaze3d/pipeline/ShaderSource;)Lcom/mojang/renderpearl/api/pipeline/CompiledRenderPipeline$Pending;")
    private CompiledRenderPipeline.Pending litelights$fallBackToOriginalShaders(RenderPipeline pipeline, RenderPassLayout.Subpass subpass,
        ShaderSource shaderSource, Operation<CompiledRenderPipeline.Pending> original) {
        if (VulkanOnly.switchedOff()) {
            // Pipelines built before the backend was known carry LiteLights' shaders; the game gets its own.
            RenderPipeline vanilla = PipelineVariants.fallbackFor(pipeline);
            return original.call(vanilla != null ? vanilla : pipeline, subpass, shaderSource);
        }
        long requested = System.nanoTime();
        CompiledRenderPipeline.Pending pending = original.call(pipeline, subpass, shaderSource);
        if (pending != CompiledRenderPipeline.Pending.NULL) {
            return StartupTrace.timed(pipeline, pending, requested);
        }
        RenderFeature owner = PipelineOwners.ownerOf(pipeline);
        if (owner == null) {
            return pending;
        }
        RenderPipeline fallback = PipelineVariants.fallbackFor(pipeline);
        RenderFeatureStatus.compileFailed(owner, "A LiteLights shader failed to compile (" + pipeline.getLocation() + "); see the log",
            fallback != null);
        if (fallback == null) {
            LiteLightsClient.LOG.error("Shader for {} failed to compile; {} is off", pipeline.getLocation(), owner);
            return pending;
        }
        LiteLightsClient.LOG.error("Shader for {} failed to compile; using the original shader", pipeline.getLocation());
        return ((PipelineBuilder) (Object) this).compilePipeline(fallback, subpass, shaderSource);
    }
}
