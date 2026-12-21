package com.thenathe.litelights.mixin.render;

import com.thenathe.litelights.api.ModuleEvents;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.LiteLightsRenderer;
import com.thenathe.litelights.render.compat.SharedSpaces;
import com.thenathe.litelights.render.feature.lightpost.LightPost;
import com.thenathe.litelights.render.feature.particles.ParticleSystem;
import com.thenathe.litelights.render.feature.vegetation.SwingingLanterns;
import com.thenathe.litelights.render.feature.water.WaterRenderer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Tells the shadow caster store which sections changed, and water's column map, the modules (far
 * terrain), fire's marks and veins, the swinging lanterns and the heat shimmer's sources which blocks did.
 * These are the client level's own entry points for block and section updates, so they fire
 * whichever renderer (vanilla or Sodium) is listening downstream.
 *
 * <p>Light updates come through here too, and the casters leave them alone: setSectionDirtyWithNeighbors
 * is only called for new light data (27 sections at a time), and setSectionRangeDirty is ignored while
 * a chunk's light is switched on (ClientPacketListenerMixin). Light never changes caster geometry.
 */
@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
    @Inject(method = "sendBlockUpdated", at = @At("HEAD"))
    private void litelights$blockUpdated(BlockPos pos, BlockState oldState, BlockState newState, int updateFlags, CallbackInfo callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        if (oldState != newState) {
            LiteLightsRenderer.get().onBlockChanged(pos);
            WaterRenderer.get().onBlockChanged(pos, oldState, newState);
            ModuleEvents.BLOCK_CHANGED.invoker().onBlockChanged((ClientLevel) (Object) this, pos, oldState, newState);
            ParticleSystem.get().onBlockChanged(pos, oldState, newState);
            SwingingLanterns.get().onBlockChanged((ClientLevel) (Object) this, pos, oldState, newState);
            LightPost.get().onBlockChanged(pos, oldState, newState);
        } else if (SharedSpaces.get().rebuildsUnchangedBlock(newState)) {
            // Joinery's client updates a shared space to the same block when only its other pieces changed.
            LiteLightsRenderer.get().onBlockChanged(pos);
        }
    }

    @Inject(method = "setBlocksDirty", at = @At("HEAD"))
    private void litelights$blocksDirty(BlockPos pos, BlockState oldState, BlockState newState, CallbackInfo callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        LiteLightsRenderer.get().onBlockChanged(pos);
    }

    @Inject(method = "setSectionRangeDirty", at = @At("HEAD"))
    private void litelights$sectionRangeDirty(int minX, int minY, int minZ, int maxX, int maxY, int maxZ, CallbackInfo callback) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        LiteLightsRenderer.get().onSectionsDirty(minX, minY, minZ, maxX, maxY, maxZ);
    }
}
