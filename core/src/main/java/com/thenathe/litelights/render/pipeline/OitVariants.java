package com.thenathe.litelights.render.pipeline;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * A translucent pipeline of LiteLights' and its three Improved Transparency variants. Since 26.4 a
 * particle layer or render type asks for its pipeline by OIT stage (none for the ordinary draw), and
 * the variants are the base pipeline with vanilla's stage snippets on top, as vanilla builds its own.
 */
public record OitVariants(RenderPipeline plain, RenderPipeline depthBounds, RenderPipeline transmittance, RenderPipeline accumulate)
    implements Function<@Nullable OitStage, @Nullable RenderPipeline> {

    /**
     * @param base a fresh builder with what every variant shares (shaders, vertex binding, bind groups)
     * @param plainSetup what only the ordinary pipeline has: its blending and depth test
     * @param oitSetup what the three OIT variants add, such as OIT_ADDITIVE; may do nothing
     * @param accumulateSetup what only the accumulate variant adds; may do nothing
     */
    public static OitVariants build(Identifier location, Supplier<RenderPipeline.Builder> base, Consumer<RenderPipeline.Builder> plainSetup,
        Consumer<RenderPipeline.Builder> oitSetup, Consumer<RenderPipeline.Builder> accumulateSetup) {
        RenderPipeline.Builder plain = base.get().withLocation(location);
        plainSetup.accept(plain);
        return new OitVariants(plain.build(), variant(location, base, OitStage.DEPTH_BOUNDS, oitSetup, accumulateSetup),
            variant(location, base, OitStage.TRANSMITTANCE, oitSetup, accumulateSetup),
            variant(location, base, OitStage.ACCUMULATE, oitSetup, accumulateSetup));
    }

    private static RenderPipeline variant(Identifier location, Supplier<RenderPipeline.Builder> base, OitStage stage,
        Consumer<RenderPipeline.Builder> oitSetup, Consumer<RenderPipeline.Builder> accumulateSetup) {
        RenderPipeline.Builder builder = base.get();
        oitSetup.accept(builder);
        switch (stage) {
            case DEPTH_BOUNDS -> builder.withSnippet(RenderPipelines.OIT_DEPTH_BOUNDS_SNIPPET);
            case TRANSMITTANCE -> builder.withSnippet(RenderPipelines.OIT_TRANSMITTANCE_SNIPPET);
            case ACCUMULATE -> {
                builder.withSnippet(RenderPipelines.OIT_ACCUMULATE_SNIPPET);
                accumulateSetup.accept(builder);
            }
        }
        String stageName = stage.name().toLowerCase(Locale.ROOT);
        return builder.withLocation(location.withPath(path -> path.replace("pipeline/", "pipeline/oit_" + stageName + "_"))).build();
    }

    @Override
    public @Nullable RenderPipeline apply(@Nullable OitStage stage) {
        if (stage == null) {
            return plain;
        }
        return switch (stage) {
            case DEPTH_BOUNDS -> depthBounds;
            case TRANSMITTANCE -> transmittance;
            case ACCUMULATE -> accumulate;
        };
    }

    public RenderPipeline[] all() {
        return new RenderPipeline[] {plain, depthBounds, transmittance, accumulate};
    }

    public static Consumer<RenderPipeline.Builder> nothing() {
        return builder -> {
        };
    }
}
