package com.thenathe.litelights.render.feature.upscale;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.thenathe.litelights.mixin.render.LevelRendererOutlineAccessor;
import com.thenathe.litelights.render.LiteLightsRenderer;
import com.thenathe.litelights.render.RenderSettings;
import com.thenathe.litelights.render.api.LiteRenderEvents;
import com.thenathe.litelights.render.api.RenderFeature;
import com.thenathe.litelights.render.api.RenderFeatureStatus;
import com.thenathe.litelights.render.feature.water.WaterRenderer;
import com.thenathe.litelights.render.frame.FrameState;
import com.thenathe.litelights.render.pipeline.PipelineOwners;
import com.thenathe.litelights.render.post.LitePostChain;
import com.thenathe.litelights.render.post.PostContext;
import com.thenathe.litelights.render.post.PostPass;
import com.thenathe.litelights.render.post.PostPipelines;
import com.thenathe.litelights.render.post.PostSlot;
import com.thenathe.litelights.render.post.TemporalResolve;
import java.util.Objects;
import net.minecraft.client.Minecraft;
import org.joml.Vector3d;
import org.jspecify.annotations.Nullable;

/**
 * The {@code UPSCALE} slot: brings the world's picture from the render-size target into the
 * window's (docs/FSR-DESIGN.md) and ends the render scale's redirect ({@link WorldScale}). Runs only
 * when the world was drawn at the render scale this frame; otherwise it returns at once.
 *
 * <p>If the upscale fails, or the world stage didn't reach the slot, the picture is still brought up
 * with the plain bilinear pass, so the window never shows last frame's or an empty picture.
 */
public final class Upscaler implements PostPass {
    private static final Upscaler INSTANCE = new Upscaler();

    private final Fsr1Upscaler fsr1 = new Fsr1Upscaler();
    private final Fsr3Upscaler fsr3 = new Fsr3Upscaler();
    /** Whether the level's projection carries FSR 3's jitter (set at the end of each FSR 3 frame for the next). */
    private boolean fsr3Jittering;
    private final Vector3d lastCamera = new Vector3d();
    private @Nullable Object lastLevel;
    private RenderSettings.@Nullable General lastGeneral;

    static final RenderPipeline BILINEAR = PostPipelines.fullScreen("upscale_bilinear", "upscale/bilinear",
        PostPipelines.samplers("InputSampler"), PostPipelines.MAIN_TARGET, 0).build();

    private Upscaler() {
    }

    public static Upscaler get() {
        return INSTANCE;
    }

    /** Installs the pass and its safety net. Called once from the client entrypoint, after the post chain. */
    public void register() {
        PipelineOwners.claim(RenderFeature.UPSCALING, BILINEAR);
        PipelineOwners.claim(RenderFeature.UPSCALING, Fsr1Upscaler.pipelines());
        PipelineOwners.claim(RenderFeature.UPSCALING, Fsr3Upscaler.pipelines());
        LitePostChain.register(PostSlot.UPSCALE, this);
        // FSR 3 accumulates this frame with the ones before it, after the light rays, as TAA does:
        // asked during the world stage, when the render scale for the frame is already decided.
        TemporalResolve.register(settings -> {
            WorldScale scale = WorldScale.get();
            return settings.general().fsr3() && scale.scaling() && scale.mode() == RenderSettings.Upscaling.FSR3
                && RenderFeatureStatus.mayRun(RenderFeature.UPSCALING);
        });
        // After the post chain's world stage (registered before this): a world stage that never
        // reached the slot still gets its picture into the window's target.
        LiteRenderEvents.AFTER_LEVEL.register((target, frame) -> bringUpIfStillScaling());
    }

    @Override
    public void draw(PostContext context) {
        WorldScale scale = WorldScale.get();
        if (scale.mode() != RenderSettings.Upscaling.FSR3 || !scale.scaling()) {
            stopFsr3Jitter();
        }
        if (!scale.scaling()) {
            if (scale.sharpenOnly()) {
                sharpenInPlace(context, scale.sharpness());
            }
            return;
        }
        RenderTarget from = scale.scaledTarget();
        RenderTarget to = scale.windowTarget();
        try {
            switch (scale.mode()) {
                case FSR1 -> fsr1.draw(context, colour(from), from.width, from.height, colour(to), to.width, to.height,
                    scale.sharpness() > 0.0f ? scale.sharpness() : -1.0f);
                case FSR3 -> drawFsr3(context, from, to, scale.sharpness());
                default -> bilinear(context, from, to);
            }
            RenderFeatureStatus.succeeded(RenderFeature.UPSCALING);
        } catch (RuntimeException error) {
            stopFsr3Jitter();
            RenderFeatureStatus.failed(RenderFeature.UPSCALING, error);
            // The picture still has to reach the window.
            bilinear(context, from, to);
        } finally {
            scale.endScaling();
        }
        // The world stage's last passes (the heat shimmer) draw at the window's size, after FSR 3's
        // history is written, reading the level's depth at the render size.
        GpuTextureView levelDepth = from.getDepthTextureView();
        if (levelDepth != null) {
            context.continueAt(to, levelDepth);
        }
    }

    /**
     * FSR 3 from the render-size target into the window's, then the jitter the next frame's level is
     * drawn with (AMD's sequence, in render pixels, through the same seam TAA uses).
     */
    private void drawFsr3(PostContext context, RenderTarget from, RenderTarget to, float sharpness) {
        // The glowing-entity outline was drawn at the render size with the jittered projection: into
        // the picture before FSR 3, so its jitter is resolved with the rest.
        WorldScale.get().blendOutline(((LevelRendererOutlineAccessor) Minecraft.getInstance().levelRenderer).litelights$rendersEntityOutline());
        GpuTextureView depth = Objects.requireNonNull(from.getDepthTextureView(), "render-size target has no depth");
        // Water's copy of the opaque scene, when it took one this frame (it is let go after the world stage).
        GpuTextureView opaque = WaterRenderer.get().opaqueSceneColor();
        Fsr3Upscaler.Inputs inputs = new Fsr3Upscaler.Inputs(colour(from), depth, opaque, null);
        fsr3.draw(context, inputs, from.width, from.height, colour(to), to.width, to.height, followsOn(context),
            sharpness > 0.0f ? sharpness : -1.0f);
        Fsr3Frame frame = fsr3.frame();
        LiteLightsRenderer.get().projection().setJitter(frame.jitterX(), frame.jitterY(), from.width, from.height);
        fsr3Jittering = true;
    }

    /** Whether this frame continues the last one FSR 3 drew ({@link Fsr3History}). Remembers this frame's for the next. */
    private boolean followsOn(PostContext context) {
        FrameState state = context.frame();
        double cameraX = state.cameraBlockX + state.cameraFraction.x;
        double cameraY = state.cameraBlockY + state.cameraFraction.y;
        double cameraZ = state.cameraBlockZ + state.cameraFraction.z;
        Object level = Minecraft.getInstance().level;
        RenderSettings.General general = context.settings().general();
        boolean followsOn = Fsr3History.continues(fsr3Jittering, level == lastLevel,
            lastCamera.distance(cameraX, cameraY, cameraZ), lastGeneral, general);
        lastLevel = level;
        lastGeneral = general;
        lastCamera.set(cameraX, cameraY, cameraZ);
        return followsOn;
    }

    private void stopFsr3Jitter() {
        if (fsr3Jittering) {
            LiteLightsRenderer.get().projection().setJitter(0.0f, 0.0f, 1, 1);
            fsr3Jittering = false;
            fsr3.reset();
        }
    }

    /** The world was left: nothing of it is kept. */
    public void onWorldLeft() {
        lastLevel = null;
        stopFsr3Jitter();
    }

    private void bringUpIfStillScaling() {
        WorldScale scale = WorldScale.get();
        if (!scale.scaling()) {
            return;
        }
        try {
            PostContext context = LitePostChain.context();
            bilinear(context, scale.scaledTarget(), scale.windowTarget());
        } catch (RuntimeException error) {
            RenderFeatureStatus.failed(RenderFeature.UPSCALING, error);
        } finally {
            scale.endScaling();
        }
    }

    /** FSR 1 at 100 %: RCAS alone, from a copy of the window's picture back into it. */
    private void sharpenInPlace(PostContext context, float sharpness) {
        try {
            fsr1.sharpen(context, context.copyOfScene(), context.sceneColor(), sharpness);
            RenderFeatureStatus.succeeded(RenderFeature.UPSCALING);
        } catch (RuntimeException error) {
            RenderFeatureStatus.failed(RenderFeature.UPSCALING, error);
        }
    }

    private static GpuTextureView colour(RenderTarget target) {
        return Objects.requireNonNull(target.getColorTextureView(), "target has no colour");
    }

    static void bilinear(PostContext context, RenderTarget from, RenderTarget to) {
        GpuTextureView source = colour(from);
        GpuTextureView target = colour(to);
        try (RenderPass pass = context.openFullScreen(() -> "LiteLights upscale (bilinear)", BILINEAR, target)) {
            pass.setUniform("InputSampler", source, PostContext.linearSampler());
            pass.draw(3, 1, 0, 0);
        }
    }
}
