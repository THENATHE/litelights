package com.thenathe.litelights.mixin.render;

import com.mojang.renderpearl.api.commands.RenderPass;
import java.util.List;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.FeatureRendererMap;
import net.minecraft.client.renderer.feature.FeatureRendererType;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.oit.OitStage;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Lets the mob shadow pass replay a frame's prepared draws one group at a time, so groups of a kind
 * that can never cast a shadow (particles, text, blob shadows, outlines) are left out whole.
 */
@Mixin(targets = "net.minecraft.client.renderer.feature.FeatureRenderDispatcher$PreparedGroup")
public interface PreparedGroupAccessor {
    @Accessor("featureType")
    FeatureRendererType<?> litelights$featureType();

    /** The group's first and last submits in the frame's list (QA, to say what a group holds). */
    @Accessor("fromInclusive")
    int litelights$fromInclusive();

    @Accessor("toInclusive")
    int litelights$toInclusive();

    @Invoker("execute")
    void litelights$execute(FeatureFrameContext context, @Nullable OitStage stage, RenderPass renderPass, FeatureRendererMap renderers,
                            List<SubmitNode> submits);
}
