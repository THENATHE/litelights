package com.thenathe.litelights.mixin.render;

import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.LiteLightsRenderer;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * When a chunk's light is switched on, vanilla marks the chunk and the eight around it dirty
 * (ClientLevel.setSectionRangeDirty) for every section's new light. Light never changes the shadow
 * casters, and the chunk's own arrival already rebuilt the casters it touches, so the shadow
 * caster store leaves these marks alone.
 */
@Mixin(ClientPacketListener.class)
abstract class ClientPacketListenerMixin {
    @Inject(method = "enableChunkLight", at = @At("HEAD"))
    private void litelights$lightEnabling(LevelChunk chunk, int chunkX, int chunkZ, CallbackInfo callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        LiteLightsRenderer.get().setLooksOnlyChanges(true);
    }

    @Inject(method = "enableChunkLight", at = @At("RETURN"))
    private void litelights$lightEnabled(LevelChunk chunk, int chunkX, int chunkZ, CallbackInfo callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        LiteLightsRenderer.get().setLooksOnlyChanges(false);
    }
}
