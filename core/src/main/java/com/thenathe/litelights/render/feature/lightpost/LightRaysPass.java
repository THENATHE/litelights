package com.thenathe.litelights.render.feature.lightpost;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.thenathe.litelights.render.RenderSettings;
import com.thenathe.litelights.render.api.RenderFeature;
import com.thenathe.litelights.render.api.RenderFeatureStatus;
import com.thenathe.litelights.render.frame.FrameClock;
import com.thenathe.litelights.render.frame.FrameState;
import com.thenathe.litelights.render.pipeline.GuardedRenderPass;
import com.thenathe.litelights.render.post.PostContext;
import com.thenathe.litelights.render.post.PostPass;
import com.thenathe.litelights.render.post.PostPipelines;
import com.thenathe.litelights.render.post.PostTexture;
import com.thenathe.litelights.render.post.TemporalResolve;
import com.thenathe.litelights.render.timing.AbTiming;
import java.nio.ByteBuffer;
import java.util.Optional;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;

/**
 * Sunbeams: each pixel of a texture at a quarter, half or the full screen resolution (Sunbeam
 * quality; Ultra also doubles the slices) walks its line of sight through slices at growing
 * distances, adding the sunlight the air scatters toward the camera where the sun shadow map lets
 * sunlight through. Under water the slices are closer together, the light is tinted and absorbed
 * with distance, and a moving wave pattern cuts it into shafts. The result is screen blended onto
 * the level (by the FXAA pass instead when FXAA is on) through a depth-aware upsample
 * (light_post/rays_composite.glsl), so beams don't spill across silhouettes.
 */
final class LightRaysPass implements PostPass {
    private static final RenderPipeline MARCH = PostPipelines.fullScreen("light_rays", "light_rays",
        PostPipelines.samplers("DepthSampler"), PostPipelines.HALF_FLOAT, 64).build();
    private static final RenderPipeline COMPOSITE = PostPipelines.fullScreen("light_rays_composite", "light_rays_composite",
        PostPipelines.samplers("RaysSampler", "DepthSampler"), PostPipelines.MAIN_TARGET_SCREEN, 32).build();

    /**
     * In air the slices reach as far as the sun shadow map does (fog098; they stopped at 72 blocks),
     * thirteen of them, so near beams keep the spacing ten had over 72 blocks at the default reach.
     */
    static final int AIR_SLICES = 13;
    private static final float AIR_FIRST_SLICE = 1.5f;
    /** The share of the shadow map's reach the farthest slice goes to: the map is reliable to there. */
    private static final float AIR_REACH_SHARE = 0.95f;
    static final int WATER_SLICES = 10;
    private static final float WATER_FIRST_SLICE = 0.75f;
    private static final float WATER_FARTHEST = 28.0f;
    /**
     * Beams that could add no more than this anywhere (linear light; about a sixth of one step of an
     * 8-bit colour once in sRGB) are not drawn. A long thunderstorm eases the beams toward nothing
     * without reaching it, and drawing them at a strength no pixel can show costs the full price.
     */
    static final float LEAST_VISIBLE = 5.0e-5f;

    private final LightPostFrame lightPost;
    private final FxaaPass fxaa;
    /** Made again only when the quality's resolution changes. */
    private PostTexture rays = new PostTexture("light rays", GpuFormat.RGBA16_FLOAT, RenderSettings.SunbeamQuality.MEDIUM.divisor());
    private int raysDivisor = RenderSettings.SunbeamQuality.MEDIUM.divisor();
    private final Vector4f slices = new Vector4f();
    private final Vector4f light = new Vector4f();
    private final Vector4f lightColour = new Vector4f();
    private final Vector4f medium = new Vector4f();
    private boolean drawnThisFrame;
    private boolean quickEdges;

    LightRaysPass(LightPostFrame lightPost, FxaaPass fxaa) {
        this.lightPost = lightPost;
        this.fxaa = fxaa;
    }

    @Override
    public void draw(PostContext context) {
        drawnThisFrame = false;
        boolean underwater = lightPost.underwater();
        RenderFeature feature = underwater ? RenderFeature.UNDERWATER_RAYS : RenderFeature.LIGHT_RAYS;
        float intensity = intensity(context.settings().lighting(), underwater) * lightPost.thunderClear();
        if (intensity <= 0.0f || !RenderFeatureStatus.mayRun(feature) || !lightPost.lightAllowed() || !lightPost.overworldSky()
            || lightPost.sunPower() <= 0.01f || (!underwater && (!lightPost.sunMap() || lightPost.cameraSkyLight() == 0))) {
            return;
        }
        try {
            RenderSettings.SunbeamQuality quality = context.settings().lighting().sunbeamQuality();
            setUp(context.frame(), underwater, intensity * lightPost.sunPower(), context.settings().shadows().reach(), quality.sliceFactor());
            if (brightestPossible(slices, light, medium, lightColour, underwater) < LEAST_VISIBLE) {
                return;
            }
            // The two quick settings (sunbeams-high-121), both off by default: off is the usual look.
            light.y = context.settings().lighting().sunbeamQuickShadows() ? 1.0f : 0.0f;
            quickEdges = context.settings().lighting().sunbeamQuickEdges();
            GpuTextureView target = texture(quality.divisor()).ensure(context.width(), context.height());
            // Every texel is written, so the texture needs no clear.
            try (RenderPass pass = GuardedRenderPass.open(() -> "LiteLights light rays", target, Optional.empty());
                 MemoryStack stack = MemoryStack.stackPush()) {
                pass.setPipeline(RenderSystem.getCompiledPipeline(MARCH, pass.activeSubpass()));
                context.bindUniforms(pass);
                pass.setUniform("DepthSampler", context.sceneDepth(), PostContext.nearestSampler());
                ByteBuffer push = stack.malloc(64);
                slices.get(0, push);
                light.get(16, push);
                medium.get(32, push);
                // The same texel size the composite gets, so both find a texel's centre alike.
                push.putFloat(48, 1.0f / rays.width());
                push.putFloat(52, 1.0f / rays.height());
                push.putFloat(56, interleaved(context, quality) ? 1.0f : 0.0f);
                push.putFloat(60, FrameClock.frameNumber() & 1);
                pass.pushConstants(push);
                pass.draw(3, 1, 0, 0);
            }
            drawnThisFrame = true;
            if (!fxaa.willRun(context.settings())) {
                composite(context);
            }
            RenderFeatureStatus.succeeded(feature);
        } catch (RuntimeException error) {
            drawnThisFrame = false;
            RenderFeatureStatus.failed(feature, error);
        }
    }

    /**
     * The interleaved walk (sunbeams-ultra-121, sunbeams-high-121), off: High and Ultra under a
     * temporal pass could walk one of each pair of their slices per pixel, the other in the pixels
     * beside them and in the next frame, at twice the weight, for about half the march. Compared in
     * one session against the full walk under TAA, what TAA settled on differed visibly: faint
     * streaks in the haze and patches of glow up to 10 to 25 levels lighter or darker, against
     * under 2 levels between two pictures of the full walk. So High and Ultra walk every slice, and
     * the interleave stays here behind the A/B switch {@code sunbeams.interleave}, which turns it on
     * (under a temporal pass only) for timing and for working out what TAA does with it.
     */
    private static boolean interleaved(PostContext context, RenderSettings.SunbeamQuality quality) {
        boolean fullResolution = quality == RenderSettings.SunbeamQuality.HIGH || quality == RenderSettings.SunbeamQuality.ULTRA;
        return fullResolution && AbTiming.flipped("sunbeams.interleave") && TemporalResolve.thisFrame(context.settings());
    }

    private PostTexture texture(int divisor) {
        if (divisor != raysDivisor) {
            rays.close();
            rays = new PostTexture("light rays", GpuFormat.RGBA16_FLOAT, divisor);
            raysDivisor = divisor;
        }
        return rays;
    }

    private static float intensity(RenderSettings.Lighting lighting, boolean underwater) {
        if (underwater) {
            return lighting.underwaterSunbeams() ? lighting.underwaterSunbeamStrength() : 0.0f;
        }
        return lighting.sunbeams() ? lighting.sunbeamStrength() : 0.0f;
    }

    /**
     * Slice spacing, light colour and the medium. In air the beams are faint and scatter mostly
     * forward, strongest near dawn and dusk when the sun is low; under water they are denser, blue
     * green, fade with distance and scatter more evenly.
     */
    private void setUp(FrameState frame, boolean underwater, float strength, int shadowDistance, int sliceFactor) {
        // More slices split the same air more finely: each adds its own stretch, so the sum keeps
        // its brightness.
        if (underwater) {
            int count = WATER_SLICES * sliceFactor;
            float ratio = (float) Math.pow(WATER_FARTHEST / WATER_FIRST_SLICE, 1.0 / count);
            slices.set(count, WATER_FIRST_SLICE, ratio, WATER_FARTHEST);
            light.set(0.015f * strength, 0.0f, 0.0f, 0.45f);
            lightColour.set(frame.sunColor.x * 0.55f, frame.sunColor.y * 0.9f, frame.sunColor.z, 0.0f);
            medium.set(1.0f, 0.07f, 1.0f, 0.35f);
            return;
        }
        float farthest = shadowDistance * AIR_REACH_SHARE;
        int count = AIR_SLICES * sliceFactor;
        float ratio = (float) Math.pow(farthest / AIR_FIRST_SLICE, 1.0 / count);
        slices.set(count, AIR_FIRST_SLICE, ratio, farthest);
        // A low sun lights a longer path of air and makes the beams stand out against the shade.
        float lowSun = 1.0f - Math.clamp(frame.sunDirection.w, 0.0f, 1.0f);
        light.set(0.006f * strength * (0.45f + 0.55f * lowSun), 0.0f, 0.0f, 0.65f);
        lightColour.set(frame.sunColor.x, frame.sunColor.y, frame.sunColor.z, 0.0f);
        medium.set(1.0f, 0.0f, 0.0f, 0.05f);
    }

    /**
     * The most the beams could add to any pixel with these values, as linear light: every slice
     * lit, the pattern at its brightest and the scattering at its strongest (looking straight down
     * the light), over the whole reach of the slices. The composite adds the light colour times the
     * scattered sum, never more.
     */
    static float brightestPossible(Vector4f slices, Vector4f light, Vector4f medium, Vector4f lightColour, boolean underwater) {
        float g = light.w;
        float forward = (1.0f - g * g) / (12.566f * (1.0f - g) * (1.0f - g) * (1.0f - g));
        float scatter = forward + (0.08f - forward) * medium.w;
        float pattern = underwater ? 7.0f : 1.45f;
        float colour = Math.max(lightColour.x, Math.max(lightColour.y, lightColour.z));
        return colour * light.x * scatter * medium.x * pattern * slices.w;
    }

    private void composite(PostContext context) {
        try (RenderPass pass = context.openFullScreen(() -> "LiteLights light rays composite", COMPOSITE, context.sceneColor());
             MemoryStack stack = MemoryStack.stackPush()) {
            pass.setUniform("RaysSampler", rays.view(), PostContext.nearestSampler());
            pass.setUniform("DepthSampler", context.sceneDepth(), PostContext.nearestSampler());
            ByteBuffer push = stack.malloc(32);
            push.putFloat(0, 1.0f / rays.width());
            push.putFloat(4, 1.0f / rays.height());
            push.putFloat(8, shadeGate() ? 1.0f : 0.0f);
            push.putFloat(12, quickEdges ? 1.0f : 0.0f);
            lightColour.get(16, push);
            pass.pushConstants(push);
            pass.draw(3, 1, 0, 0);
        }
    }

    /** In air, rays show only along view lines that pass through shade (see light_rays.fsh). */
    boolean shadeGate() {
        return !lightPost.underwater();
    }

    /** Quick sunbeam edges: blend the rays in with the plain filter (light_post/rays_composite.glsl). */
    boolean quickEdges() {
        return quickEdges;
    }

    /** Light rays were drawn this frame and still need adding to the level (by FXAA). */
    boolean drawnThisFrame() {
        return drawnThisFrame;
    }

    GpuTextureView raysView() {
        return rays.view();
    }

    /** The colour the scattered light takes when added to the level. */
    Vector4f lightColour() {
        return lightColour;
    }

    int raysWidth() {
        return rays.width();
    }

    int raysHeight() {
        return rays.height();
    }

    static RenderPipeline[] pipelines() {
        return new RenderPipeline[] {MARCH, COMPOSITE};
    }
}
