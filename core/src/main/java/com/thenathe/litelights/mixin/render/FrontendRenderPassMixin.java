package com.thenathe.litelights.mixin.render;

import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.frontend.FrontendRenderPass;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.pipeline.AttachmentAwarePass;
import com.thenathe.litelights.render.timing.AbTiming;
import java.util.HashMap;
import java.util.List;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * A render pass keeps its uniforms by name in a map sized for 12. Every pass gets vanilla's four
 * default uniforms and LiteLights', water's and the haze's twelve on top (RenderSystemMixin), so
 * the map grew once in every pass the game opened; it starts at room for 24 instead. What is
 * bound, and the order the pass applies it in, are unchanged.
 *
 * <p>It also answers which textures the pass draws into (AttachmentAwarePass), which LiteLights'
 * default bindings need since 26.4.
 */
@Mixin(FrontendRenderPass.class)
abstract class FrontendRenderPassMixin implements AttachmentAwarePass {
    @Shadow
    @Final
    private List<GpuTexture> attachmentTextures;

    /** A/B switch: side B starts every pass's uniform map at the default size, as before cpu-122. */
    private static final String DEFAULT_SIZE = "passes.uniform_map_default";
    private static final int UNIFORM_CAPACITY = 32;

    @Redirect(method = "<init>", at = @At(value = "NEW", target = "()Ljava/util/HashMap;"))
    private HashMap<String, Object> litelights$roomForEveryUniform() {
        if (VulkanOnly.switchedOff()) {
            return new HashMap<>();
        }
        return AbTiming.flipped(DEFAULT_SIZE) ? new HashMap<>() : new HashMap<>(UNIFORM_CAPACITY);
    }

    @Override
    public boolean litelights$drawsInto(GpuTexture texture) {
        return attachmentTextures.contains(texture);
    }
}
