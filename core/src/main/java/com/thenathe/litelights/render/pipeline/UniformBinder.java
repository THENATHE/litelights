package com.thenathe.litelights.render.pipeline;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

/**
 * Binds LiteLights' uniforms on a render pass. Every uniform always has something bound, even
 * before the shadow maps or the material texture exist, because a pipeline that reads an unbound
 * uniform fails to draw: placeholders are a 1x1 depth texture that reads as fully lit and a 1x1
 * material texture that reads as the default material.
 */
public final class UniformBinder implements AutoCloseable {
    private final GpuTexture placeholderDepth;
    private final GpuTextureView placeholderDepthView;
    private final GpuTexture placeholderMaterials;
    private final GpuTextureView placeholderMaterialsView;
    /** No cloud shade: white. */
    private final GpuTexture placeholderCloudShade;
    private final GpuTextureView placeholderCloudShadeView;
    private @Nullable GpuTextureView cloudShade;
    private @Nullable GpuTextureView skyPicture;

    private final GpuBuffer worldFrame;
    private final GpuBuffer neutralFrame;
    private final GpuBuffer handFrame;
    private boolean drawingHand;
    private boolean worldFrameByDefault;
    private @Nullable GpuTextureView sunShadow;
    private @Nullable GpuTextureView sunShadowPrevious;
    private @Nullable GpuTextureView mobShadow;
    private @Nullable GpuTextureView materials;

    public UniformBinder(GpuBuffer worldFrame, GpuBuffer neutralFrame, GpuBuffer handFrame) {
        this.worldFrame = worldFrame;
        this.neutralFrame = neutralFrame;
        this.handFrame = handFrame;
        var device = RenderSystem.getDevice();
        int depthUsage = GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST;
        placeholderDepth = device.createTexture("LiteLights placeholder shadow map", depthUsage, GpuFormat.D32_FLOAT, 1, 1, 1, 1);
        placeholderDepthView = device.createTextureView(placeholderDepth);
        device.createCommandEncoder().clearDepthTexture(placeholderDepth, 1.0);

        int colorUsage = GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST;
        placeholderMaterials = device.createTexture("LiteLights placeholder materials", colorUsage, GpuFormat.R8_UNORM, 1, 1, 1, 1);
        placeholderMaterialsView = device.createTextureView(placeholderMaterials);
        ByteBuffer zero = MemoryUtil.memCalloc(4);
        try {
            device.createCommandEncoder().writeToTexture(placeholderMaterials, zero, 0, 0, 0, 0, 1, 1);
        } finally {
            MemoryUtil.memFree(zero);
        }
        placeholderCloudShade = device.createTexture("LiteLights placeholder cloud shade", colorUsage, GpuFormat.RGBA8_UNORM, 1, 1, 1, 1);
        placeholderCloudShadeView = device.createTextureView(placeholderCloudShade);
        ByteBuffer white = MemoryUtil.memAlloc(4);
        try {
            white.put((byte) -1).put((byte) -1).put((byte) -1).put((byte) -1).flip();
            device.createCommandEncoder().writeToTexture(placeholderCloudShade, white, 0, 0, 0, 0, 1, 1);
        } finally {
            MemoryUtil.memFree(white);
        }
    }

    /** The clouds' shade for surfaces drawn after them, or null for none (white). */
    public void setCloudShade(@Nullable GpuTextureView view) {
        cloudShade = view;
    }

    /**
     * Vanilla's sky picture (Improved Fog) while the level's main passes draw, or null outside them.
     * The sky pass draws into it, so a pass that has it as a target gets the placeholder instead.
     */
    public void setSkyPicture(@Nullable GpuTextureView view) {
        skyPicture = view;
    }

    public void setShadowMaps(@Nullable GpuTextureView sun, @Nullable GpuTextureView sunPrevious, @Nullable GpuTextureView mob) {
        sunShadow = sun;
        sunShadowPrevious = sunPrevious;
        mobShadow = mob;
    }

    public void setMaterials(@Nullable GpuTextureView view) {
        materials = view;
    }

    /** Set while the first-person hand's draws are prepared and drawn. */
    public void setDrawingHand(boolean drawingHand) {
        this.drawingHand = drawingHand;
    }

    /**
     * While on, default bindings give the world frame as they do while the level is drawn: for the
     * post chain's passes, which would otherwise bind the neutral frame and then the world frame
     * over it.
     */
    public void setWorldFrameByDefault(boolean on) {
        worldFrameByDefault = on;
    }

    /** Binds the world frame while the level is drawn, the hand frame for the hand, the neutral one otherwise. */
    public void bindDefaults(RenderPass pass) {
        bind(pass, RenderSystem.isRenderingLevel || worldFrameByDefault ? worldFrame : drawingHand ? handFrame : neutralFrame);
    }

    public void bind(RenderPass pass, GpuBuffer frame) {
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        pass.setUniform(LiteBindings.FRAME, frame);
        pass.setUniform(LiteBindings.SUN_SHADOW, orPlaceholder(sunShadow), nearest);
        pass.setUniform(LiteBindings.SUN_SHADOW_PREVIOUS, orPlaceholder(sunShadowPrevious), nearest);
        pass.setUniform(LiteBindings.MOB_SHADOW, orPlaceholder(mobShadow), nearest);
        pass.setUniform(LiteBindings.MATERIALS, materials != null ? materials : placeholderMaterialsView, nearest);
        boolean shaded = cloudShade != null && !cloudShade.isClosed();
        pass.setUniform(LiteBindings.CLOUD_SHADE, shaded ? cloudShade : placeholderCloudShadeView,
            RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        boolean skyReadable = skyPicture != null && !skyPicture.isClosed() && !GuardedRenderPass.drawsInto(pass, skyPicture.texture());
        // Any one-texel colour texture will do where there is no sky picture: the shaders only read it when there is.
        pass.setUniform(LiteBindings.SKY_PICTURE, skyReadable ? skyPicture : placeholderCloudShadeView, nearest);
    }

    /**
     * For passes that draw into a shadow map: no shadow map may be bound while it is a target. The
     * caster shaders don't read the frame block, so the neutral copy stands in for it.
     */
    public void bindForShadowCasters(RenderPass pass) {
        GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        pass.setUniform(LiteBindings.FRAME, neutralFrame);
        pass.setUniform(LiteBindings.SUN_SHADOW, placeholderDepthView, nearest);
        pass.setUniform(LiteBindings.SUN_SHADOW_PREVIOUS, placeholderDepthView, nearest);
        pass.setUniform(LiteBindings.MOB_SHADOW, placeholderDepthView, nearest);
        pass.setUniform(LiteBindings.MATERIALS, materials != null ? materials : placeholderMaterialsView, nearest);
        pass.setUniform(LiteBindings.CLOUD_SHADE, placeholderCloudShadeView, nearest);
        pass.setUniform(LiteBindings.SKY_PICTURE, placeholderCloudShadeView, nearest);
    }

    private GpuTextureView orPlaceholder(@Nullable GpuTextureView view) {
        return view != null && !view.isClosed() ? view : placeholderDepthView;
    }

    @Override
    public void close() {
        placeholderDepthView.close();
        placeholderDepth.close();
        placeholderMaterialsView.close();
        placeholderMaterials.close();
        placeholderCloudShadeView.close();
        placeholderCloudShade.close();
    }
}
