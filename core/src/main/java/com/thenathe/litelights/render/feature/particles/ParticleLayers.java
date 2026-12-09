package com.thenathe.litelights.render.feature.particles;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.BlendOp;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.thenathe.litelights.LiteLightsClient;
import com.thenathe.litelights.render.api.RenderFeature;
import com.thenathe.litelights.render.pipeline.OitVariants;
import com.thenathe.litelights.render.pipeline.PipelineOwners;
import com.thenathe.litelights.render.post.PostPipelines;
import java.util.function.Function;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * The layers LiteLights' particles draw in. Translucent is vanilla's own translucent particle
 * layer. Glow adds light instead of covering what is behind (fireflies, embers, wisps): vanilla's
 * particle shader with additive blending and no depth writes, plus its Improved Transparency set,
 * built like vanilla's lightning, which glows the same way.
 *
 * <p>Fire's decals (burn marks and ember veins) lie on block faces. Their layers are solid ones, so
 * vanilla's particle renderer draws them in the solid phase right after the solid terrain, never through
 * Improved Transparency: the ember veins have to reach the main target's alpha, where bloom's
 * emissive mask is.
 */
final class ParticleLayers {
    static final SingleQuadParticle.Layer TRANSLUCENT = SingleQuadParticle.Layer.TRANSLUCENT;

    private static final OitVariants GLOW_PIPELINES = OitVariants.build(LiteLightsClient.id("pipeline/glow_particle"),
        () -> vanillaParticleShader(),
        plain -> plain.withBindGroupLayout(BindGroupLayouts.SAMPLER2)
            .withColorTargetState(new ColorTargetState(PostPipelines.ADD_KEEP_ALPHA))
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false)),
        oit -> oit.withShaderDefine("OIT_ADDITIVE"),
        accumulate -> accumulate.withBindGroupLayout(BindGroupLayouts.SAMPLER2));

    static final SingleQuadParticle.Layer GLOW = new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_PARTICLES, GLOW_PIPELINES);

    /**
     * LiteLights' own plain particles (rain, splashes, drips, smoke, leaves): vanilla's particle shader
     * and blending, without depth writes and leaving the target's alpha alone. Vanilla's translucent
     * layer writes depth for the whole of each quad's drawn texels, so whatever is drawn later and
     * farther away was cut out behind every raindrop: the mist (drawn from the scene's depth after the
     * level) showed a hole round each streak, as smoke did in the clouds.
     */
    private static final BlendFunction BLEND_KEEP_ALPHA = new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA,
        BlendFactor.ZERO, BlendFactor.ONE);

    private static final OitVariants BLENDED_PIPELINES = OitVariants.build(LiteLightsClient.id("pipeline/blended_particle"),
        () -> vanillaParticleShader(),
        plain -> plain.withBindGroupLayout(BindGroupLayouts.SAMPLER2)
            .withColorTargetState(new ColorTargetState(BLEND_KEEP_ALPHA))
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false)),
        OitVariants.nothing(),
        accumulate -> accumulate.withBindGroupLayout(BindGroupLayouts.SAMPLER2));

    static final SingleQuadParticle.Layer BLENDED = new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_PARTICLES, BLENDED_PIPELINES);

    /**
     * Soft puffs (mist, haze, dust clouds): LiteLights' own particle shader, which keeps faint
     * edges that vanilla's 10 % cut-off would square off. Blended over what is behind without
     * writing depth, so puffs never cut each other, and leaving the target's alpha alone.
     */
    private static final BlendFunction OVER_KEEP_ALPHA = new BlendFunction(BlendFactor.SRC_ALPHA, BlendFactor.ONE_MINUS_SRC_ALPHA,
        BlendFactor.ZERO, BlendFactor.ONE);
    private static final Identifier SOFT_SHADER = LiteLightsClient.id("particle/soft");

    private static final OitVariants SOFT_PIPELINES = OitVariants.build(LiteLightsClient.id("pipeline/soft_particle"),
        () -> ownParticleShader(SOFT_SHADER),
        ParticleLayers::blendedOver, OitVariants.nothing(), OitVariants.nothing());

    static final SingleQuadParticle.Layer SOFT = new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_PARTICLES, SOFT_PIPELINES);

    /**
     * The haze kinds' classic billboards (Mist style: Classic billboards): the soft shader with
     * LITE_HAZE, which fades them out against the opaque scene's distance (HazeDepth) and breaks
     * them up with the drifting world-space noise. A layer of their own, so snow and sand grains
     * keep the plain soft shader.
     */
    private static final OitVariants HAZE_BILLBOARD_PIPELINES = OitVariants.build(LiteLightsClient.id("pipeline/haze_billboard"),
        () -> ownParticleShader(SOFT_SHADER).withBindGroupLayout(HazeDepth.LAYOUT).withShaderDefine("LITE_HAZE"),
        ParticleLayers::blendedOver, OitVariants.nothing(), OitVariants.nothing());

    static final SingleQuadParticle.Layer HAZE_BILLBOARD = new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_PARTICLES,
        HAZE_BILLBOARD_PIPELINES);

    /**
     * 3D haze puffs (Mist style: 3D puffs, the default): particle/puff traces each puff's ellipsoid
     * against the opaque scene's distance (HazeDepth). Blended like the soft layer; no culling, as the
     * vertex shader builds the proxy quad.
     */
    private static final Identifier PUFF_SHADER = LiteLightsClient.id("particle/puff");

    private static final OitVariants PUFF_PIPELINES = OitVariants.build(LiteLightsClient.id("pipeline/haze_puff"),
        () -> ownParticleShader(PUFF_SHADER).withBindGroupLayout(HazeDepth.LAYOUT).withCull(false),
        ParticleLayers::blendedOver, OitVariants.nothing(), OitVariants.nothing());

    static final SingleQuadParticle.Layer PUFF = new SingleQuadParticle.Layer(true, TextureAtlas.LOCATION_PARTICLES, PUFF_PIPELINES);

    /**
     * Burn marks: the soft shader blended over the face (lit by the lightmap, faint edges kept),
     * without culling or depth writes. Lies a hair above the face, so the depth test keeps it there.
     */
    private static final RenderPipeline BURN_MARK_PIPELINE = RenderPipeline.builder()
        .withBindGroupLayout(BindGroupLayouts.GLOBALS)
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withBindGroupLayout(BindGroupLayouts.FOG)
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER2)
        .withLocation(LiteLightsClient.id("pipeline/burn_mark"))
        .withVertexShader(SOFT_SHADER)
        .withFragmentShader(SOFT_SHADER)
        .withVertexBinding(0, DefaultVertexFormat.PARTICLE)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withCull(false)
        .withColorTargetState(new ColorTargetState(OVER_KEEP_ALPHA))
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
        .build();

    static final SingleQuadParticle.Layer BURN_MARK = new SingleQuadParticle.Layer(false, TextureAtlas.LOCATION_PARTICLES, onlyPlain(BURN_MARK_PIPELINE));

    /**
     * Ember veins add their colour, and the lower of the two alphas stays: the shader writes bloom's
     * emissive mark there (a low alpha), or 1 where it marks nothing, which keeps what was there.
     */
    private static final BlendFunction ADD_MARK_EMISSIVE = new BlendFunction(BlendFactor.ONE, BlendFactor.ONE, BlendOp.ADD,
        BlendFactor.ONE, BlendFactor.ONE, BlendOp.MIN);
    private static final Identifier EMBER_VEIN_SHADER = LiteLightsClient.id("particle/ember_vein");

    private static final RenderPipeline EMBER_VEIN_PIPELINE = RenderPipeline.builder()
        .withBindGroupLayout(BindGroupLayouts.GLOBALS)
        .withBindGroupLayout(BindGroupLayouts.PROJECTION)
        .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
        .withBindGroupLayout(BindGroupLayouts.FOG)
        .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER2)
        .withLocation(LiteLightsClient.id("pipeline/ember_vein"))
        .withVertexShader(EMBER_VEIN_SHADER)
        .withFragmentShader(EMBER_VEIN_SHADER)
        .withVertexBinding(0, DefaultVertexFormat.PARTICLE)
        .withPrimitiveTopology(PrimitiveTopology.QUADS)
        .withCull(false)
        .withColorTargetState(new ColorTargetState(ADD_MARK_EMISSIVE))
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
        .build();

    static final SingleQuadParticle.Layer EMBER_VEIN = new SingleQuadParticle.Layer(false, TextureAtlas.LOCATION_PARTICLES, onlyPlain(EMBER_VEIN_PIPELINE));

    private ParticleLayers() {
    }

    /** Vanilla's particle shader; the lightmap is bound only where it reads it (not in the alpha-only OIT stages). */
    private static RenderPipeline.Builder vanillaParticleShader() {
        return RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
            .withVertexShader("core/particle")
            .withFragmentShader("core/particle")
            .withVertexBinding(0, DefaultVertexFormat.PARTICLE)
            .withPrimitiveTopology(PrimitiveTopology.QUADS);
    }

    /** LiteLights' own particle shaders, which light by the lightmap in every stage. */
    private static RenderPipeline.Builder ownParticleShader(Identifier shader) {
        return RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
            .withBindGroupLayout(BindGroupLayouts.SAMPLER0_SAMPLER2)
            .withVertexShader(shader)
            .withFragmentShader(shader)
            .withVertexBinding(0, DefaultVertexFormat.PARTICLE)
            .withPrimitiveTopology(PrimitiveTopology.QUADS);
    }

    private static void blendedOver(RenderPipeline.Builder plain) {
        plain.withColorTargetState(new ColorTargetState(OVER_KEEP_ALPHA))
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false));
    }

    /** A solid layer's pipeline: drawn only outside Improved Transparency. */
    private static Function<@Nullable OitStage, @Nullable RenderPipeline> onlyPlain(RenderPipeline pipeline) {
        return stage -> stage == null ? pipeline : null;
    }

    /** These shaders are LiteLights' own: a compile failure greys out the particle rows, not shading. */
    static void claimPipelines() {
        PipelineOwners.claim(RenderFeature.PARTICLES, SOFT_PIPELINES.all());
        PipelineOwners.claim(RenderFeature.PARTICLES, HAZE_BILLBOARD_PIPELINES.all());
        PipelineOwners.claim(RenderFeature.PARTICLES, PUFF_PIPELINES.all());
        PipelineOwners.claim(RenderFeature.PARTICLES, BURN_MARK_PIPELINE, EMBER_VEIN_PIPELINE);
        HazeDepth.claimPipelines();
    }

    static SingleQuadParticle.Layer of(ParticleKind.Layer layer) {
        return switch (layer) {
            case GLOW -> GLOW;
            case SOFT -> SOFT;
            case TRANSLUCENT -> BLENDED;
        };
    }
}
