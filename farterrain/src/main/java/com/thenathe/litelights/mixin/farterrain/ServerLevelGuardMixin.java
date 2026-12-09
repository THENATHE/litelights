package com.thenathe.litelights.mixin.farterrain;

import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.feature.farterrain.seed.PredictionGuard;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No entity added to the real world by a feature placed on predicted land (PredictionGuard). */
@Mixin(ServerLevel.class)
abstract class ServerLevelGuardMixin {
    @Inject(method = "addFreshEntity", at = @At("HEAD"), require = 0)
    private void litelights$refuseEntityFromPredictedLand(CallbackInfoReturnable<Boolean> callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        PredictionGuard.refuse("ServerLevel.addFreshEntity");
    }
}
