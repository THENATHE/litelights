package com.thenathe.litelights.render.post;

import com.thenathe.litelights.render.RenderSettings;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;

/**
 * The one place to ask whether a temporal pass will resolve this frame: blend it with the frames
 * before it, after the world passes have drawn into it and before it is shown. A pass that may
 * leave a pattern which changes every frame and averages out over two or more (the Ultra sunbeams'
 * interleaved slices, sunbeams-ultra-121) asks here, and draws its full pattern-free version
 * whenever the answer is no.
 *
 * <p>A temporal pass answers by registering a test once, at client start-up: TAA (light-post's
 * {@code TaaPass}) and FSR 3 (render.feature.upscale.Upscaler, which accumulates in the
 * {@link PostSlot#UPSCALE} slot). The test must say yes only for a frame the pass really resolves,
 * and the pass must run after the world stage's {@link PostSlot#LIGHT_RAYS} slot.
 */
public final class TemporalResolve {
    private static final List<Predicate<RenderSettings>> RESOLVERS = new CopyOnWriteArrayList<>();

    private TemporalResolve() {
    }

    /** Adds a temporal pass's test: whether it resolves the frame drawn with these settings. */
    public static void register(Predicate<RenderSettings> resolvesThisFrame) {
        RESOLVERS.add(resolvesThisFrame);
    }

    /** A temporal pass will blend this frame with earlier ones before it is shown. */
    public static boolean thisFrame(RenderSettings settings) {
        for (Predicate<RenderSettings> resolver : RESOLVERS) {
            if (resolver.test(settings)) {
                return true;
            }
        }
        return false;
    }
}
