package com.thenathe.litelights.mixin.render;

import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Whether LevelRenderer drew a glowing-entity outline this frame (render.feature.upscale.WorldScale). */
@Mixin(LevelRenderer.class)
public interface LevelRendererOutlineAccessor {
    @Accessor("currentFrameRendersEntityOutline")
    boolean litelights$rendersEntityOutline();
}
