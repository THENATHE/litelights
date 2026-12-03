package com.thenathe.litelights.render.feature.farterrain.land;

import com.thenathe.litelights.api.LiteLightsMod;
import com.thenathe.litelights.farterrain.api.BlockRewrite;
import com.thenathe.litelights.farterrain.api.FarTerrainPlugin;
import com.thenathe.litelights.farterrain.api.FarTerrainRegistrar;
import com.thenathe.litelights.farterrain.api.PredictedSquare;
import com.thenathe.litelights.farterrain.api.PredictionProvider;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.EntrypointContainer;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What other mods add to far terrain through its API (com.thenathe.litelights.farterrain.api): the
 * block rewrites applied as chunks are stored, and the providers that add to predicted land. Each
 * runs guarded: one that throws is logged with its mod's name and dropped, and far terrain goes on
 * without it.
 */
public final class FarTerrainExtensions {
    private static final List<Rewrite> REWRITES = new CopyOnWriteArrayList<>();
    private static final List<Provider> PROVIDERS = new CopyOnWriteArrayList<>();
    private static volatile boolean loaded;

    private record Rewrite(String mod, BlockRewrite rewrite) {
    }

    private record Provider(String mod, PredictionProvider provider) {
    }

    private FarTerrainExtensions() {
    }

    /** Calls every mod's far terrain entrypoint, once. */
    static synchronized void load() {
        if (loaded) {
            return;
        }
        loaded = true;
        for (EntrypointContainer<FarTerrainPlugin> container : FabricLoader.getInstance().getEntrypointContainers(FarTerrainPlugin.ENTRYPOINT,
            FarTerrainPlugin.class)) {
            String mod = container.getProvider().getMetadata().getId();
            try {
                container.getEntrypoint().registerFarTerrain(new FarTerrainRegistrar() {
                    @Override
                    public void blockRewrite(BlockRewrite rewrite) {
                        REWRITES.add(new Rewrite(mod, rewrite));
                    }

                    @Override
                    public void predictionProvider(PredictionProvider provider) {
                        PROVIDERS.add(new Provider(mod, provider));
                    }
                });
                LiteLightsMod.LOG.info("Far terrain: {} hooks in", mod);
            } catch (RuntimeException | LinkageError failure) {
                LiteLightsMod.LOG.error("Far terrain: {}'s hook failed and is left out", mod, failure);
            }
        }
    }

    /** Whether any mod rewrites stored blocks. */
    public static boolean rewriting() {
        return !REWRITES.isEmpty();
    }

    /** The block to store at (x, y, z): every rewrite in turn. */
    public static BlockState rewrite(BlockState state, int x, int y, int z) {
        BlockState result = state;
        for (Rewrite rewrite : REWRITES) {
            try {
                BlockState changed = rewrite.rewrite().rewrite(result, x, y, z);
                if (changed != null) {
                    result = changed;
                }
            } catch (RuntimeException failure) {
                REWRITES.remove(rewrite);
                LiteLightsMod.LOG.error("Far terrain: {}'s block rewrite failed and is left out", rewrite.mod(), failure);
            }
        }
        return result;
    }

    /** Whether any mod adds to predicted land. */
    public static boolean predicting() {
        return !PROVIDERS.isEmpty();
    }

    /** Every provider's additions to a square of predicted land. */
    public static void predict(PredictedSquare square) {
        for (Provider provider : PROVIDERS) {
            try {
                provider.provider().addTo(square);
            } catch (RuntimeException failure) {
                PROVIDERS.remove(provider);
                LiteLightsMod.LOG.error("Far terrain: {}'s prediction provider failed and is left out", provider.mod(), failure);
            }
        }
    }

    /** For tests: what is registered goes. */
    public static void clear() {
        REWRITES.clear();
        PROVIDERS.clear();
    }

    /** For tests: registers as a mod's entrypoint would. */
    public static void add(String mod, BlockRewrite rewrite, PredictionProvider provider) {
        if (rewrite != null) {
            REWRITES.add(new Rewrite(mod, rewrite));
        }
        if (provider != null) {
            PROVIDERS.add(new Provider(mod, provider));
        }
    }
}
