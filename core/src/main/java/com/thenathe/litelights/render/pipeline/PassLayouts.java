package com.thenathe.litelights.render.pipeline;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import org.jspecify.annotations.Nullable;

/**
 * The render pass layouts LiteLights' own passes open with. Since 26.4 every pass names its layout
 * (the formats of its attachments and its subpasses), and a pipeline is compiled for one subpass of
 * one layout, so a pass of LiteLights' and the pipelines drawn in it must agree on the formats.
 *
 * <p>LiteLights' passes are all single-subpass: a colour target, a colour target and depth, or depth
 * alone. Their layout follows from the textures drawn into, so it is worked out here from the views
 * and kept, one per set of formats (the game compares layouts by their formats, not by name).
 */
public final class PassLayouts {
    private static final Map<List<GpuFormat>, RenderPassLayout> LAYOUTS = new ConcurrentHashMap<>();

    private PassLayouts() {
    }

    /** The layout of a pass drawing into this colour target, with this depth target or none. */
    public static RenderPassLayout of(GpuTextureView colorTexture, @Nullable GpuTextureView depthTexture) {
        return depthTexture == null ? ofAll(colorTexture) : ofAll(colorTexture, depthTexture);
    }

    /** The layout of a pass drawing into this target alone, colour or depth. */
    public static RenderPassLayout of(GpuTextureView texture) {
        return ofAll(texture);
    }

    /** The layout of a pass drawing into several targets at once (colour targets in order, depth last if any). */
    public static RenderPassLayout ofAll(GpuTextureView first, GpuTextureView... more) {
        GpuFormat[] formats = new GpuFormat[more.length];
        for (int i = 0; i < more.length; i++) {
            formats[i] = more[i].texture().getFormat();
        }
        GpuFormat firstFormat = first.texture().getFormat();
        List<GpuFormat> key = new ArrayList<>();
        key.add(firstFormat);
        key.addAll(Arrays.asList(formats));
        return LAYOUTS.computeIfAbsent(List.copyOf(key), unused -> RenderPassLayout.simple("LiteLights " + key, firstFormat, formats));
    }

    /** A pass's description: its layout from the targets, each target kept and loaded as it is. */
    public static RenderPassDescriptor.Builder descriptor(Supplier<String> label, GpuTextureView first, GpuTextureView... more) {
        return RenderPassDescriptor.builder(label, ofAll(first, more));
    }

    public static RenderPassLayout color(GpuFormat color) {
        return LAYOUTS.computeIfAbsent(List.of(color), formats -> RenderPassLayout.simple("LiteLights " + color, color));
    }

    public static RenderPassLayout colorAndDepth(GpuFormat color, GpuFormat depth) {
        return LAYOUTS.computeIfAbsent(List.of(color, depth),
            formats -> RenderPassLayout.simple("LiteLights " + color + " + " + depth, color, depth));
    }

    /**
     * The subpass a pipeline is compiled for ahead of its first use, to find shader problems at
     * start-up: as many 8-bit colour targets as the pipeline writes, and the game's depth format if it
     * tests depth. A pipeline whose pass has other formats (a 16-bit float target, say) is compiled
     * again for it on first use, so this only has to match in the number of targets.
     */
    public static RenderPassLayout.Subpass precompile(RenderPipeline pipeline) {
        List<GpuFormat> formats = new ArrayList<>();
        List<@Nullable ColorTargetState> colorTargets = pipeline.getColorTargetStates();
        int colorCount = 0;
        for (int i = 0; i < colorTargets.size(); i++) {
            if (colorTargets.get(i) != null) {
                colorCount = i + 1;
            }
        }
        for (int i = 0; i < colorCount; i++) {
            formats.add(GpuFormat.RGBA8_UNORM);
        }
        if (pipeline.getDepthStencilState() != null) {
            formats.add(GpuFormat.D32_FLOAT);
        }
        if (formats.isEmpty()) {
            formats.add(GpuFormat.RGBA8_UNORM);
        }
        GpuFormat first = formats.getFirst();
        GpuFormat[] more = formats.subList(1, formats.size()).toArray(GpuFormat[]::new);
        return only(LAYOUTS.computeIfAbsent(List.copyOf(formats), key -> RenderPassLayout.simple("LiteLights " + key, first, more)));
    }

    /** The one subpass of a single-subpass layout, for compiling a pipeline before its pass is open. */
    public static RenderPassLayout.Subpass only(RenderPassLayout layout) {
        return layout.subpass(0);
    }
}
