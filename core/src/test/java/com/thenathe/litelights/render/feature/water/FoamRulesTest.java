package com.thenathe.litelights.render.feature.water;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The two foam rules of water135: no foam on bodies of water no larger than Foam needs more than,
 * and none on water steeper than a gentle stream (FluidColumnGrid.foamShows).
 */
class FoamRulesTest {
    private static final int MIN_Y = -64;
    /** Every test stands on a stone floor whose top is at y 62. */
    private static final int FLOOR_TOP = 62;
    /** Vanilla's fluid heights: a source block, and flowing water of each amount (amount / 9). */
    private static final double SOURCE = 8.0 / 9.0;

    private static int water(double surfaceY) {
        return FluidColumnGrid.column(surfaceY, MIN_Y, FLOOR_TOP, false, false, false, false);
    }

    private static int falling(double surfaceY) {
        return FluidColumnGrid.column(surfaceY, MIN_Y, FLOOR_TOP, false, false, false, true);
    }

    private static int dry(int solidTop) {
        return FluidColumnGrid.column(Double.NaN, MIN_Y, solidTop, false, false, false, false);
    }

    private static int shore(FluidColumnGrid grid, int x, int z) {
        return (grid.texel(x, z) >>> 16) & 0xFF;
    }

    private static int landing(FluidColumnGrid grid, int x, int z) {
        return grid.texel(x, z) >>> 28;
    }

    /** Known ground everywhere from -20 to 20, walls a block above the floor so every water edge is a shore. */
    private static FluidColumnGrid walledGround() {
        FluidColumnGrid grid = new FluidColumnGrid();
        for (int z = -20; z <= 20; z++) {
            for (int x = -20; x <= 20; x++) {
                grid.set(x, z, dry(FLOOR_TOP + 1));
            }
        }
        return grid;
    }

    @Test
    void aLoneBlockOfWaterFoamsOnlyAt0() {
        FluidColumnGrid grid = walledGround();
        grid.set(0, 0, water(FLOOR_TOP + SOURCE));
        assertEquals(1, grid.bodySize(0, 0));
        grid.setFoamMinBlocks(1);
        assertEquals(0, shore(grid, 0, 0), "at the default a single block of water has no foam");
        grid.setFoamMinBlocks(0);
        assertNotEquals(0, shore(grid, 0, 0), "at 0 everything may foam");
    }

    @Test
    void foamNeedsMoreBlocksThanTheRowSays() {
        FluidColumnGrid grid = walledGround();
        for (int x = 0; x < 5; x++) {
            grid.set(x, 0, water(FLOOR_TOP + SOURCE));
        }
        assertEquals(5, grid.bodySize(4, 0));
        grid.setFoamMinBlocks(4);
        assertNotEquals(0, shore(grid, 2, 0), "five blocks are more than four");
        grid.setFoamMinBlocks(5);
        assertEquals(0, shore(grid, 2, 0), "but not more than five");
    }

    @Test
    void diagonalWaterIsAnotherBody() {
        FluidColumnGrid grid = walledGround();
        grid.set(0, 0, water(FLOOR_TOP + SOURCE));
        grid.set(1, 1, water(FLOOR_TOP + SOURCE));
        assertEquals(1, grid.bodySize(0, 0), "water doesn't flow corner to corner");
    }

    @Test
    void largeBodiesAreCountedOnlyPast16AndAlikeFromEveryColumnAcrossAChunkBorder() {
        FluidColumnGrid grid = walledGround();
        // A channel 30 long crossing the chunk border between x 15 and 16.
        for (int x = 2; x < 32; x++) {
            grid.set(x, 0, water(FLOOR_TOP + SOURCE));
        }
        for (int x = 2; x < 32; x++) {
            assertEquals(FluidColumnGrid.BODY_COUNT_LIMIT, grid.bodySize(x, 0), "x " + x);
        }
        // Counted fresh from the far end first, after a change, the answer is the same.
        grid.set(31, 0, water(FLOOR_TOP + SOURCE));
        assertEquals(FluidColumnGrid.BODY_COUNT_LIMIT, grid.bodySize(31, 0));
        assertEquals(FluidColumnGrid.BODY_COUNT_LIMIT, grid.bodySize(15, 0));
        assertEquals(FluidColumnGrid.BODY_COUNT_LIMIT, grid.bodySize(16, 0));
        grid.setFoamMinBlocks(16);
        assertNotEquals(0, shore(grid, 15, 0));
        assertNotEquals(0, shore(grid, 16, 0));
    }

    @Test
    void exactly17IsMoreThan16AndExactly16IsNot() {
        FluidColumnGrid grid = walledGround();
        for (int x = 0; x < 16; x++) {
            grid.set(x, 0, water(FLOOR_TOP + SOURCE));
        }
        assertEquals(16, grid.bodySize(0, 0));
        grid.set(16, 0, water(FLOOR_TOP + SOURCE));
        assertEquals(17, grid.bodySize(0, 0));
    }

    @Test
    void waterReachingUnloadedLandMayCarryOnSoCountsAsLarge() {
        FluidColumnGrid grid = new FluidColumnGrid();
        grid.set(0, 0, water(FLOOR_TOP + SOURCE));
        grid.set(-1, 0, dry(FLOOR_TOP + 1));
        assertEquals(FluidColumnGrid.BODY_COUNT_LIMIT, grid.bodySize(0, 0));
    }

    @Test
    void aWaterfallAndThePoolItFallsInAreOneBody() {
        FluidColumnGrid grid = walledGround();
        grid.set(0, 0, falling(FLOOR_TOP + 10 + SOURCE));
        grid.set(1, 0, water(FLOOR_TOP + SOURCE));
        grid.set(2, 0, water(FLOOR_TOP + SOURCE));
        assertEquals(3, grid.bodySize(2, 0));
    }

    @Test
    void lavaKeepsItsCrustEdgeWhateverTheRows() {
        FluidColumnGrid grid = walledGround();
        grid.set(0, 0, FluidColumnGrid.column(FLOOR_TOP + SOURCE, MIN_Y, FLOOR_TOP, true, false, false, false));
        grid.setFoamMinBlocks(16);
        assertNotEquals(0, shore(grid, 0, 0));
    }

    /** A channel three wide walled by blocks, its water stepping down one amount a block from a source at x 0. */
    private static FluidColumnGrid gentleStream() {
        FluidColumnGrid grid = walledGround();
        for (int x = 0; x < 8; x++) {
            double height = x == 0 ? SOURCE : (8 - x) / 9.0;
            for (int z = -1; z <= 1; z++) {
                grid.set(x, z, water(FLOOR_TOP + height));
            }
        }
        return grid;
    }

    @Test
    void aGentleStreamKeepsItsFoam() {
        FluidColumnGrid grid = gentleStream();
        for (int x = 1; x < 7; x++) {
            float slope = grid.surfaceSlope(x, 1, grid.get(x, 1));
            assertTrue(slope < 1.6F / 9.0F, "a level or so of drop a block at x " + x + ": " + slope * 9.0F + " levels");
            assertNotEquals(0, shore(grid, x, 1), "x " + x);
        }
    }

    @Test
    void theFlowingWaterRoundAWaterfallsFootHasNoFoam() {
        FluidColumnGrid grid = walledGround();
        // Falling water lands on the floor of a pit at (0, 0) and spreads out over it, one amount a block.
        for (int z = -4; z <= 4; z++) {
            for (int x = -4; x <= 4; x++) {
                int amount = 7 - Math.abs(x) - Math.abs(z) + 1;
                if (x == 0 && z == 0) {
                    grid.set(x, z, falling(FLOOR_TOP + 12 + SOURCE));
                } else if (amount >= 1) {
                    grid.set(x, z, water(FLOOR_TOP + Math.min(7, amount) / 9.0));
                }
            }
        }
        for (int[] foot : new int[][] {{1, 0}, {0, -1}, {1, 1}, {-1, -1}}) {
            float slope = grid.surfaceSlope(foot[0], foot[1], grid.get(foot[0], foot[1]));
            assertTrue(slope > FluidColumnGrid.STEEPEST_FOAMING_SLOPE, "foot " + foot[0] + "," + foot[1] + ": " + slope * 9.0F + " levels");
            assertEquals(0, landing(grid, foot[0], foot[1]), "no landing foam on the foot's slope either");
        }
    }

    @Test
    void aWaterfallIntoAPoolKeepsThePoolsFoam() {
        FluidColumnGrid grid = walledGround();
        for (int z = -3; z <= 3; z++) {
            for (int x = -3; x <= 3; x++) {
                grid.set(x, z, water(FLOOR_TOP + SOURCE));
            }
        }
        grid.set(0, 0, falling(FLOOR_TOP + 12 + SOURCE));
        assertTrue(grid.surfaceSlope(1, 0, grid.get(1, 0)) <= FluidColumnGrid.STEEPEST_FOAMING_SLOPE);
        assertEquals(12, landing(grid, 1, 0), "the landing foam where it plunges into still water stays");
    }

    @Test
    void waterRunningOverAnEdgeHasNoFoam() {
        FluidColumnGrid grid = gentleStream();
        // The ground ends at x 4: past it the floor is two blocks lower, open air at the water's layer.
        for (int x = 4; x <= 20; x++) {
            for (int z = -20; z <= 20; z++) {
                grid.set(x, z, dry(FLOOR_TOP - 2));
            }
        }
        float slope = grid.surfaceSlope(3, 0, grid.get(3, 0));
        assertTrue(slope > FluidColumnGrid.STEEPEST_FOAMING_SLOPE, slope * 9.0F + " levels");
        assertEquals(0, shore(grid, 3, 1));
    }
}
