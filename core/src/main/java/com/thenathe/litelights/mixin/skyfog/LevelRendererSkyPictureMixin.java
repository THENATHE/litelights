package com.thenathe.litelights.mixin.skyfog;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.render.LiteLightsRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * With Improved Fog vanilla hands its terrain the sky picture as the main pass starts (and again for
 * the Improved Transparency pass). LiteLights' terrain and far terrain read the same picture, so the
 * land's far edge fades into the sky behind it as vanilla's does (hooks/sky_fog.glsl); SkyFogFeature
 * lets it go again after the level.
 */
@Mixin(LevelRenderer.class)
abstract class LevelRendererSkyPictureMixin {
    @ModifyReturnValue(method = "getImprovedFogTextures", at = @At("RETURN"))
    private ChunkSectionsToRender.@Nullable ImprovedFogTextures litelights$skyPicture(ChunkSectionsToRender.@Nullable ImprovedFogTextures textures) {
        if (VulkanOnly.switchedOff()) {
            return textures;
        }
        LiteLightsRenderer.get().setSkyPicture(textures == null ? null : textures.skyView());
        return textures;
    }
}
