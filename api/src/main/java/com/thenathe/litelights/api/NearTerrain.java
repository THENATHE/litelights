package com.thenathe.litelights.api;

/**
 * Where the game's own terrain (vanilla's or Sodium's) is, for a renderer that draws beyond it.
 * Render thread only.
 */
public interface NearTerrain {
    /** The render distance in effect, in chunks: the player's, or the server's when that is lower. */
    int renderDistanceChunks();

    /**
     * Whether the near renderer has a mesh for this section and has faded it in far enough to be
     * seen. Vanilla's own check, which Sodium answers for its renderer, so no Sodium code is named.
     */
    boolean sectionDrawn(int sectionX, int sectionY, int sectionZ);

    /** Sodium draws the near terrain. */
    boolean sodium();

    /**
     * Sodium's Use Spherical Render Fog, as saved in its options file: it draws the sections within
     * a sphere round the camera rather than a cylinder. False without Sodium.
     */
    default boolean sphericalReach() {
        return false;
    }

    /**
     * Sodium's Use Fog Occlusion, as saved in its options file: it leaves out sections past the
     * end of the frame's fog when the fog is shorter than the render distance. False without Sodium.
     */
    default boolean fogOcclusion() {
        return false;
    }
}
