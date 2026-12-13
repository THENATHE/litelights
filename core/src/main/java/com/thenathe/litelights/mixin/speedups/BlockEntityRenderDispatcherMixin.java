package com.thenathe.litelights.mixin.speedups;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.config.LiteLightsOptions;
import com.thenathe.litelights.speedups.RendererSlot;
import com.thenathe.litelights.speedups.SpeedUpCounters;
import java.util.Map;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Answers the renderer lookups from the block entity type's remembered renderer (speedups.RendererSlot). */
@Mixin(BlockEntityRenderDispatcher.class)
abstract class BlockEntityRenderDispatcherMixin {
    @WrapOperation(method = {
            "getRenderer(Lnet/minecraft/world/level/block/entity/BlockEntity;)Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;",
            "getRenderer(Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;)Lnet/minecraft/client/renderer/blockentity/BlockEntityRenderer;"
        },
        at = @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object litelights$rememberedRenderer(Map<?, ?> renderers, Object type, Operation<Object> original) {
        if (VulkanOnly.switchedOff() || !(type instanceof RendererSlot slot) || !LiteLightsOptions.RENDERER_LOOKUP.on()
            || !RendererSlot.rememberable(renderers)) {
            return original.call(renderers, type);
        }
        RendererSlot.Remembered remembered = RendererSlot.rememberedFrom(slot, renderers);
        if (SpeedUpCounters.counting()) {
            SpeedUpCounters.rendererLookup(remembered != null);
        }
        if (remembered != null) {
            return remembered.renderer();
        }
        Object renderer = original.call(renderers, type);
        slot.litelights$remember(new RendererSlot.Remembered(renderers, renderer));
        return renderer;
    }
}
