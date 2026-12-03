package com.thenathe.litelights.mixin.render;

import com.mojang.renderpearl.frontend.FrontendRenderPass;
import com.thenathe.litelights.render.timing.AbTiming;
import java.util.HashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * A render pass keeps its uniforms by name in a map sized for 12. Every pass gets vanilla's four
 * default uniforms and LiteLights', water's and the haze's twelve on top (RenderSystemMixin), so
 * the map grew once in every pass the game opened; it starts at room for 24 instead. What is
 * bound, and the order the pass applies it in, are unchanged.
 */
@Mixin(FrontendRenderPass.class)
abstract class FrontendRenderPassMixin {
    /** A/B switch: side B starts every pass's uniform map at the default size, as before cpu-122. */
    private static final String DEFAULT_SIZE = "passes.uniform_map_default";
    private static final int UNIFORM_CAPACITY = 32;

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "()Ljava/util/HashMap;"))
    private HashMap<String, Object> litelights$roomForEveryUniform() {
        return AbTiming.flipped(DEFAULT_SIZE) ? new HashMap<>() : new HashMap<>(UNIFORM_CAPACITY);
    }
}
