package com.thenathe.litelights.render.feature.farterrain.land;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.thenathe.litelights.api.LiteLightsApi;
import com.thenathe.litelights.api.LiteLightsMod;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.renderer.BindGroupLayouts;
import org.joml.Matrix4fc;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Draws the beams of the lit beacons far terrain knows of (FarBeacons) past the render distance,
 * where the game's own beams stop: each section of a beam a strip standing on its beacon, turned to
 * face the camera and widened with distance as the game widens its own, so it stays a few pixels
 * across. Drawn after far land's lights, depth tested against everything opaque so hills hide them,
 * blended over the scene and hazed by the same air as the land.
 *
 * <p>A section is one texel of {@code FarBeams}: x, the section's bottom (low 16 bits, signed) and
 * its height (high 16), z, and its colour (0xRRGGBB). Six vertices each, no vertex buffer.
 */
final class FarBeams implements AutoCloseable {
    static final int CONSTANT_BYTES = 80;
    /** The game draws its last section this tall (BeaconRenderer), up past any land. */
    static final int TOP_SECTION_HEIGHT = 2048;

    private static final BindGroupLayout BINDINGS = BindGroupLayout.builder()
        .withUniform("FarBeams", UniformType.TEXEL_BUFFER, GpuFormat.RGBA32_UINT)
        .build();

    static final RenderPipeline PIPELINE = RenderPipeline.builder()
        .withLocation(LiteLightsMod.id("pipeline/farterrain/far_beams"))
        .withVertexShader(LiteLightsMod.id("farterrain/far_beams"))
        .withFragmentShader(LiteLightsMod.id("farterrain/far_beams"))
        .withBindGroupLayout(BindGroupLayouts.FOG)
        .withBindGroupLayout(BINDINGS)
        .withColorTargetState(new ColorTargetState(Optional.of(BlendFunction.TRANSLUCENT), ColorTargetState.WRITE_COLOR))
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false))
        .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
        .withCull(false)
        .withPushConstantSize(CONSTANT_BYTES)
        .build();

    private @Nullable GpuBuffer buffer;
    private int capacity;
    private int sections;
    private @Nullable FarBeacons uploadedFrom;
    private int uploadedGeneration = -1;

    /**
     * Draws the beams between {@code nearReach} and {@code farReach} blocks across from the camera.
     * Call with no render pass open; {@code viewProjection} is the level's own matrix for
     * camera-relative positions.
     */
    void draw(RenderTarget mainTarget, FarBeacons beacons, Matrix4fc viewProjection, float nearReach, float farReach) {
        upload(beacons);
        GpuTextureView colorView = mainTarget.getColorTextureView();
        GpuTextureView depthView = mainTarget.getDepthTextureView();
        if (sections == 0 || buffer == null || colorView == null || depthView == null) {
            return;
        }
        try (RenderPass pass = LiteLightsApi.passes().open(() -> "LiteLights far beacon beams", colorView, depthView);
             MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer constants = stack.malloc(CONSTANT_BYTES);
            viewProjection.get(0, constants);
            constants.putFloat(64, nearReach).putFloat(68, farReach).putFloat(72, 0.0f).putFloat(76, 0.0f);
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE, pass.activeSubpass()));
            RenderSystem.bindDefaultUniforms(pass);
            LiteLightsApi.frame().bindWorldUniforms(pass);
            pass.setUniform("FarBeams", buffer);
            pass.pushConstants(constants);
            pass.draw(sections * 6, 1, 0, 0);
        }
    }

    private void upload(FarBeacons beacons) {
        int generation = beacons.generation();
        if (beacons == uploadedFrom && generation == uploadedGeneration) {
            return;
        }
        uploadedFrom = beacons;
        uploadedGeneration = generation;
        List<FarBeacons.Beacon> all = beacons.all();
        int count = 0;
        for (FarBeacons.Beacon beacon : all) {
            count += beacon.sections().size();
        }
        sections = count;
        if (count == 0) {
            return;
        }
        if (buffer == null || capacity < count) {
            if (buffer != null) {
                buffer.close();
            }
            capacity = Math.max(64, Integer.highestOneBit(count) << 1);
            buffer = RenderSystem.getDevice().createBuffer(() -> "LiteLights far beacon beams",
                GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_COPY_DST, (long) capacity * 16);
        }
        ByteBuffer data = MemoryUtil.memAlloc(count * 16).order(ByteOrder.nativeOrder());
        try {
            for (FarBeacons.Beacon beacon : all) {
                int bottom = beacon.y();
                List<FarBeacons.Section> beam = beacon.sections();
                for (int i = 0; i < beam.size(); i++) {
                    FarBeacons.Section section = beam.get(i);
                    int height = i == beam.size() - 1 ? TOP_SECTION_HEIGHT : Math.min(section.height(), 0xFFFF);
                    data.putInt(beacon.x()).putInt((bottom & 0xFFFF) | height << 16).putInt(beacon.z()).putInt(section.colour());
                    bottom += section.height();
                }
            }
            data.flip();
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(buffer.slice(0, (long) count * 16), data);
        } finally {
            MemoryUtil.memFree(data);
        }
    }

    @Override
    public void close() {
        if (buffer != null) {
            buffer.close();
            buffer = null;
        }
        sections = 0;
        uploadedFrom = null;
        uploadedGeneration = -1;
    }
}
