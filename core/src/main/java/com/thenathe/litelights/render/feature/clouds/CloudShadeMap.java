package com.thenathe.litelights.render.feature.clouds;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.thenathe.litelights.LiteLightsClient;
import com.thenathe.litelights.render.LiteLightsRenderer;
import com.thenathe.litelights.render.pipeline.GuardedRenderPass;
import com.thenathe.litelights.render.post.PostPipelines;
import java.nio.ByteBuffer;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

/**
 * The clouds' shade for what is drawn after them, water above all: the land's cloud shadows are
 * laid over the picture before translucent terrain (CloudShadows), so near water and far water,
 * drawn after, never had them. Each frame with the Cloud shadows row on, a small map round the
 * camera ({@link #HALF} blocks each way, {@link #SIZE} texels) of the shade on the plane at the
 * camera's height ({@code shaders/clouds/cloud_shade_map.fsh}), bound on every pass as
 * {@code LiteCloudShadow}; water finds its own shade where the sun's line from it crosses the plane
 * ({@code clouds/cloud_shade.glsl}). Render thread only.
 */
final class CloudShadeMap implements AutoCloseable {
    /** cloud_shade.glsl's LITE_CLOUD_SHADE_HALF. */
    static final float HALF = 4_096.0f;
    static final int SIZE = 512;
    private static final int PUSH_BYTES = 64;
    static final RenderPipeline PIPELINE = PostPipelines.fullScreen("cloud_shade_map", LiteLightsClient.id("clouds/cloud_shade_map"),
            PostPipelines.samplers("NearMap", "FarMap"), new ColorTargetState(Optional.empty(), GpuFormat.RGBA8_UNORM, PostPipelines.WRITE_RGBA),
            PUSH_BYTES)
        .build();

    private @Nullable GpuTexture texture;
    private @Nullable GpuTextureView view;

    /** Draws this frame's map and binds it for the passes after. */
    void draw(CloudVolume.Frame frame) {
        var device = RenderSystem.getDevice();
        if (texture == null) {
            texture = device.createTexture("LiteLights cloud shade", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                GpuFormat.RGBA8_UNORM, SIZE, SIZE, 1, 1);
            view = device.createTextureView(texture);
        }
        float nearHalf = frame.nearMap().spanBlocks() * 0.5f;
        try (RenderPass pass = GuardedRenderPass.open(() -> "LiteLights cloud shade map", view, Optional.empty());
             MemoryStack stack = MemoryStack.stackPush()) {
            RenderSystem.bindDefaultUniforms(pass);
            LiteLightsRenderer.get().bindWorldUniforms(pass);
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            var linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            pass.setUniform("NearMap", frame.near(), linear);
            pass.setUniform("FarMap", frame.far(), linear);
            ByteBuffer push = stack.malloc(PUSH_BYTES);
            push.putFloat(0, (float) frame.nearCornerX()).putFloat(4, (float) frame.nearCornerZ())
                .putFloat(8, frame.nearMap().texelBlocks()).putFloat(12, nearHalf * 0.85f);
            push.putFloat(16, (float) frame.farCornerX()).putFloat(20, (float) frame.farCornerZ())
                .putFloat(24, frame.farMap().texelBlocks()).putFloat(28, 0.0f);
            push.putFloat(32, (float) frame.nearMiddleX()).putFloat(36, (float) frame.nearMiddleZ())
                .putFloat(40, 0.0f).putFloat(44, frame.reach());
            push.putFloat(48, frame.floorY()).putFloat(52, CloudShadows.DEEPEST_SHADE).putFloat(56, CloudVolume.EXTINCTION).putFloat(60, 0.0f);
            pass.pushConstants(push);
            pass.draw(3, 1, 0, 0);
        }
        LiteLightsRenderer.get().setCloudShade(view);
    }

    @Override
    public void close() {
        LiteLightsRenderer.get().setCloudShade(null);
        if (view != null) {
            view.close();
            view = null;
        }
        if (texture != null) {
            texture.close();
            texture = null;
        }
    }
}
