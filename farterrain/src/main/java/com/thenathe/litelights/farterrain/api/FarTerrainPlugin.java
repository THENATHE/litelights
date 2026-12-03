package com.thenathe.litelights.farterrain.api;

/**
 * A mod's hook into LiteLights' far terrain, found through the Fabric entrypoint
 * {@code "litelights:farterrain"} in the mod's {@code fabric.mod.json} (client side), so the mod
 * needs no hard dependency on LiteLights: without it the entrypoint is never called. Called once,
 * as far terrain starts.
 */
public interface FarTerrainPlugin {
    /** The entrypoint's key. */
    String ENTRYPOINT = "litelights:farterrain";

    void registerFarTerrain(FarTerrainRegistrar registrar);
}
