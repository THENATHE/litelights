package com.thenathe.litelights.mixin.farterrain;

import com.llamalad7.mixinextras.sugar.Local;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.feature.farterrain.FarTerrain;
import com.thenathe.litelights.render.feature.farterrain.land.FarLand;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Vanilla's fog for the frame: while LiteLights' own far land is drawn, its render-distance fog
 * moves out to where the far land ends (FarTerrain.adjustVanillaFog). Without far land, untouched.
 *
 * <p>Changed right after vanilla sets the render-distance fog, before the method returns, rather
 * than at its return (up to 1.3.2): Sodium copies the fog at the return for its own terrain, and
 * which of two changes at one return runs first depends on how the mixins happen to be applied.
 * Here Sodium always sees the far land's fog, so its near terrain doesn't fade out at the render
 * distance in front of far land that carries on.
 */
@Mixin(FogRenderer.class)
abstract class FogRendererFarLandMixin {
    @Inject(method = "setupFog", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/fog/FogData;renderDistanceEnd:F",
        opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER))
    private void litelights$farLandFog(CallbackInfoReturnable<FogData> callback, @Local FogData fog) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        FarTerrain.get().adjustVanillaFog(fog, Minecraft.getInstance().gameRenderer.mainCamera().getFogType());
        FarLand.get().noteFrameFog(fog.renderDistanceEnd, fog.environmentalEnd, fog.color.w);
    }
}
