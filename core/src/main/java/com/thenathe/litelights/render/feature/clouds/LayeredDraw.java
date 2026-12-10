package com.thenathe.litelights.render.feature.clouds;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.thenathe.layeredclouds.LayeredBuild;
import com.thenathe.layeredclouds.LayeredFaces;
import com.thenathe.layeredclouds.LayeredLevels;
import com.thenathe.litelights.LiteLightsClient;
import com.thenathe.litelights.render.LiteLightsRenderer;
import com.thenathe.litelights.render.pipeline.GuardedRenderPass;
import com.thenathe.litelights.render.post.PostPipelines;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * The Layered clouds on the GPU: the faces of the shown build and the next one in two texel
 * buffers (the next going up a slice a frame), the uniform, the shadow map, and the draw. While a
 * build made afresh fades in over the one it replaced, the second buffer holds the old one, drawn
 * fading out on the other pixels (Layered Clouds' LayeredFade), and nothing new goes up until it
 * has gone.
 *
 * <p>The clouds are drawn in two passes over the same faces with the same shader. The first writes
 * only depth, so each pixel keeps the nearest face of any cloud; the second blends the colour of
 * exactly that face over the picture. That is how vanilla's Fancy clouds look (one translucent
 * surface, the far side of a cloud never showing through its near side) without having to sort
 * every face, and boxes of different levels that overlap still show only their outer surface.
 * Back faces are culled unless the camera is among the clouds' heights, where the inside of the
 * cloud it is in has to show. Render thread only.
 */
final class LayeredDraw implements AutoCloseable {
    /** How much of a build goes up in one frame. */
    private static final int SLICE_BYTES = 1024 * 1024;
    /** The land's colour times the shadow; alpha (bloom's mask) kept. */
    private static final BlendFunction MULTIPLY = new BlendFunction(BlendFactor.ZERO, BlendFactor.SRC_COLOR, BlendFactor.ZERO, BlendFactor.ONE);
    /** The deepest a cloud's shadow darkens the land, against its colour in full sun. */
    static final float DEEPEST_SHADE = 0.42f;
    /** Each level's opacity, from the low one up: the high thin levels are fainter. */
    private static final float[] OPACITY = {0.88f, 0.82f, 0.74f, 0.62f};

    static final BindGroupLayout LAYOUT = BindGroupLayout.builder()
        .withUniform("LayeredCloudInfo", UniformType.UNIFORM_BUFFER)
        .withUniform("LayeredCloudFaces", UniformType.TEXEL_BUFFER, GpuFormat.RG32_UINT)
        .build();
    static final RenderPipeline DEPTH = pipeline("depth", true, true);
    static final RenderPipeline DEPTH_BOTH_SIDES = pipeline("depth_both_sides", true, false);
    static final RenderPipeline COLOUR = pipeline("colour", false, true);
    static final RenderPipeline COLOUR_BOTH_SIDES = pipeline("colour_both_sides", false, false);
    // Vanilla's fog block: where vanilla's fog stands in for LiteLights', the fogged share of a pixel takes no shadow.
    static final RenderPipeline SHADOWS = PostPipelines.fullScreen("layered_cloud_shadows", LiteLightsClient.id("clouds/layered_shadow"),
            PostPipelines.samplers("SceneDepth", "ShadowMap"),
            new ColorTargetState(Optional.of(MULTIPLY), PostPipelines.WRITE_RGB), 32)
        .withBindGroupLayout(BindGroupLayouts.FOG)
        .build();
    /** The shade for water and whatever else is drawn after the clouds (LiteCloudShadow). */
    static final RenderPipeline SHADE_MAP = PostPipelines.fullScreen("layered_cloud_shade_map", LiteLightsClient.id("clouds/layered_shade_map"),
            PostPipelines.samplers("ShadowMap"), new ColorTargetState(Optional.empty(), PostPipelines.WRITE_RGBA), 32)
        .build();
    /** The rain under Almanac's distant storms, over the picture after the clouds; alpha kept. */
    private static final BlendFunction OVER_KEEP_ALPHA = new BlendFunction(BlendFactor.ONE, BlendFactor.ONE_MINUS_SRC_ALPHA, BlendFactor.ZERO,
        BlendFactor.ONE);
    static final RenderPipeline RAIN = PostPipelines.fullScreen("layered_rain_curtains", LiteLightsClient.id("clouds/layered_rain"),
            BindGroupLayout.builder().withUniform("SceneDepth", UniformType.COMBINED_IMAGE_SAMPLER)
                .withUniform("LayeredRain", UniformType.UNIFORM_BUFFER).build(),
            new ColorTargetState(Optional.of(OVER_KEEP_ALPHA), PostPipelines.WRITE_RGB), 0)
        .build();
    private static final int RAIN_INFO_SIZE = 16 * (1 + RainCurtains.MOST * 2);
    private static final int INFO_SIZE = new Std140SizeCalculator().putVec4().putVec4().putVec4().putVec4().putVec4().putVec4().putVec4()
        .get();

    private final MappableRingBuffer info = new MappableRingBuffer(() -> "LiteLights layered clouds info",
        GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE, INFO_SIZE);
    private final MappableRingBuffer leavingInfo = new MappableRingBuffer(() -> "LiteLights layered clouds info, leaving",
        GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE, INFO_SIZE);
    private final MappableRingBuffer rainInfo = new MappableRingBuffer(() -> "LiteLights layered rain curtains",
        GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE, RAIN_INFO_SIZE);
    private @Nullable GpuBuffer front;
    private @Nullable GpuBuffer back;
    private int frontFaces;
    /** How many faces the back buffer holds of the build being faded out, or 0 when it holds none. */
    private int leavingFaces;
    private @Nullable ByteBuffer staging;
    private @Nullable LayeredBuild pending;
    private int uploadedFaces;
    private @Nullable GpuTexture shadowTexture;
    private @Nullable GpuTextureView shadowView;
    private LayeredBuild.@Nullable ShadowMap shownShadow;
    private @Nullable GpuTexture shadeTexture;
    private @Nullable GpuTextureView shadeView;

    private static RenderPipeline pipeline(String name, boolean depthPass, boolean cull) {
        ColorTargetState target = depthPass
            ? new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_NONE)
            : new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT), ColorTargetState.WRITE_COLOR);
        // The colour pass draws only the face the depth pass kept: reversed depth, so nearer is greater.
        DepthStencilState depth = depthPass ? DepthStencilState.DEFAULT : new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false);
        return RenderPipeline.builder()
            .withLocation(LiteLightsClient.id("pipeline/layered_clouds_" + name))
            .withBindGroupLayout(BindGroupLayouts.PROJECTION)
            .withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
            // Vanilla's fog: under water the clouds take the water's (layered.vsh).
            .withBindGroupLayout(BindGroupLayouts.FOG)
            .withBindGroupLayout(LAYOUT)
            .withVertexShader(LiteLightsClient.id("clouds/layered"))
            .withFragmentShader(LiteLightsClient.id("clouds/layered"))
            .withPrimitiveTopology(PrimitiveTopology.QUADS)
            .withCull(cull)
            .withColorTargetState(target)
            .withDepthStencilState(depth)
            .build();
    }

    /** Starts uploading a build's faces into the back buffer; a build still fading out there is let go. */
    void begin(LayeredBuild build) {
        leavingFaces = 0;
        pending = build;
        uploadedFaces = 0;
        long needed = Math.max(LayeredFaces.BYTES, (long) build.faceCount() * LayeredFaces.BYTES);
        if (back == null || back.size() < needed) {
            if (back != null) {
                back.close();
            }
            // Room to grow, so a sky filling in doesn't reallocate every build.
            long size = Math.max(needed + needed / 2, 64L * 1024L);
            back = RenderSystem.getDevice().createBuffer(() -> "LiteLights layered cloud faces",
                GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_COPY_DST, size);
        }
    }

    boolean uploading() {
        return pending != null;
    }

    /**
     * Uploads the next slice of the pending build; true once all of it is in the back buffer.
     *
     * @param all the rest at once (the first build, or after a jump, when nothing else is drawn)
     */
    boolean uploadSome(boolean all) {
        LayeredBuild build = pending;
        GpuBuffer target = back;
        if (build == null || target == null) {
            return true;
        }
        if (staging == null) {
            staging = MemoryUtil.memAlloc(SLICE_BYTES);
        }
        int facesPerSlice = SLICE_BYTES / LayeredFaces.BYTES;
        int[] faces = build.faces();
        while (uploadedFaces < build.faceCount()) {
            int count = Math.min(facesPerSlice, build.faceCount() - uploadedFaces);
            staging.clear();
            staging.asIntBuffer().put(faces, uploadedFaces * LayeredFaces.WORDS, count * LayeredFaces.WORDS);
            staging.limit(count * LayeredFaces.BYTES);
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(
                target.slice((long) uploadedFaces * LayeredFaces.BYTES, (long) count * LayeredFaces.BYTES), staging);
            uploadedFaces += count;
            if (!all) {
                break;
            }
        }
        return uploadedFaces >= build.faceCount();
    }

    /**
     * Draws the uploaded build from now on (its shadow map too); the old buffer takes the next build, or, when
     * {@code keepLeaving}, keeps the old build to be drawn fading out until {@link #endLeaving}.
     */
    void swap(boolean keepLeaving) {
        LayeredBuild build = pending;
        if (build == null) {
            return;
        }
        GpuBuffer old = front;
        leavingFaces = keepLeaving && old != null ? frontFaces : 0;
        front = back;
        back = old;
        frontFaces = build.faceCount();
        pending = null;
        uploadedFaces = 0;
        if (build.shadow() != null) {
            uploadShadow(build.shadow());
        }
        shownShadow = build.shadow();
    }

    /** Lets go of an upload that won't be shown (a jump made it stale). */
    void dropPending() {
        pending = null;
        uploadedFaces = 0;
    }

    /** Whether the back buffer still holds a build fading out. */
    boolean holdsLeaving() {
        return leavingFaces > 0;
    }

    /** The build fading out has gone: the back buffer is free for the next. */
    void endLeaving() {
        leavingFaces = 0;
    }

    private void uploadShadow(LayeredBuild.ShadowMap map) {
        int size = LayeredBuild.ShadowMap.SIZE;
        if (shadowTexture == null) {
            var device = RenderSystem.getDevice();
            shadowTexture = device.createTexture("LiteLights layered cloud shadows", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                GpuFormat.R8_UNORM, size, size, 1, 1);
            shadowView = device.createTextureView(shadowTexture);
        }
        ByteBuffer texels = MemoryUtil.memAlloc(size * size);
        try {
            texels.put(map.light()).flip();
            RenderSystem.getDevice().createCommandEncoder().writeToTexture(shadowTexture, texels, 0, 0, 0, 0, size, size);
        } finally {
            MemoryUtil.memFree(texels);
        }
    }

    /**
     * What the shader needs this frame.
     *
     * @param originX   the shown build's origin, camera-relative (the wind's drift included)
     * @param floorY    the floor, camera-relative
     * @param progress  the shown change's progress, 0..1
     * @param fadeFrom  where the reach's fade starts, in blocks from the camera across the ground
     * @param shownUnder the build shows on pixels whose dither is under this (1: all of them)
     * @param shownFrom  and at or over this (0: all of them)
     */
    record Frame(double originX, double floorY, double originZ, float red, float green, float blue, float moonlight, float progress,
                 float fadeFrom, float fadeTo, boolean bothSides, float shownUnder, float shownFrom) {
    }

    /**
     * Draws the shadows (when asked for), the clouds, then the rain under distant storms (when
     * there are any) into the main target, before translucent terrain.
     *
     * @param waterOverEye how far the water's surface lies over the eye while the camera is under
     *                     water (CameraWaterBody.waterOverEye), 0 in the air
     */
    void draw(RenderTarget mainTarget, Frame frame, @Nullable Frame leaving, @Nullable ShadowPlace shadows, RainCurtains rain,
              float reach, float waterOverEye) {
        GpuBuffer faces = front;
        if (faces == null || frontFaces == 0 || mainTarget.getDepthTextureView() == null) {
            return;
        }
        if (shadows != null && shadowView != null && shownShadow != null) {
            drawShadows(mainTarget, shadows);
            drawShadeMap(shadows);
        }
        boolean drawLeaving = leaving != null && leavingFaces > 0 && back != null;
        writeInfo(info, frame, waterOverEye);
        if (drawLeaving) {
            writeInfo(leavingInfo, leaving, waterOverEye);
        }
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        indices.requestIndexCount(6 * Math.max(frontFaces, drawLeaving ? leavingFaces : 0));
        try (RenderPass pass = GuardedRenderPass.open(() -> "LiteLights layered clouds", mainTarget.getColorTextureView(), Optional.empty(),
                mainTarget.getDepthTextureView(), OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            LiteLightsRenderer.get().bindWorldUniforms(pass);
            GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy());
            // The two builds show on complementary pixels, so neither covers the other and the order doesn't matter.
            if (drawLeaving) {
                drawFaces(pass, transforms, indices, frame.bothSides(), leavingInfo, back, leavingFaces);
            }
            drawFaces(pass, transforms, indices, frame.bothSides(), info, faces, frontFaces);
        }
        if (rain.count() > 0) {
            drawRain(mainTarget, rain, reach);
        }
    }

    private void writeInfo(MappableRingBuffer ring, Frame frame, float waterOverEye) {
        ring.rotate();
        try (GpuBufferSlice.MappedView view = ring.currentBuffer().map(false, true)) {
            Std140Builder builder = Std140Builder.intoBuffer(view.data())
                .putVec4((float) frame.originX(), (float) frame.floorY(), (float) frame.originZ(), LayeredLevels.STEP);
            builder.putVec4(cell(0), cell(1), cell(2), cell(3));
            builder.putVec4(bottom(0), bottom(1), bottom(2), bottom(3));
            builder.putVec4(OPACITY[0], OPACITY[1], OPACITY[2], OPACITY[3]);
            builder.putVec4(frame.red(), frame.green(), frame.blue(), frame.moonlight());
            builder.putVec4(frame.progress(), frame.fadeFrom(), frame.fadeTo(), waterOverEye);
            builder.putVec4(frame.shownUnder(), frame.shownFrom(), 0.0f, 0.0f);
        }
    }

    private static void drawFaces(RenderPass pass, GpuBufferSlice transforms, RenderSystem.AutoStorageIndexBuffer indices, boolean bothSides,
                                  MappableRingBuffer ring, GpuBuffer faces, int count) {
        for (RenderPipeline pipeline : bothSides ? new RenderPipeline[] {DEPTH_BOTH_SIDES, COLOUR_BOTH_SIDES}
                : new RenderPipeline[] {DEPTH, COLOUR}) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
            pass.setUniform("DynamicTransforms", transforms);
            pass.setIndexBuffer(indices.getBuffer(), indices.type());
            pass.setVertexBuffer(0, null);
            pass.setUniform("LayeredCloudInfo", ring.currentBuffer());
            pass.setUniform("LayeredCloudFaces", faces);
            pass.drawIndexed(6 * count, 1, 0, 0, 0);
        }
    }

    private void drawRain(RenderTarget mainTarget, RainCurtains rain, float reach) {
        GpuTextureView depthView = mainTarget.getDepthTextureView();
        GpuTextureView colourView = mainTarget.getColorTextureView();
        if (depthView == null || colourView == null) {
            return;
        }
        rainInfo.rotate();
        try (GpuBufferSlice.MappedView view = rainInfo.currentBuffer().map(false, true)) {
            Std140Builder builder = Std140Builder.intoBuffer(view.data())
                .putVec4(rain.count(), RainCurtains.RAIN_EXTINCTION, RainCurtains.RAIN_NEAR, reach);
            float[] areas = rain.areas();
            for (int i = 0; i < RainCurtains.MOST * 2; i++) {
                int at = i * 4;
                builder.putVec4(areas[at], areas[at + 1], areas[at + 2], areas[at + 3]);
            }
        }
        try (RenderPass pass = GuardedRenderPass.open(() -> "LiteLights layered rain curtains", colourView, Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            LiteLightsRenderer.get().bindWorldUniforms(pass);
            pass.setPipeline(RenderSystem.getCompiledPipeline(RAIN, pass.activeSubpass()));
            pass.setUniform("SceneDepth", depthView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("LayeredRain", rainInfo.currentBuffer());
            pass.draw(3, 1, 0, 0);
        }
    }

    /**
     * Where the shadow map lies this frame.
     *
     * @param cornerX the map's corner, camera-relative
     * @param castY   the height the shadows are cast from, camera-relative
     * @param reach   how far the shadows reach, in blocks
     * @param shown   how much of their depth the shadows have: less while the first clouds fade in
     */
    record ShadowPlace(double cornerX, double cornerZ, float castY, float reach, float shown) {
    }

    /** The shown shadow map's corner in cloud space, or null with none. */
    LayeredBuild.@Nullable ShadowMap shownShadow() {
        return shownShadow;
    }

    private void drawShadows(RenderTarget mainTarget, ShadowPlace place) {
        GpuTextureView depthView = mainTarget.getDepthTextureView();
        GpuTextureView colourView = mainTarget.getColorTextureView();
        if (depthView == null || colourView == null || shadowView == null) {
            return;
        }
        try (RenderPass pass = GuardedRenderPass.open(() -> "LiteLights layered cloud shadows", colourView, Optional.empty());
             MemoryStack stack = MemoryStack.stackPush()) {
            RenderSystem.bindDefaultUniforms(pass);
            LiteLightsRenderer.get().bindWorldUniforms(pass);
            pass.setPipeline(RenderSystem.getCompiledPipeline(SHADOWS, pass.activeSubpass()));
            pass.setUniform("SceneDepth", depthView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("ShadowMap", shadowView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.pushConstants(shadowValues(stack, place));
            pass.draw(3, 1, 0, 0);
        }
    }

    /**
     * The shade map for what is drawn after the clouds (water, near and far), bound as
     * LiteCloudShadow from here to the frame's end.
     */
    private void drawShadeMap(ShadowPlace place) {
        int size = 512;
        var device = RenderSystem.getDevice();
        if (shadeTexture == null) {
            shadeTexture = device.createTexture("LiteLights layered cloud shade", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                GpuFormat.RGBA8_UNORM, size, size, 1, 1);
            shadeView = device.createTextureView(shadeTexture);
        }
        try (RenderPass pass = GuardedRenderPass.open(() -> "LiteLights layered cloud shade map", shadeView, Optional.empty());
             MemoryStack stack = MemoryStack.stackPush()) {
            RenderSystem.bindDefaultUniforms(pass);
            LiteLightsRenderer.get().bindWorldUniforms(pass);
            pass.setPipeline(RenderSystem.getCompiledPipeline(SHADE_MAP, pass.activeSubpass()));
            pass.setUniform("ShadowMap", shadowView, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            pass.pushConstants(shadowValues(stack, place));
            pass.draw(3, 1, 0, 0);
        }
        LiteLightsRenderer.get().setCloudShade(shadeView);
    }

    private static ByteBuffer shadowValues(MemoryStack stack, ShadowPlace place) {
        ByteBuffer push = stack.malloc(32);
        float width = LayeredBuild.ShadowMap.SIZE * LayeredBuild.ShadowMap.TEXEL;
        push.putFloat(0, (float) place.cornerX()).putFloat(4, (float) place.cornerZ()).putFloat(8, width).putFloat(12, place.reach());
        push.putFloat(16, place.castY()).putFloat(20, DEEPEST_SHADE * place.shown()).putFloat(24, 0.0f).putFloat(28, 0.0f);
        return push;
    }

    private static float cell(int grid) {
        return LayeredLevels.grid(grid).cell();
    }

    private static float bottom(int grid) {
        return LayeredLevels.grid(grid).bottom();
    }

    int drawnFaces() {
        return (front != null ? frontFaces : 0) + leavingFaces;
    }

    @Override
    public void close() {
        info.close();
        leavingInfo.close();
        rainInfo.close();
        if (front != null) {
            front.close();
        }
        if (back != null) {
            back.close();
        }
        front = null;
        back = null;
        frontFaces = 0;
        leavingFaces = 0;
        dropPending();
        if (staging != null) {
            MemoryUtil.memFree(staging);
            staging = null;
        }
        if (shadowView != null) {
            shadowView.close();
            shadowTexture.close();
            shadowView = null;
            shadowTexture = null;
        }
        shownShadow = null;
        if (shadeView != null) {
            LiteLightsRenderer.get().setCloudShade(null);
            shadeView.close();
            shadeTexture.close();
            shadeView = null;
            shadeTexture = null;
        }
    }
}
