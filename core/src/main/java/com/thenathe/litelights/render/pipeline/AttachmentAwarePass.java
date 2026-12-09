package com.thenathe.litelights.render.pipeline;

import com.mojang.renderpearl.api.textures.GpuTexture;

/**
 * The game's render pass, told apart by whether a texture is one of its attachments (mixed into
 * FrontendRenderPass). Since 26.4 a pass refuses to sample a texture it draws into, so LiteLights'
 * default bindings leave those out (see {@link GuardedRenderPass#forDefaultBindings}).
 */
public interface AttachmentAwarePass {
    boolean litelights$drawsInto(GpuTexture texture);
}
