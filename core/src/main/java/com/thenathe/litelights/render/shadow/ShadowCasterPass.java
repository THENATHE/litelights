package com.thenathe.litelights.render.shadow;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.frontend.FrontendRenderPipeline;
import com.thenathe.litelights.render.pipeline.FilteringRenderPass;
import com.thenathe.litelights.render.pipeline.PipelineVariants;
import com.thenathe.litelights.render.timing.AbTiming;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * A render pass that turns the game's own entity draws into shadow-caster draws. Entities are
 * drawn by replaying the frame's prepared feature groups into this pass: every pipeline they set is
 * swapped for its depth-only variant, and draws with pipelines that cast no shadow (name tags, blob
 * shadows, beams) are dropped. Uniforms LiteLights sets for the shadow view (the light's
 * projection) can't be overwritten by the replayed draws.
 */
public final class ShadowCasterPass extends FilteringRenderPass {
    /** A/B switch: side B looks each pipeline's caster variant up afresh and lets every draw bind LiteLights' uniforms again, as 1.1.9 did. */
    public static final String PLAIN_REPLAY = "shadows.mob_replay_plain";
    /** Keeps the caster-variant cache from growing past this across resource reloads (each makes new compiled pipelines). */
    private static final int MOST_REMEMBERED = 1024;
    private static final Object NO_VARIANT = new Object();

    private final Set<String> lockedUniforms = new HashSet<>();
    /** Each compiled pipeline met so far and its caster variant, or NO_VARIANT. */
    private final Map<CompiledRenderPipeline, Object> variants = new IdentityHashMap<>();
    private boolean plainReplay;

    /**
     * Whether {@code pass} is a caster replay, whose draws need none of LiteLights' uniforms bound
     * again: the pass got them once, as the casters need them, before the replay started.
     */
    public static boolean skipsDefaultBindings(RenderPass pass) {
        return pass instanceof ShadowCasterPass caster && !caster.plainReplay;
    }

    /** Starts replaying into a pass, with no uniform locked; one instance serves every frame. */
    void start(RenderPass delegate) {
        begin(delegate);
        lockedUniforms.clear();
        plainReplay = AbTiming.flipped(PLAIN_REPLAY);
    }

    /** Sets a uniform that the replayed draws may not change. */
    void lockUniform(String name, GpuBufferSlice value) {
        target().setUniform(name, value);
        lockedUniforms.add(name);
    }

    @Override
    protected @Nullable CompiledRenderPipeline replacementFor(CompiledRenderPipeline pipeline) {
        RenderPipeline variant;
        if (plainReplay) {
            variant = findVariant(pipeline);
        } else {
            Object known = variants.get(pipeline);
            if (known == null) {
                if (variants.size() >= MOST_REMEMBERED) {
                    variants.clear();
                }
                variant = findVariant(pipeline);
                variants.put(pipeline, variant == null ? NO_VARIANT : variant);
            } else {
                variant = known == NO_VARIANT ? null : (RenderPipeline) known;
            }
        }
        if (variant == null && MobShadowMap.recordingForQa()) {
            MobShadowMap.noteForQa("no caster for " + (pipeline instanceof FrontendRenderPipeline frontend ? frontend.name() : pipeline));
        }
        // Compiled afresh after a resource reload, so asked for each time; a map lookup.
        return variant == null ? null : RenderSystem.getCompiledPipelineNullable(variant, targetSubpass());
    }

    private static @Nullable RenderPipeline findVariant(CompiledRenderPipeline pipeline) {
        if (!(pipeline instanceof FrontendRenderPipeline frontend)) {
            return null;
        }
        RenderPipeline source = PipelineVariants.sourceOf(frontend, HOST_SUBPASS);
        return source == null ? null : PipelineVariants.casterVariant(source);
    }

    @Override
    public void setUniform(String name, @Nullable GpuTextureView textureView, @Nullable GpuSampler sampler) {
        if (!lockedUniforms.contains(name)) {
            super.setUniform(name, textureView, sampler);
        }
    }

    @Override
    public void setUniform(String name, GpuBuffer value) {
        if (!lockedUniforms.contains(name)) {
            super.setUniform(name, value);
        }
    }

    @Override
    public void setUniform(String name, GpuBufferSlice value) {
        if (!lockedUniforms.contains(name)) {
            super.setUniform(name, value);
        }
    }

    @Override
    public void close() {
        target().close();
    }
}
