package com.thenathe.litelights.mixin.farterrain;

import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.feature.farterrain.seed.PredictionGuard;
import net.minecraft.server.level.ServerChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The real world's chunks, refused to features placed on predicted land (PredictionGuard): asked
 * from a LiteLights worker, these would load or generate real chunks, or wait on the server thread.
 */
@Mixin(ServerChunkCache.class)
abstract class ServerChunkCacheGuardMixin {
    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", at = @At("HEAD"), require = 0)
    private void litelights$refuseChunkToPredictedLand(CallbackInfoReturnable<?> callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        PredictionGuard.refuse("ServerChunkCache.getChunk");
    }

    @Inject(method = "getChunkNow", at = @At("HEAD"), require = 0)
    private void litelights$refuseLoadedChunkToPredictedLand(CallbackInfoReturnable<?> callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        PredictionGuard.refuse("ServerChunkCache.getChunkNow");
    }

    @Inject(method = "getChunkFuture", at = @At("HEAD"), require = 0)
    private void litelights$refuseChunkFutureToPredictedLand(CallbackInfoReturnable<?> callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        PredictionGuard.refuse("ServerChunkCache.getChunkFuture");
    }

    @Inject(method = "blockChanged", at = @At("HEAD"), require = 0)
    private void litelights$refuseBlockChangeFromPredictedLand(CallbackInfo callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        PredictionGuard.refuse("ServerChunkCache.blockChanged");
    }
}
