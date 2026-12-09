package com.thenathe.litelights.mixin.skyfog;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.config.LiteLightsOptions;
import com.thenathe.litelights.gui.CloudRows;
import com.thenathe.litelights.render.feature.lightning.CloudLightning;
import com.thenathe.litelights.render.feature.skyfog.LiteClouds;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;

/**
 * Routes vanilla's cloud calls to LiteLights' cloud layers while they are in charge (see
 * LiteClouds). Since 26.4 the level renderer calls the cloud renderer from two places (the clouds'
 * own pass with Improved Transparency, the translucent phase without), so the calls are caught on
 * the cloud renderer. Every call still goes through the original when LiteLights' layers aren't in
 * charge, so other mods' hooks on vanilla's CloudRenderer keep working then.
 */
@Mixin(CloudRenderer.class)
abstract class CloudRendererHooksMixin {
    @WrapMethod(method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V")
    private void litelights$prepareClouds(int color, CloudStatus status, float bottomY, int range, Vec3 camera, long gameTime, float partialTicks,
                                          Operation<Void> original) {
        if (VulkanOnly.switchedOff()) {
            original.call(color, status, bottomY, range, camera, gameTime, partialTicks);
            return;
        }
        // LiteLights' own cloud height, as a shift of the dimension's (192 is vanilla's overworld height).
        // With Sodium Extra installed the height is its setting, already in bottomY.
        if (!CloudRows.sodiumExtraOwnsHeight()) {
            bottomY += LiteLightsOptions.CLOUD_HEIGHT.value() - LiteLightsOptions.CLOUD_HEIGHT.defaultValue();
        }
        CloudLightning.get().cloudsAt(bottomY);
        if (LiteClouds.get().activeThisFrame()) {
            LiteClouds.get().prepare(color, status, bottomY, range, camera, gameTime, partialTicks);
        } else {
            original.call(color, status, bottomY, range, camera, gameTime, partialTicks);
        }
    }

    @WrapMethod(method = "render(Lnet/minecraft/client/CloudStatus;Lcom/mojang/renderpearl/api/commands/RenderPass;)V")
    private void litelights$renderClouds(CloudStatus status, RenderPass pass, Operation<Void> original) {
        if (VulkanOnly.switchedOff()) {
            original.call(status, pass);
            return;
        }
        if (LiteClouds.get().takeDrawnEarly()) {
            return;
        }
        if (LiteClouds.get().activeThisFrame()) {
            LiteClouds.get().render(status, pass);
        } else {
            original.call(status, pass);
        }
    }
}
