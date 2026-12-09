package com.thenathe.litelights.render.feature.farterrain.seed;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.jspecify.annotations.Nullable;

/**
 * Everything land is predicted from for one world and dimension: the seed, the dimension's own
 * noise generator (its settings, router and biome source) and the random state made from both. In
 * single player these are the integrated server's own objects; on a server they are built from the
 * client's own data ({@link InstalledGenerationData}), which may not be the server's.
 *
 * <p>The seed is never written to the log: {@link #toString} leaves it out.
 *
 * @param fromWorld true when made from the integrated server's own generator (single player or the
 *                  LAN host), false when made from the client's installed data for a server
 * @param access    the same registries as a registry access, which the game's features ask a
 *                  world for ({@link Decorations})
 * @param templates the integrated server's structure templates, which villages and other
 *                  structures built from pieces are assembled from; null on a server, where the
 *                  client has none to read ({@link StructureStarts})
 * @param level     the integrated server's own level for the dimension, which features placed on
 *                  predicted land may be shown behind a guard ({@link PredictionGuard}); null on a server
 */
public record PredictionInputs(long seed, String dimension, NoiseBasedChunkGenerator generator, RandomState randomState,
                               HolderLookup.Provider registries, boolean fromWorld, RegistryAccess access,
                               @Nullable StructureTemplateManager templates, @Nullable ServerLevel level) {
    public Holder<NoiseGeneratorSettings> settingsHolder() {
        return generator.generatorSettings();
    }

    public NoiseGeneratorSettings settings() {
        return generator.generatorSettings().value();
    }

    public BiomeSource biomeSource() {
        return generator.getBiomeSource();
    }

    public int seaLevel() {
        return settings().seaLevel();
    }

    @Override
    public String toString() {
        return "PredictionInputs[" + dimension + ", " + settingsHolder().unwrapKey().map(Object::toString).orElse("inline settings")
            + (fromWorld ? ", the world's own" : ", from this client's data") + "]";
    }
}
