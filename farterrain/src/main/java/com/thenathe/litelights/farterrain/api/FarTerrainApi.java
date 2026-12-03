package com.thenathe.litelights.farterrain.api;

/**
 * LiteLights' far terrain, for other mods on the client: what it shows, and telling it that land
 * changed. Reached through {@link LiteLightsFarTerrain#api()}; every call is safe whether far
 * terrain is on or off, or LiteLights' far terrain module is missing (then nothing is drawn).
 * Client thread unless a method says otherwise.
 */
public interface FarTerrainApi {
    /** This interface's version: 1 since LiteLights' build after 1.1.9. A method added later raises it. */
    int VERSION = 1;

    /** Whether far terrain is drawn past the render distance this frame. */
    boolean drawn();

    /** How far far terrain reaches, in blocks, while {@link #drawn}; 0 otherwise. */
    float distance();

    /**
     * The highest land or water surface far terrain knows of in a rectangle of block columns:
     * coarse (whole tiles of a few hundred blocks) but never lower than the land there, or
     * {@link Integer#MIN_VALUE} where it knows none. For placing something over distant land
     * without putting it inside the land.
     */
    int highestLand(int minX, int minZ, int maxX, int maxZ);

    /**
     * Tells far terrain the land in a rectangle of block columns changed in a way it can't see:
     * what a {@link PredictionProvider} adds there, say. Land predicted from the seed there is
     * predicted again, with the providers; land seen there is kept until it is seen again. Any thread.
     */
    void invalidate(int minX, int minZ, int maxX, int maxZ);
}
