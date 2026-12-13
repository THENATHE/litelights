package com.thenathe.litelights.render.feature.farterrain.land;

/**
 * The order far land's meshes are built in: a priority per wanted tile, lowest first
 * (FarLandSession sorts the wanted tiles by it and the mesh workers take them in that order).
 */
final class MeshOrder {
    /** Added to the priority of a tile the near terrain covers, so every tile that shows goes first. */
    static final double COVERED_LAST = 1.0e6;
    /**
     * Taken from the priority of a stand-in's children, so they go before everything else: it
     * splits only once all four are meshed, and until then the finer tiles meshed under it can't show.
     */
    static final double STAND_IN_CHILDREN_FIRST = 1.0e7;
    /**
     * Taken from the priority of a tile far land is held back for after a jump (JumpHold), so the
     * hold ends as soon as the land round the camera is meshed: nothing is drawn meanwhile, so a
     * tile in view far off is no more use than one behind the camera. Less than a stand-in's
     * children get: the land round the camera can't show until the coarse tiles over it split, and
     * with these first the hold waited its whole time for the four tiles meeting at the camera
     * (farrejoin135).
     */
    static final double HELD_NEAR_FIRST = 5.0e6;
    /** A tile out of view waits as long as one this many times farther away in view. */
    static final double OUT_OF_VIEW_FACTOR = 4.0;

    private MeshOrder() {
    }

    /**
     * A wanted tile's priority from its distance from the camera (blocks), whether the view can see
     * it, whether the near terrain covers it whole, whether it is a stand-in's child and whether far
     * land is held back waiting for it.
     */
    static double priority(double distance, boolean inView, boolean covered, boolean standInChild, boolean holdWaitsForIt) {
        if (standInChild) {
            return distance - STAND_IN_CHILDREN_FIRST;
        }
        if (holdWaitsForIt) {
            return distance - HELD_NEAR_FIRST;
        }
        return distance * (inView ? 1.0 : OUT_OF_VIEW_FACTOR) + (covered ? COVERED_LAST : 0.0);
    }
}
