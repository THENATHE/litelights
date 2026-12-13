package com.thenathe.litelights.speedups;

import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.attribute.EnvironmentAttributeLayer;
import org.jspecify.annotations.Nullable;

/**
 * Remembers the ambient particles (ash, spores, white ash and the like) asked for in each biome
 * during one random display tick. Every tick the client picks 1,334 random blocks around the
 * player for display effects, and for each that isn't a full block it asks the level's
 * environment attributes which ambient particles may appear there. Vanilla works that out afresh
 * every time (only values that don't depend on position are kept for the tick), though in practice
 * the answer depends on nothing but the biome at the block.
 *
 * <p>The answer is only taken from here when that is certain: {@link #begin} checks, once a tick,
 * that every layer of the attribute that depends on position is vanilla's biome layer, and that
 * the rest are constant or depend on time alone, which doesn't move within one tick. The biome is
 * then looked up through the biome layer's own resolver at the very block vanilla would use, so
 * the cache key is exactly what the biome layer reads. The cache is emptied at the start of every
 * random display tick and is used by nothing else.
 *
 * <p>Caching the ambient particle lookup during the random display tick is an idea from Vectors
 * 1.6.0 (MIT; CREDITS.md). Vectors keys its cache by four-block cell, which is no longer exact now
 * that biomes are stored per block; the biome key and the layer check here are LiteLights' own.
 */
public final class AmbientParticleCache {
    /** A tick seldom passes through more biomes than this; any more are looked up as vanilla does. */
    static final int SIZE = 8;

    private final Object[] biomes = new Object[SIZE];
    private final Object[] values = new Object[SIZE];
    private int stored;
    private boolean usable;

    /**
     * Empties the cache for a new random display tick and says whether it may be used this tick:
     * only if every layer that can vary with position is a biome layer ({@code isBiomeLayer}).
     */
    public boolean begin(@Nullable List<?> layers, Predicate<Object> isBiomeLayer) {
        Arrays.fill(biomes, 0, stored, null);
        Arrays.fill(values, 0, stored, null);
        stored = 0;
        usable = layers != null && onlyBiomesVary(layers, isBiomeLayer);
        return usable;
    }

    /** Leaves the cache unused until the next {@link #begin}. */
    public void end() {
        usable = false;
    }

    public boolean usable() {
        return usable;
    }

    /** The value stored for this biome this tick, or null when there is none yet. */
    public @Nullable Object get(Object biome) {
        for (int i = 0; i < stored; i++) {
            if (biomes[i] == biome) {
                return values[i];
            }
        }
        return null;
    }

    /** Stores a biome's value for the rest of the tick, while there is room. */
    public void put(Object biome, Object value) {
        if (stored < SIZE) {
            biomes[stored] = biome;
            values[stored] = value;
            stored++;
        }
    }

    /**
     * Whether a value made of these layers can change from block to block only with the biome:
     * constant layers and time-based ones are the same everywhere within a tick, and every
     * positional one must be a biome layer. Anything else (another mod's positional layer, say)
     * and the cache stays out of the way.
     */
    static boolean onlyBiomesVary(List<?> layers, Predicate<Object> isBiomeLayer) {
        boolean anyBiomeLayer = false;
        for (Object layer : layers) {
            if (layer instanceof EnvironmentAttributeLayer.Positional<?>) {
                if (!isBiomeLayer.test(layer)) {
                    return false;
                }
                anyBiomeLayer = true;
            } else if (!(layer instanceof EnvironmentAttributeLayer.Constant<?>) && !(layer instanceof EnvironmentAttributeLayer.TimeBased<?>)) {
                return false;
            }
        }
        // With no biome layer the value doesn't depend on position, and vanilla already keeps it for the tick.
        return anyBiomeLayer;
    }
}
