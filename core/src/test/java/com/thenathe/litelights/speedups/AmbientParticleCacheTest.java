package com.thenathe.litelights.speedups;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.Predicate;
import net.minecraft.world.attribute.EnvironmentAttributeLayer;
import org.junit.jupiter.api.Test;

class AmbientParticleCacheTest {
    private static final EnvironmentAttributeLayer.Constant<Object> CONSTANT = value -> value;
    private static final EnvironmentAttributeLayer.TimeBased<Object> TIMELINE = (value, tick) -> value;
    private static final EnvironmentAttributeLayer.Positional<Object> BIOMES = (value, pos, weights) -> value;
    private static final EnvironmentAttributeLayer.Positional<Object> OTHER_POSITIONAL = (value, pos, weights) -> value;
    private static final Predicate<Object> IS_BIOME_LAYER = layer -> layer == BIOMES;

    @Test
    void onlyBiomeLayersMayVaryWithPosition() {
        assertTrue(AmbientParticleCache.onlyBiomesVary(List.of(BIOMES), IS_BIOME_LAYER));
        assertTrue(AmbientParticleCache.onlyBiomesVary(List.of(CONSTANT, BIOMES, TIMELINE), IS_BIOME_LAYER));
        assertFalse(AmbientParticleCache.onlyBiomesVary(List.of(BIOMES, OTHER_POSITIONAL), IS_BIOME_LAYER),
            "another positional layer can change from block to block within a biome");
        assertFalse(AmbientParticleCache.onlyBiomesVary(List.of(CONSTANT, TIMELINE), IS_BIOME_LAYER),
            "without a biome layer vanilla already keeps the value for the tick");
        assertFalse(AmbientParticleCache.onlyBiomesVary(List.of(new Object(), BIOMES), IS_BIOME_LAYER),
            "a layer of a kind it doesn't know");
    }

    @Test
    void storesOneValuePerBiomeUntilTheNextTick() {
        AmbientParticleCache cache = new AmbientParticleCache();
        assertTrue(cache.begin(List.of(BIOMES), IS_BIOME_LAYER));
        Object desert = new Object();
        Object basaltDeltas = new Object();
        Object ash = List.of("ash");
        assertNull(cache.get(desert));
        cache.put(basaltDeltas, ash);
        assertSame(ash, cache.get(basaltDeltas));
        assertNull(cache.get(desert));

        cache.begin(List.of(BIOMES), IS_BIOME_LAYER);
        assertNull(cache.get(basaltDeltas), "a new tick starts empty");
    }

    @Test
    void isUsableOnlyWhileTheTickRunsAndTheLayersAllowIt() {
        AmbientParticleCache cache = new AmbientParticleCache();
        assertFalse(cache.usable());
        assertTrue(cache.begin(List.of(CONSTANT, BIOMES), IS_BIOME_LAYER));
        assertTrue(cache.usable());
        cache.end();
        assertFalse(cache.usable());
        assertFalse(cache.begin(null, IS_BIOME_LAYER), "the setting is off or the attribute has no sampler");
        assertFalse(cache.begin(List.of(OTHER_POSITIONAL), IS_BIOME_LAYER));
        assertFalse(cache.usable());
    }

    @Test
    void biomesPastItsSizeAreAskedEveryTime() {
        AmbientParticleCache cache = new AmbientParticleCache();
        cache.begin(List.of(BIOMES), IS_BIOME_LAYER);
        Object[] biomes = new Object[AmbientParticleCache.SIZE + 2];
        for (int i = 0; i < biomes.length; i++) {
            biomes[i] = new Object();
            cache.put(biomes[i], List.of(i));
        }
        assertEquals(List.of(0), cache.get(biomes[0]));
        assertNull(cache.get(biomes[AmbientParticleCache.SIZE]));
    }
}
