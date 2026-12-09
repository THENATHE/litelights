package com.thenathe.litelights;

import com.mojang.renderpearl.api.device.GpuDevice;
import com.thenathe.litelights.api.LiteLightsMod;
import com.thenathe.litelights.api.ModuleEvents;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.gui.SettingsClient;
import com.thenathe.litelights.gui.VulkanOnlyNotice;
import com.thenathe.litelights.overlays.OverlaysModule;
import com.thenathe.litelights.render.LiteLightsRenderer;
import com.thenathe.litelights.render.feature.clouds.LayeredClouds;
import com.thenathe.litelights.render.feature.clouds.SharedCloudChoice;
import com.thenathe.litelights.render.api.LiteRenderEvents;
import com.thenathe.litelights.render.feature.lightning.CloudLightning;
import com.thenathe.litelights.render.feature.lightpost.LightPost;
import com.thenathe.litelights.render.feature.particles.ParticleSystem;
import com.thenathe.litelights.render.feature.climate.LocalClimate;
import com.thenathe.litelights.render.feature.skyfog.SkyFogFeature;
import com.thenathe.litelights.render.feature.vegetation.VegetationModule;
import com.thenathe.litelights.render.feature.upscale.Upscaler;
import com.thenathe.litelights.render.feature.water.WaterRenderer;
import com.thenathe.litelights.render.feature.weather.GlassWeather;
import com.thenathe.litelights.render.feature.weather.Puddles;
import com.thenathe.litelights.render.feature.weather.SnowyLeaves;
import com.thenathe.litelights.render.feature.weather.snow.VisualSnow;
import com.thenathe.litelights.render.frame.DimensionGate;
import com.thenathe.litelights.render.frame.FrameClock;
import com.thenathe.litelights.render.modules.ModuleHost;
import com.thenathe.litelights.render.post.LitePostChain;
import com.thenathe.litelights.render.pipeline.ReloadDefines;
import com.thenathe.litelights.render.pipeline.ShaderLoopCaps;
import com.thenathe.litelights.render.pipeline.TerrainParts;
import com.thenathe.litelights.render.startup.StartupTrace;
import com.thenathe.litelights.render.timing.AbTiming;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

public final class LiteLightsClient implements ClientModInitializer {
    public static final String MOD_ID = LiteLightsMod.MOD_ID;
    public static final Logger LOG = LiteLightsMod.LOG;

    private static boolean wasInWorld;
    private static @Nullable ClientLevel lastLevel;

    /** An id in LiteLights' namespace. */
    public static Identifier id(String path) {
        return LiteLightsMod.id(path);
    }

    @Override
    public void onInitializeClient() {
        LOG.info("Starting");
        ModuleHost.installApi();
        // The order the streams' own entrypoints used to run in, so listeners keep their order.
        LiteLightsRenderer.get().registerEvents();
        LocalClimate.register();
        OverlaysModule.initialize();
        ParticleSystem.get().register();
        VegetationModule.initialize();
        SettingsClient.initialize();
        ShaderLoopCaps.register();
        TerrainParts.register();
        ReloadDefines.registerEvents();
        LitePostChain.install();
        LightPost.get().register();
        Upscaler.get().register();
        WaterRenderer.get().register();
        GlassWeather.get().register();
        Puddles.get().register();
        SnowyLeaves.get().register();
        VisualSnow.register();
        SkyFogFeature.register();
        // After sky-fog: the in-cloud fog joins the storm fog sky-fog has just worked out.
        LayeredClouds.register();
        // The modules' frame update goes last among the streams', where far terrain's always was;
        // the modules themselves start once the graphics backend is known (deviceCreated).
        ModuleHost.placeFrameUpdate();
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> StartupTrace.stopWatching());
        // A developer's A/B timing run puts its option back, so nothing saved later keeps side B.
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> AbTiming.stop());
        // Not Fabric's DISCONNECT event: leaving a singleplayer world fires it on the network thread,
        // and a task handed to the render thread from there is dropped by Minecraft.disconnect.
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (VulkanOnly.switchedOff()) {
                return;
            }
            boolean inWorld = client.level != null;
            if (wasInWorld && !inWorld) {
                onWorldLeft();
            }
            wasInWorld = inWorld;
        });
        // Joining a world and changing dimension both bring a new level object. Checked at the start
        // of the tick and before each frame, so a module hears of the new level before it draws.
        ClientTickEvents.START_CLIENT_TICK.register(client -> noticeLevel(client.level));
        LiteRenderEvents.FRAME_UPDATE.register((frame, settings) -> noticeLevel(Minecraft.getInstance().level));
    }

    /**
     * The game's graphics device was just created (RenderSystem.initRenderer), before the window and
     * the first resource load: decides whether LiteLights runs this session. On Vulkan it starts what
     * waited for that answer; on any other backend LiteLights stays switched off (VulkanOnly).
     */
    public static void deviceCreated(GpuDevice device) {
        String backend = device.getDeviceInfo().backendName();
        if (!VulkanOnly.decide(backend)) {
            VulkanOnlyNotice.logSwitchedOff(backend);
            return;
        }
        // Almanac draws the clouds itself unless a mod above it in Layered Clouds' registry has
        // claimed them, so LiteLights only claims them where it draws: above Almanac's own choice.
        SharedCloudChoice.register();
        // Far terrain keeps its stores and threads to itself until it starts, so it starts only here.
        ModuleHost.startModules();
    }

    private static void noticeLevel(@Nullable ClientLevel level) {
        if (VulkanOnly.switchedOff() || level == lastLevel) {
            return;
        }
        lastLevel = level;
        if (level != null) {
            try {
                ModuleEvents.LEVEL_CHANGED.invoker().onLevelChanged(level);
            } catch (RuntimeException failure) {
                LOG.error("A module couldn't follow the change of level", failure);
            }
        }
    }

    /** Lets go of the world the player left, and of the GPU memory that only mattered there. */
    private static void onWorldLeft() {
        StartupTrace.stopWatching();
        try {
            DimensionGate.onWorldLeft();
            FrameClock.onWorldLeft();
            SkyFogFeature.get().onWorldLeft();
            CloudLightning.get().onWorldLeft();
            WaterRenderer.get().onWorldLeft();
            GlassWeather.get().onWorldLeft();
            Puddles.get().onWorldLeft();
            SnowyLeaves.get().onWorldLeft();
            VisualSnow.onWorldLeft();
            LightPost.get().onWorldLeft();
            Upscaler.get().onWorldLeft();
            ModuleEvents.WORLD_LEFT.invoker().onWorldLeft();
            ParticleSystem.get().onWorldLeft();
            LiteLightsRenderer.get().onWorldLeft();
        } catch (RuntimeException failure) {
            LOG.error("Couldn't release the world that was left", failure);
        }
    }
}
