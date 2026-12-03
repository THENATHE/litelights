package com.thenathe.litelights.render.feature.upscale;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.thenathe.litelights.render.post.PostContext;
import com.thenathe.litelights.render.post.PostPipelines;
import com.thenathe.litelights.render.post.PostTexture;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryStack;

/**
 * FSR 1: EASU from the render size to the window size, then RCAS (docs/FSR-DESIGN.md). Runs on the
 * finished, tonemapped and anti-aliased picture, before anything drawn at the window's size.
 *
 * <p>Called from the {@code UPSCALE} slot ({@link Upscaler}) with Upscaling at FSR 1.
 */
public final class Fsr1Upscaler {
    static final RenderPipeline EASU = PostPipelines.fullScreen("fsr1_easu", "upscale/fsr1_easu",
        PostPipelines.samplers("InputSampler"), PostPipelines.MAIN_TARGET, FsrConstants.EASU_BYTES).build();
    /** RCAS, shared with FSR 3's sharpening; it writes the window's picture. */
    static final RenderPipeline RCAS = PostPipelines.fullScreen("fsr_rcas", "upscale/fsr_rcas",
        PostPipelines.samplers("InputSampler"), PostPipelines.MAIN_TARGET, FsrConstants.RCAS_BYTES).build();

    private final PostTexture upscaled = new PostTexture("FSR 1 upscaled", GpuFormat.RGBA8_UNORM, 1);

    /**
     * Upscales {@code input} (the render size) into {@code output} (the window size). With RCAS on,
     * EASU writes a window-size texture of its own and RCAS reads it into {@code output}; with it off,
     * EASU writes {@code output} directly.
     *
     * @param sharpness RCAS's Sharpness row, 0 to 1, or a negative value for no RCAS
     */
    public void draw(PostContext context, GpuTextureView input, int inputWidth, int inputHeight,
                     GpuTextureView output, int outputWidth, int outputHeight, float sharpness) {
        boolean sharpen = sharpness >= 0.0f;
        GpuTextureView easuTarget = sharpen ? upscaled.ensure(outputWidth, outputHeight) : output;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer easuConstants = stack.malloc(FsrConstants.EASU_BYTES);
            FsrConstants.writeEasu(easuConstants, inputWidth, inputHeight, outputWidth, outputHeight);
            try (RenderPass pass = context.openFullScreen(() -> "LiteLights FSR 1 EASU", EASU, easuTarget)) {
                pass.setUniform("InputSampler", input, PostContext.nearestSampler());
                pass.pushConstants(easuConstants);
                pass.draw(3, 1, 0, 0);
            }
        }
        if (sharpen) {
            sharpen(context, upscaled.view(), output, sharpness);
        }
    }

    /** RCAS from {@code input} into {@code output}, both at the window's size. */
    public void sharpen(PostContext context, GpuTextureView input, GpuTextureView output, float sharpness) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer rcasConstants = stack.malloc(FsrConstants.RCAS_BYTES);
            FsrConstants.writeRcas(rcasConstants, sharpness);
            try (RenderPass pass = context.openFullScreen(() -> "LiteLights FSR RCAS", RCAS, output)) {
                pass.setUniform("InputSampler", input, PostContext.nearestSampler());
                pass.pushConstants(rcasConstants);
                pass.draw(3, 1, 0, 0);
            }
        }
    }

    public void close() {
        upscaled.close();
    }

    static RenderPipeline[] pipelines() {
        return new RenderPipeline[] {EASU, RCAS};
    }
}
