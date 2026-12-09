package com.thenathe.litelights.mixin.farterrain;

import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.feature.farterrain.seed.PredictionGuard;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A real level's blocks, never changed by features placed on predicted land (PredictionGuard). */
@Mixin(Level.class)
abstract class LevelGuardMixin {
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z", at = @At("HEAD"), require = 0)
    private void litelights$refuseBlockFromPredictedLand(CallbackInfoReturnable<Boolean> callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        PredictionGuard.refuse("Level.setBlock");
    }
}
