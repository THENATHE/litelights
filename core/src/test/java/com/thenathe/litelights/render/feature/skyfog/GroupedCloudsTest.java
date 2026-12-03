package com.thenathe.litelights.render.feature.skyfog;

import java.nio.ByteBuffer;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupedCloudsTest {
    private static final byte NONE = AlmanacCells.Answer.NONE;
    private static final byte FAIR = AlmanacCells.Answer.FAIR;
    private static final byte DECK = AlmanacCells.Answer.DECK;

    /** A square answer of one kind and shade, {@code radius} cells round a centre cell. */
    private static AlmanacCells.Answer answer(int centreX, int centreZ, int radius, byte kind, float shade) {
        int side = 2 * radius + 1;
        byte[] kinds = new byte[side * side];
        float[] shades = new float[side * side];
        Arrays.fill(kinds, kind);
        Arrays.fill(shades, shade);
        return new AlmanacCells.Answer(12.0, 30.0, -6.0, centreX - radius, centreZ - radius, side, side, kinds, shades, 500.0);
    }

    @Test
    void nearAnswerWinsAndTheFarOneFillsTheRest() {
        AlmanacCells.Answer near = answer(10, 20, 2, DECK, 0.8f);
        AlmanacCells.Answer far = answer(10, 20, 8, FAIR, 0.1f);
        GroupedClouds.Grid grid = GroupedClouds.layOut(near, far, 6, 0.5, 0.0);

        assertEquals(10, grid.centreX());
        assertEquals(20, grid.centreZ());
        int nearFlags = grid.flags(grid.lower(), 11, 21);
        assertTrue((nearFlags & CloudShapes.FILLED) != 0);
        assertTrue((nearFlags & GroupedClouds.STORM) != 0, "deck under a dark shade is storm cloud");
        int farFlags = grid.flags(grid.lower(), 15, 25);
        assertTrue((farFlags & CloudShapes.FILLED) != 0, "the far answer fills beyond the near one");
        assertEquals(0, farFlags & GroupedClouds.STORM);
        assertEquals(0, grid.flags(grid.lower(), 17, 20), "nothing outside the grid");
    }

    @Test
    void openSidesFollowTheKinds() {
        AlmanacCells.Answer near = answer(0, 0, 3, NONE, 0.0f);
        int middle = 3 + 3 * near.width();
        near.kinds()[middle] = FAIR;
        near.kinds()[middle + 1] = FAIR;
        GroupedClouds.Grid grid = GroupedClouds.layOut(near, null, 3, 0.0, 0.0);

        int west = grid.flags(grid.lower(), 0, 0);
        assertEquals(0, west & CloudShapes.EAST_OPEN, "the neighbour to the east has cloud");
        assertTrue((west & CloudShapes.WEST_OPEN) != 0);
        assertTrue((west & CloudShapes.NORTH_OPEN) != 0);
        assertTrue((west & CloudShapes.SOUTH_OPEN) != 0);
        assertEquals(0, grid.flags(grid.upper(), 0, 0), "fair weather has no second layer");
    }

    @Test
    void secondLayerKeepsAboutHalfTheStormInBlobs() {
        AlmanacCells.Answer deck = answer(0, 0, 60, DECK, 0.9f);
        GroupedClouds.Grid grid = GroupedClouds.layOut(deck, null, 60, 0.0, 0.0);
        int kept = 0;
        int all = 0;
        for (int z = -60; z <= 60; z++) {
            for (int x = -60; x <= 60; x++) {
                all++;
                int flags = grid.flags(grid.upper(), x, z);
                if (flags != 0) {
                    kept++;
                    assertTrue((flags & GroupedClouds.STORM) != 0);
                    assertEquals(flags != 0, grid.flags(grid.upper(), Math.floorDiv(x, 3) * 3, Math.floorDiv(z, 3) * 3) != 0,
                        "cells of one block of three go together");
                }
            }
        }
        assertEquals(GroupedClouds.UPPER_KEEPS, kept / (double) all, 0.06);
    }

    @Test
    void unchangedCellsKeepTheirArraysSoNothingIsBuiltAgain() {
        GroupedClouds.Grid first = GroupedClouds.layOut(answer(0, 0, 4, DECK, 0.9f), null, 4, 0.0, 0.0);
        GroupedClouds.Grid again = GroupedClouds.sameCellsAs(GroupedClouds.layOut(answer(0, 0, 4, DECK, 0.9f), null, 4, 0.0, 0.0), first);
        assertSame(first.lower(), again.lower());
        assertSame(first.upper(), again.upper());

        GroupedClouds.Grid fair = GroupedClouds.sameCellsAs(GroupedClouds.layOut(answer(0, 0, 4, FAIR, 0.1f), null, 4, 0.0, 0.0), first);
        assertNotSame(first.lower(), fair.lower());
        GroupedClouds.Grid moved = GroupedClouds.sameCellsAs(GroupedClouds.layOut(answer(1, 0, 4, DECK, 0.9f), null, 4, 0.0, 0.0), first);
        assertNotSame(first.lower(), moved.lower());
    }

    @Test
    void theOriginMovesWithTheWind() {
        GroupedClouds.Grid grid = GroupedClouds.layOut(answer(0, 0, 1, FAIR, 0.0f), null, 1, 0.25, -0.5);
        assertEquals(30.0 + 0.25 * 40, grid.originX(540.0), 1.0e-9);
        assertEquals(-6.0 - 0.5 * 40, grid.originZ(540.0), 1.0e-9);
    }

    @Test
    void facesWrittenAheadMarkStormCloudAndStopAtTheReach() {
        GroupedClouds.Grid grid = GroupedClouds.layOut(answer(0, 0, 12, DECK, 0.9f), null, 10, 0.0, 0.0);
        int radius = 10;
        ByteBuffer scratch = ByteBuffer.allocate(CloudLayer.largestFaceBytes(radius));
        CloudLayer.Faces flat = CloudLayer.facesFor(grid, grid.lower(), CloudLayer.CameraSide.BELOW, 0, 0, false, radius, scratch);

        int cellsInReach = 0;
        for (int z = -radius; z <= radius; z++) {
            for (int x = -radius; x <= radius; x++) {
                cellsInReach += x * x + z * z <= radius * radius ? 1 : 0;
            }
        }
        // Flat: one face a cell, every one storm cloud.
        assertEquals(cellsInReach * 3, flat.data().length);
        for (int face = 0; face < flat.data().length; face += 3) {
            assertEquals(8, flat.data()[face + 2] & 8, "the storm bit");
        }
        assertTrue(flat.fits(grid.lower(), 0, 0, CloudLayer.CameraSide.BELOW, false, radius));
        assertTrue(!flat.fits(grid.lower(), 1, 0, CloudLayer.CameraSide.BELOW, false, radius), "another camera cell writes its own");
    }
}
