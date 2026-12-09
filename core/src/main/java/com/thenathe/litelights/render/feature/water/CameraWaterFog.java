package com.thenathe.litelights.render.feature.water;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.thenathe.litelights.LiteLightsClient;
import com.thenathe.litelights.render.post.PostContext;
import com.thenathe.litelights.render.post.PostPipelines;
import java.nio.ByteBuffer;
import java.util.Optional;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.WaterFogEnvironment;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;
import org.lwjgl.system.MemoryStack;

/**
 * The water the camera is in when it is a small body (CameraWaterBody): one full-screen pass in the
 * post chain's UNDERWATER slot. The frame was drawn as from the air; here each pixel takes vanilla's
 * water fog (its colour, start and end, as vanilla works them out in water, the eyes' adjustment
 * included) over only the part of its line of sight inside the body's box, up to the surface seen.
 * The main target's alpha (bloom's emissive mask) is left alone.
 */
final class CameraWaterFog {
    static final RenderPipeline PIPELINE = PostPipelines.fullScreen("camera_water_fog", LiteLightsClient.id("water/camera_water_fog"),
            PostPipelines.samplers("CameraWaterScene", "CameraWaterDepth"),
            new ColorTargetState(Optional.empty(), GpuFormat.RGBA8_UNORM, PostPipelines.WRITE_RGB), 48)
        .build();

    private final WaterFogEnvironment water = new WaterFogEnvironment();
    private final FogData fog = new FogData();

    void draw(PostContext context, CameraWaterBody body) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        Camera camera = minecraft.gameRenderer.mainCamera();
        if (level == null) {
            return;
        }
        float renderDistance = minecraft.options.getEffectiveRenderDistance() * 16.0f;
        water.setupFog(fog, camera, level, renderDistance, minecraft.getDeltaTracker());
        Vector3fc colour = water.getBaseColor(level, camera, minecraft.options.getEffectiveRenderDistance(),
            minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false));
        Vec3 eye = camera.position();

        GpuTextureView scene = context.copyOfScene();
        try (RenderPass pass = context.openFullScreen(() -> "LiteLights camera water fog", PIPELINE, context.sceneColor());
             MemoryStack stack = MemoryStack.stackPush()) {
            pass.setUniform("CameraWaterScene", scene, PostContext.nearestSampler());
            pass.setUniform("CameraWaterDepth", context.sceneDepth(), PostContext.nearestSampler());
            ByteBuffer push = stack.malloc(48);
            push.putFloat(0, (float) (body.lowX() - eye.x)).putFloat(4, (float) (body.lowY() - eye.y))
                .putFloat(8, (float) (body.lowZ() - eye.z)).putFloat(12, fog.environmentalStart);
            push.putFloat(16, (float) (body.highX() - eye.x)).putFloat(20, (float) (body.highY() - eye.y))
                .putFloat(24, (float) (body.highZ() - eye.z)).putFloat(28, fog.environmentalEnd);
            push.putFloat(32, colour.x()).putFloat(36, colour.y()).putFloat(40, colour.z()).putFloat(44, 0.0f);
            pass.pushConstants(push);
            pass.draw(3, 1, 0, 0);
        }
    }
}
