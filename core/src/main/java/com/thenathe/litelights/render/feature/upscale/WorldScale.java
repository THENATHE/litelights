package com.thenathe.litelights.render.feature.upscale;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.thenathe.litelights.LiteLightsClient;
import com.thenathe.litelights.render.RenderSettings;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.GameRenderState;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * The world's render scale (docs/FSR-DESIGN.md, "The render scale"). While the level is drawn and
 * the post chain's world stage runs, {@code GameRenderer.mainRenderTarget()} answers with a target
 * of the render size instead of the window's ({@code mixin.render.GameRendererScaleMixin}), so
 * vanilla's level, Improved Transparency's targets and every LiteLights pass that sizes itself from
 * the main target or the post context draw at the render size. The {@code UPSCALE} slot then brings
 * the picture up into the window's target, and the redirect ends: the hand, the final stage, vanilla's
 * post effects, the HUD and screenshots see the window's target as before. GameRenderer reads its own
 * field for the hand and the HUD, so they never see the redirect.
 *
 * <p>With Upscaling off, or nothing to scale, nothing is redirected, made or drawn: the frame is the
 * same as without this class.
 */
public final class WorldScale {
    private static final WorldScale INSTANCE = new WorldScale();
    /** Seconds the render-size target is kept once unused, so an A/B run flipping the row keeps it. */
    private static final long RELEASE_AFTER_NANOS = 10_000_000_000L;

    private @Nullable TextureTarget scaled;
    /**
     * Vanilla's glowing-entity outline at the render size, while FSR 3 draws the world: drawn with the
     * level's jittered projection, it has to go through FSR 3 like the rest of the level, so it is
     * blended into the render-size target before the upscale instead of into the window's after it.
     */
    private @Nullable TextureTarget scaledOutline;
    /** Whether this frame's outline was blended into the render-size target (vanilla's own blit is skipped then). */
    private boolean outlineBlended;
    /** The target {@code mainRenderTarget()} answers with right now, or null for the window's own. */
    private volatile @Nullable RenderTarget redirect;
    private @Nullable RenderTarget windowTarget;
    private RenderSettings.Upscaling mode = RenderSettings.Upscaling.OFF;
    private float sharpness;
    /** FSR 1 at 100 %: nothing to upscale, but RCAS still sharpens the window's picture. */
    private boolean sharpenOnly;
    private long lastUsedNanos;

    private WorldScale() {
    }

    public static WorldScale get() {
        return INSTANCE;
    }

    /**
     * What {@code GameRenderer.mainRenderTarget()} returns: the render-size target while the world
     * draws at the render scale, otherwise {@code original}. One field read when off.
     */
    public static RenderTarget mainTarget(RenderTarget original) {
        RenderTarget target = INSTANCE.redirect;
        return target != null ? target : original;
    }

    /** First thing in a frame: a redirect left over from a frame that didn't finish is dropped. */
    public void frameStarting() {
        redirect = null;
        outlineBlended = false;
        if (scaled != null && System.nanoTime() - lastUsedNanos > RELEASE_AFTER_NANOS) {
            scaled.destroyBuffers();
            scaled = null;
            if (scaledOutline != null) {
                scaledOutline.destroyBuffers();
                scaledOutline = null;
            }
        }
    }

    /**
     * What LevelRenderer draws its glowing-entity outline into: the render-size outline target while
     * FSR 3 draws the world at the render scale, otherwise {@code original}, the window-size one.
     */
    public static RenderTarget outlineTarget(RenderTarget original) {
        if (INSTANCE.redirect == null || INSTANCE.mode != RenderSettings.Upscaling.FSR3) {
            return original;
        }
        RenderTarget scaledTarget = INSTANCE.redirect;
        TextureTarget outline = INSTANCE.scaledOutline;
        if (outline == null) {
            outline = new TextureTarget("LiteLights render scale outline", scaledTarget.width, scaledTarget.height, GpuFormat.RGBA8_UNORM, null);
            INSTANCE.scaledOutline = outline;
        } else if (outline.width != scaledTarget.width || outline.height != scaledTarget.height) {
            outline.resize(scaledTarget.width, scaledTarget.height);
        }
        return outline;
    }

    /**
     * Blends this frame's glowing-entity outline into the render-size target, as vanilla's
     * blitEntityOutline would into the window's, when FSR 3 drew it at the render size. Before the
     * upscale; {@code drawnThisFrame} is vanilla's flag for whether any outline was drawn.
     */
    public void blendOutline(boolean drawnThisFrame) {
        RenderTarget target = redirect;
        if (!drawnThisFrame || target == null || mode != RenderSettings.Upscaling.FSR3 || scaledOutline == null) {
            return;
        }
        scaledOutline.blitAndBlendToTexture(target.getColorTextureView(), target.getDepthTextureView());
        outlineBlended = true;
    }

    /** Whether vanilla's own outline blit, into the window's target after the level, is to be skipped this frame. */
    public boolean outlineBlended() {
        return outlineBlended;
    }

    /**
     * Just before the level is drawn: decides whether this frame draws at the render scale and, if
     * so, readies and clears the render-size target and starts the redirect. Called before anything
     * of the frame reads the main target's size.
     */
    public void beginLevel(GameRenderer gameRenderer, RenderSettings settings) {
        redirect = null;
        sharpenOnly = false;
        mode = settings.general().upscaling();
        sharpness = settings.general().sharpness();
        if (mode == RenderSettings.Upscaling.OFF) {
            return;
        }
        GameRenderState state = gameRenderer.gameRenderState();
        // A panorama, and vanilla's post effects (they read the level's depth from the window's
        // target), draw at the window's size.
        if (state.levelRenderState.cameraRenderState.isPanoramicMode || !state.requestedPostEffects.isEmpty()) {
            return;
        }
        RenderTarget window = gameRenderer.mainRenderTarget();
        int width = RenderScale.renderSize(window.width, settings.general().renderScale());
        int height = RenderScale.renderSize(window.height, settings.general().renderScale());
        // FSR 3 runs at 100 % too, as AMD's native anti-aliasing.
        if (width == window.width && height == window.height && mode != RenderSettings.Upscaling.FSR3) {
            sharpenOnly = mode == RenderSettings.Upscaling.FSR1 && sharpness > 0.0f;
            return;
        }
        try {
            TextureTarget target = ensureTarget(width, height);
            GpuTexture colour = target.getColorTexture();
            GpuTexture depth = target.getDepthTexture();
            Vector4f clear = state.guiRenderState.clearColorOverride;
            // As GameRenderer clears the window's target at the start of the frame: reversed depth, 0 is far.
            RenderSystem.getDevice().createCommandEncoder().clearColorAndDepthTextures(colour, clear, depth, 0.0);
            windowTarget = window;
            redirect = target;
            lastUsedNanos = System.nanoTime();
        } catch (RuntimeException failure) {
            LiteLightsClient.LOG.error("The render scale's target couldn't be made; drawing at the window's size", failure);
            redirect = null;
        }
    }

    /**
     * The LOD bias the world's textures are read with this frame: AMD's for FSR 3 (log2 of render over
     * window, less one), so the accumulated picture keeps the window's texture detail; 0 otherwise,
     * FSR 1 and Bilinear included (a spatial upscale can't resolve the extra shimmer).
     */
    public float mipBias() {
        RenderTarget target = redirect;
        if (target == null || windowTarget == null || mode != RenderSettings.Upscaling.FSR3) {
            return 0.0f;
        }
        return RenderScale.mipBias(target.width, windowTarget.width, true);
    }

    /** Whether the world is being drawn at the render scale this frame and not yet brought up. */
    public boolean scaling() {
        return redirect != null;
    }

    /** The render-size target this frame draws into, while {@link #scaling()}. */
    public RenderTarget scaledTarget() {
        if (redirect == null) {
            throw new IllegalStateException("not scaling");
        }
        return redirect;
    }

    /** The window's own target, while {@link #scaling()}. */
    public RenderTarget windowTarget() {
        if (windowTarget == null) {
            throw new IllegalStateException("not scaling");
        }
        return windowTarget;
    }

    public RenderSettings.Upscaling mode() {
        return mode;
    }

    /** RCAS's sharpness this frame, 0 (no RCAS) to 1. */
    public float sharpness() {
        return sharpness;
    }

    /** FSR 1 at 100 %: the world is at the window's size, and only RCAS runs. */
    public boolean sharpenOnly() {
        return sharpenOnly;
    }

    /** The picture is in the window's target: everything from here on draws at the window's size. */
    public void endScaling() {
        redirect = null;
        windowTarget = null;
    }

    private TextureTarget ensureTarget(int width, int height) {
        if (scaled == null) {
            scaled = new TextureTarget("LiteLights render scale", width, height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT);
        } else if (scaled.width != width || scaled.height != height) {
            scaled.resize(width, height);
        }
        return scaled;
    }
}
