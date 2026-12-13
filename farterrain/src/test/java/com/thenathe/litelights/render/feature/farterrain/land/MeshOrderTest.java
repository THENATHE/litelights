package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class MeshOrderTest {
    @Test
    void inViewAndNearestFirstWithCoveredTilesLast() {
        double nearInView = MeshOrder.priority(300, true, false, false, false);
        double farInView = MeshOrder.priority(1000, true, false, false, false);
        double nearBehind = MeshOrder.priority(300, false, false, false, false);
        double covered = MeshOrder.priority(50, true, true, false, false);
        assertTrue(nearInView < farInView);
        assertTrue(farInView < nearBehind, "behind the camera counts four times as far");
        assertTrue(nearBehind < covered, "under the near terrain goes after everything that shows");
        assertTrue(MeshOrder.priority(4000, false, false, true, false) < nearInView, "a stand-in's children before anything else");
    }

    @Test
    void whileHeldAfterAJumpTheLandRoundTheCameraGoesFirst() {
        // Far land is held back until the land within the hold's reach is meshed (JumpHold): a tile
        // behind the camera inside that reach now goes before tiles in view far off, but after a
        // stand-in's children, without which the land under the stand-in can't show.
        double heldBehind = MeshOrder.priority(380, false, false, false, true);
        assertTrue(heldBehind < MeshOrder.priority(500, true, false, false, false));
        assertTrue(MeshOrder.priority(3000, true, false, true, false) < heldBehind);
        assertTrue(MeshOrder.priority(100, true, false, false, true) < heldBehind, "nearest first among them");
    }
}
