package com.thenathe.litelights.mixin.farterrain;

import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.feature.farterrain.seed.PredictionGuard;
import net.minecraft.world.level.storage.SavedDataStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The real world's saved data, never made or replaced by a feature placed on predicted land
 * (PredictionGuard); reading data that is already there is left alone.
 */
@Mixin(SavedDataStorage.class)
abstract class SavedDataStorageGuardMixin {
    @Inject(method = "computeIfAbsent", at = @At("HEAD"), require = 0)
    private void litelights$refuseNewDataFromPredictedLand(CallbackInfoReturnable<?> callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        PredictionGuard.refuse("SavedDataStorage.computeIfAbsent");
    }

    @Inject(method = "set", at = @At("HEAD"), require = 0)
    private void litelights$refuseDataFromPredictedLand(CallbackInfo callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        PredictionGuard.refuse("SavedDataStorage.set");
    }
}
