package com.thenathe.litelights.render.feature.upscale;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.thenathe.litelights.render.pipeline.GuardedRenderPass;
import com.thenathe.litelights.render.pipeline.PassLayouts;
import com.thenathe.litelights.render.post.PostContext;
import com.thenathe.litelights.render.post.PostPipelines;
import com.thenathe.litelights.render.post.PostTexture;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;

/**
 * FSR 3.1's temporal upscaler as fragment passes (docs/FSR-DESIGN.md has each pass, what it reads
 * and writes, and what replaces each part of AMD's compute version):
 *
 * <ol>
 *   <li>prepare inputs (render size): dilated depth and motion, luma;</li>
 *   <li>depth and change (half): the farthest depth's level 1 and the shading change pyramid's level 0;</li>
 *   <li>shading change pyramid levels 1 and 2 (a quarter, an eighth);</li>
 *   <li>shading change (half);</li>
 *   <li>prepare reactivity (render size): the four masks, accumulation, new locks;</li>
 *   <li>luma instability (render size);</li>
 *   <li>accumulate (window size): the next history and, without sharpening, the picture;</li>
 *   <li>RCAS (window size), when sharpening.</li>
 * </ol>
 *
 * <p>Not in the post chain yet: stage two adds the render scale, splits the chain at the upscale and
 * calls {@link #draw} there, then draws the next frame's level with {@link #frame()}'s jitter.
 */
public final class Fsr3Upscaler {
    /**
     * What FSR 3 reads from the frame, all at the render size. {@code opaqueColor}, the scene before
     * translucent surfaces (water's copy, when one was taken this frame), makes the reactive mask;
     * without it the mask reads 0. {@code compositionMask} may be null too (read as 0).
     */
    public record Inputs(GpuTextureView color, GpuTextureView depth, @Nullable GpuTextureView opaqueColor,
                         @Nullable GpuTextureView compositionMask) {
    }

    /** The reactive mask from the opaque copy: the largest channel's change, at or over 0.2, marks 0.9. */
    private static final float REACTIVE_SCALE = 1.0f;
    private static final float REACTIVE_THRESHOLD = 0.2f;
    private static final float REACTIVE_VALUE = 0.9f;

    private static final int CONSTANTS = Fsr3Frame.BYTES;

    static final RenderPipeline PREPARE_INPUTS = withTargets(PostPipelines.fullScreen("fsr3_prepare_inputs",
            "upscale/fsr3_prepare_inputs", PostPipelines.samplers("DepthSampler", "ColorSampler"), target(GpuFormat.R32_FLOAT), CONSTANTS),
        GpuFormat.RG16_FLOAT, GpuFormat.R16_FLOAT).build();
    static final RenderPipeline DEPTH_AND_CHANGE = withTargets(PostPipelines.fullScreen("fsr3_depth_and_change",
            "upscale/fsr3_depth_and_change",
            PostPipelines.samplers("DepthSampler", "DilatedMotionSampler", "CurrentLumaSampler", "PreviousLumaSampler"),
            target(GpuFormat.R16_FLOAT), CONSTANTS),
        GpuFormat.RG16_FLOAT).build();
    static final RenderPipeline REACTIVE_FROM_SCENE = PostPipelines.fullScreen("fsr3_reactive_from_scene",
        "upscale/fsr3_reactive_from_scene", PostPipelines.samplers("OpaqueSampler", "FinalSampler"), target(GpuFormat.R8_UNORM), 16).build();
    static final RenderPipeline SHADING_CHANGE_DOWNSAMPLE = PostPipelines.fullScreen("fsr3_shading_change_downsample",
        "upscale/fsr3_shading_change_downsample", PostPipelines.samplers("LevelAboveSampler"), target(GpuFormat.RG16_FLOAT), 0).build();
    static final RenderPipeline SHADING_CHANGE = PostPipelines.fullScreen("fsr3_shading_change", "upscale/fsr3_shading_change",
        PostPipelines.samplers("Level0Sampler", "Level1Sampler", "Level2Sampler"), target(GpuFormat.R8_UNORM), CONSTANTS).build();
    static final RenderPipeline PREPARE_REACTIVITY = withTargets(PostPipelines.fullScreen("fsr3_prepare_reactivity",
            "upscale/fsr3_prepare_reactivity",
            PostPipelines.samplers("DilatedDepthSampler", "PreviousDilatedDepthSampler", "DilatedMotionSampler", "ReactiveMaskSampler",
                "CompositionMaskSampler", "ShadingChangeSampler", "PreviousAccumulationSampler", "CurrentLumaSampler"),
            target(GpuFormat.RGBA8_UNORM), CONSTANTS),
        GpuFormat.R8_UNORM, GpuFormat.R8_UNORM).build();
    static final RenderPipeline LUMA_INSTABILITY = withTargets(PostPipelines.fullScreen("fsr3_luma_instability",
            "upscale/fsr3_luma_instability",
            PostPipelines.samplers("DilatedMotionSampler", "DilatedMasksSampler", "CurrentLumaSampler", "PreviousLumaHistorySampler"),
            target(GpuFormat.RGBA16_FLOAT), CONSTANTS),
        GpuFormat.R16_FLOAT).build();
    private static final BindGroupLayout ACCUMULATE_SAMPLERS = PostPipelines.samplers("ColorSampler", "DilatedMotionSampler",
        "DilatedMasksSampler", "HistorySampler", "FarthestDepthSampler", "LumaInstabilitySampler", "LockStrengthSampler");
    /** Accumulate writing the history and the window's picture. */
    static final RenderPipeline ACCUMULATE = withTargets(PostPipelines.fullScreen("fsr3_accumulate", "upscale/fsr3_accumulate",
            ACCUMULATE_SAMPLERS, target(GpuFormat.RGBA16_FLOAT), CONSTANTS),
        GpuFormat.RGBA8_UNORM).build();
    /** Accumulate writing the history alone, for RCAS to sharpen into the window's picture. */
    static final RenderPipeline ACCUMULATE_FOR_SHARPENING = PostPipelines.fullScreen("fsr3_accumulate_sharpen", "upscale/fsr3_accumulate",
            ACCUMULATE_SAMPLERS, target(GpuFormat.RGBA16_FLOAT), CONSTANTS)
        .withShaderDefine("FSR3_SHARPEN")
        .build();

    // Render size, taking turns with last frame's copy.
    private final PostTexture[] dilatedDepth = pair("FSR 3 dilated depth", GpuFormat.R32_FLOAT, 1);
    private final PostTexture[] lumas = pair("FSR 3 luma", GpuFormat.R16_FLOAT, 1);
    private final PostTexture[] accumulations = pair("FSR 3 accumulation", GpuFormat.R8_UNORM, 1);
    private final PostTexture[] lumaHistories = pair("FSR 3 luma history", GpuFormat.RGBA16_FLOAT, 1);
    // Render size, this frame only.
    private final PostTexture dilatedMotion = new PostTexture("FSR 3 dilated motion", GpuFormat.RG16_FLOAT, 1);
    private final PostTexture dilatedMasks = new PostTexture("FSR 3 dilated masks", GpuFormat.RGBA8_UNORM, 1);
    private final PostTexture lockStrength = new PostTexture("FSR 3 new locks", GpuFormat.R8_UNORM, 1);
    private final PostTexture lumaInstability = new PostTexture("FSR 3 luma instability", GpuFormat.R16_FLOAT, 1);
    private final PostTexture reactive = new PostTexture("FSR 3 reactive mask", GpuFormat.R8_UNORM, 1);
    // Fractions of the render size.
    private final PostTexture farthestDepth = new PostTexture("FSR 3 farthest depth 1/2", GpuFormat.R16_FLOAT, 2);
    private final PostTexture changeLevel0 = new PostTexture("FSR 3 shading change pyramid 1/2", GpuFormat.RG16_FLOAT, 2);
    private final PostTexture changeLevel1 = new PostTexture("FSR 3 shading change pyramid 1/4", GpuFormat.RG16_FLOAT, 4);
    private final PostTexture changeLevel2 = new PostTexture("FSR 3 shading change pyramid 1/8", GpuFormat.RG16_FLOAT, 8);
    private final PostTexture shadingChange = new PostTexture("FSR 3 shading change", GpuFormat.R8_UNORM, 2);
    // Window size, taking turns.
    private final PostTexture[] histories = pair("FSR 3 history", GpuFormat.RGBA16_FLOAT, 1);
    /** Read in place of a mask the frame doesn't give: one texel of 0. */
    private final PostTexture emptyMask = new PostTexture("FSR 3 empty mask", GpuFormat.R8_UNORM, 1);

    private final Fsr3Frame frame = new Fsr3Frame();
    private int turn;
    private boolean emptyMaskCleared;

    /** The frame bookkeeping: the jitter to draw the next frame's level with, after {@link #draw}. */
    public Fsr3Frame frame() {
        return frame;
    }

    /**
     * Upscales one frame into {@code output} (the window size).
     *
     * @param followsOn false when the picture can't carry on from the last frame (a new level, a jump
     *                  of the camera, new settings), which starts the history again
     * @param sharpness RCAS's Sharpness row, 0 to 1, or a negative value for no RCAS
     */
    public void draw(PostContext context, Inputs inputs, int renderWidth, int renderHeight, GpuTextureView output,
                     int windowWidth, int windowHeight, boolean followsOn, float sharpness) {
        Matrix4f inverse = context.frame().inverseViewProjection;
        boolean carriesOn = frame.begin(renderWidth, renderHeight, windowWidth, windowHeight, followsOn, inverse.m23(), inverse.m33());
        ensureTextures(renderWidth, renderHeight, windowWidth, windowHeight);
        if (!carriesOn) {
            clearHistories();
        }
        int now = turn;
        int before = 1 - turn;
        GpuTextureView emptyMaskView = emptyMask.view();
        GpuTextureView compositionMask = inputs.compositionMask() != null ? inputs.compositionMask() : emptyMaskView;
        boolean sharpen = sharpness >= 0.0f;

        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer constants = stack.malloc(CONSTANTS);
            frame.write(constants);

            GpuTextureView reactiveMask = inputs.opaqueColor() != null
                ? drawReactiveMask(context, inputs, renderWidth, renderHeight, stack)
                : emptyMaskView;

            drawPass(context, "FSR 3 prepare inputs", PREPARE_INPUTS, constants, pass -> {
                pass.setUniform("DepthSampler", inputs.depth(), PostContext.nearestSampler());
                pass.setUniform("ColorSampler", inputs.color(), PostContext.nearestSampler());
            }, dilatedDepth[now].view(), dilatedMotion.view(), lumas[now].view());

            drawPass(context, "FSR 3 depth and change", DEPTH_AND_CHANGE, constants, pass -> {
                pass.setUniform("DepthSampler", inputs.depth(), PostContext.nearestSampler());
                pass.setUniform("DilatedMotionSampler", dilatedMotion.view(), PostContext.nearestSampler());
                pass.setUniform("CurrentLumaSampler", lumas[now].view(), PostContext.nearestSampler());
                pass.setUniform("PreviousLumaSampler", lumas[before].view(), PostContext.nearestSampler());
            }, farthestDepth.view(), changeLevel0.view());

            drawPass(context, "FSR 3 shading change 1/4", SHADING_CHANGE_DOWNSAMPLE, null,
                pass -> pass.setUniform("LevelAboveSampler", changeLevel0.view(), PostContext.nearestSampler()), changeLevel1.view());
            drawPass(context, "FSR 3 shading change 1/8", SHADING_CHANGE_DOWNSAMPLE, null,
                pass -> pass.setUniform("LevelAboveSampler", changeLevel1.view(), PostContext.nearestSampler()), changeLevel2.view());

            drawPass(context, "FSR 3 shading change", SHADING_CHANGE, constants, pass -> {
                pass.setUniform("Level0Sampler", changeLevel0.view(), PostContext.linearSampler());
                pass.setUniform("Level1Sampler", changeLevel1.view(), PostContext.linearSampler());
                pass.setUniform("Level2Sampler", changeLevel2.view(), PostContext.linearSampler());
            }, shadingChange.view());

            drawPass(context, "FSR 3 prepare reactivity", PREPARE_REACTIVITY, constants, pass -> {
                pass.setUniform("DilatedDepthSampler", dilatedDepth[now].view(), PostContext.nearestSampler());
                pass.setUniform("PreviousDilatedDepthSampler", dilatedDepth[before].view(), PostContext.nearestSampler());
                pass.setUniform("DilatedMotionSampler", dilatedMotion.view(), PostContext.nearestSampler());
                pass.setUniform("ReactiveMaskSampler", reactiveMask, PostContext.nearestSampler());
                pass.setUniform("CompositionMaskSampler", compositionMask, PostContext.linearSampler());
                pass.setUniform("ShadingChangeSampler", shadingChange.view(), PostContext.linearSampler());
                pass.setUniform("PreviousAccumulationSampler", accumulations[before].view(), PostContext.linearSampler());
                pass.setUniform("CurrentLumaSampler", lumas[now].view(), PostContext.nearestSampler());
            }, dilatedMasks.view(), accumulations[now].view(), lockStrength.view());

            drawPass(context, "FSR 3 luma instability", LUMA_INSTABILITY, constants, pass -> {
                pass.setUniform("DilatedMotionSampler", dilatedMotion.view(), PostContext.nearestSampler());
                pass.setUniform("DilatedMasksSampler", dilatedMasks.view(), PostContext.linearSampler());
                pass.setUniform("CurrentLumaSampler", lumas[now].view(), PostContext.linearSampler());
                pass.setUniform("PreviousLumaHistorySampler", lumaHistories[before].view(), PostContext.linearSampler());
            }, lumaHistories[now].view(), lumaInstability.view());

            Consumer<RenderPass> accumulateInputs = pass -> {
                pass.setUniform("ColorSampler", inputs.color(), PostContext.nearestSampler());
                pass.setUniform("DilatedMotionSampler", dilatedMotion.view(), PostContext.nearestSampler());
                pass.setUniform("DilatedMasksSampler", dilatedMasks.view(), PostContext.linearSampler());
                pass.setUniform("HistorySampler", histories[before].view(), PostContext.nearestSampler());
                pass.setUniform("FarthestDepthSampler", farthestDepth.view(), PostContext.linearSampler());
                pass.setUniform("LumaInstabilitySampler", lumaInstability.view(), PostContext.linearSampler());
                pass.setUniform("LockStrengthSampler", lockStrength.view(), PostContext.nearestSampler());
            };
            if (sharpen) {
                drawPass(context, "FSR 3 accumulate", ACCUMULATE_FOR_SHARPENING, constants, accumulateInputs, histories[now].view());
                ByteBuffer rcasConstants = stack.malloc(FsrConstants.RCAS_BYTES);
                FsrConstants.writeRcas(rcasConstants, sharpness);
                drawPass(context, "FSR 3 RCAS", Fsr1Upscaler.RCAS, rcasConstants,
                    pass -> pass.setUniform("InputSampler", histories[now].view(), PostContext.nearestSampler()), output);
            } else {
                drawPass(context, "FSR 3 accumulate", ACCUMULATE, constants, accumulateInputs, histories[now].view(), output);
            }
        }
        frame.end();
        turn = before;
    }

    /** The reactive mask from the opaque copy against the finished picture (inputs.opaqueColor() is set). */
    private GpuTextureView drawReactiveMask(PostContext context, Inputs inputs, int renderWidth, int renderHeight, MemoryStack stack) {
        GpuTextureView opaque = inputs.opaqueColor();
        ByteBuffer settings = stack.malloc(16);
        settings.putFloat(0, REACTIVE_SCALE).putFloat(4, REACTIVE_THRESHOLD).putFloat(8, REACTIVE_VALUE).putFloat(12, 0.0f);
        drawPass(context, "FSR 3 reactive mask", REACTIVE_FROM_SCENE, settings, pass -> {
            pass.setUniform("OpaqueSampler", opaque, PostContext.nearestSampler());
            pass.setUniform("FinalSampler", inputs.color(), PostContext.nearestSampler());
        }, reactive.ensure(renderWidth, renderHeight));
        return reactive.view();
    }

    /** Starts the history again with the next frame. */
    public void reset() {
        frame.reset();
    }

    public void close() {
        for (PostTexture[] pair : List.of(dilatedDepth, lumas, accumulations, lumaHistories, histories)) {
            pair[0].close();
            pair[1].close();
        }
        for (PostTexture texture : List.of(dilatedMotion, dilatedMasks, lockStrength, lumaInstability, farthestDepth,
                changeLevel0, changeLevel1, changeLevel2, shadingChange, emptyMask, reactive)) {
            texture.close();
        }
        emptyMaskCleared = false;
        frame.reset();
    }

    private void ensureTextures(int renderWidth, int renderHeight, int windowWidth, int windowHeight) {
        for (PostTexture[] pair : List.of(dilatedDepth, lumas, accumulations, lumaHistories)) {
            pair[0].ensure(renderWidth, renderHeight);
            pair[1].ensure(renderWidth, renderHeight);
        }
        for (PostTexture texture : List.of(dilatedMotion, dilatedMasks, lockStrength, lumaInstability, farthestDepth,
                changeLevel0, changeLevel1, changeLevel2, shadingChange)) {
            texture.ensure(renderWidth, renderHeight);
        }
        histories[0].ensure(windowWidth, windowHeight);
        histories[1].ensure(windowWidth, windowHeight);
        emptyMask.ensure(1, 1);
        if (!emptyMaskCleared) {
            clear(emptyMask.texture());
            emptyMaskCleared = true;
        }
    }

    /**
     * Clears what the next frame reads of the last: new textures hold whatever the driver gives,
     * and AMD clears its accumulation and lumas on a reset too.
     */
    private void clearHistories() {
        for (PostTexture[] pair : List.of(dilatedDepth, lumas, accumulations, lumaHistories, histories)) {
            clear(pair[0].texture());
            clear(pair[1].texture());
        }
    }

    private static void clear(GpuTexture texture) {
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.clearColorTexture(texture, new Vector4f(0.0f));
    }

    private static void drawPass(PostContext context, String label, RenderPipeline pipeline, @Nullable ByteBuffer constants,
                                 Consumer<RenderPass> bindInputs, GpuTextureView... targets) {
        RenderPassDescriptor.Builder descriptor = PassLayouts.descriptor(() -> "LiteLights " + label, targets[0],
            Arrays.copyOfRange(targets, 1, targets.length));
        for (GpuTextureView target : targets) {
            descriptor.withAttachment(target);
        }
        try (RenderPass pass = GuardedRenderPass.open(descriptor.build())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
            context.bindUniforms(pass);
            bindInputs.accept(pass);
            if (constants != null) {
                pass.pushConstants(constants);
            }
            pass.draw(3, 1, 0, 0);
        }
    }

    private static PostTexture[] pair(String label, GpuFormat format, int divisor) {
        return new PostTexture[] {new PostTexture(label + " A", format, divisor), new PostTexture(label + " B", format, divisor)};
    }

    private static ColorTargetState target(GpuFormat format) {
        return new ColorTargetState(Optional.empty(), PostPipelines.WRITE_RGBA);
    }

    /** Adds colour targets 1, 2 and so on, in order, after the one the builder already has. */
    private static RenderPipeline.Builder withTargets(RenderPipeline.Builder builder, GpuFormat... formats) {
        for (int index = 0; index < formats.length; index++) {
            builder.withColorTargetState(index + 1, target(formats[index]));
        }
        return builder;
    }

    static RenderPipeline[] pipelines() {
        return new RenderPipeline[] {REACTIVE_FROM_SCENE, PREPARE_INPUTS, DEPTH_AND_CHANGE, SHADING_CHANGE_DOWNSAMPLE, SHADING_CHANGE, PREPARE_REACTIVITY,
            LUMA_INSTABILITY, ACCUMULATE, ACCUMULATE_FOR_SHARPENING};
    }
}
