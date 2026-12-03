package com.thenathe.litelights.farterrain.api;

/** What a {@link FarTerrainPlugin} can add to far terrain. */
public interface FarTerrainRegistrar {
    /** A rewrite of the blocks far terrain stores from the chunks it sees and the world's saved chunks. */
    void blockRewrite(BlockRewrite rewrite);

    /** A provider of what the seed alone doesn't give predicted land (a mod's own structures, roads). */
    void predictionProvider(PredictionProvider provider);
}
