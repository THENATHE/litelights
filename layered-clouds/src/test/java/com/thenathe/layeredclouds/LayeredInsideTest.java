package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The veil inside the Layered clouds (clouds-124): it follows a cloud's face sharply and without a jump, is clear a step
 * outside, counts every level where they overlap, and crosses between builds with their fade.
 */
class LayeredInsideTest {
    private static final ChunkKey LOW = new ChunkKey(0, 0, 0, 0);
    private static final ChunkKey UPPER = new ChunkKey(1, 0, 0, 0);
    private static final int UPPER_BOTTOM = LayeredLevels.grid(1).bottom();

    @Test
    void theDistanceIsSignedAtTheFaceAndMatchesTheDepthInside() {
        // Low cells 4 to 11 (32 to 96 blocks) and steps 0 to 4 (16 blocks high).
        LayeredBuild build = build(box(4, 8, 0, 4), new ChunkVoxels());
        assertEquals(-1.0, build.faceDistance(31.0, 8.0, 64.0, 8.0), 1.0e-9, "a block out of the west face");
        assertEquals(1.0, build.faceDistance(33.0, 8.0, 64.0, 8.0), 1.0e-9, "a block in");
        assertEquals(-3.0, build.faceDistance(60.0, 19.0, 64.0, 8.0), 1.0e-9, "three blocks over the top");
        assertEquals(8.0, build.faceDistance(64.0, 8.0, 64.0, 8.0), 1.0e-9, "no face within reach");
        for (double x = 33.0; x < 60.0; x += 3.7) {
            assertEquals(build.depthInside(x, 6.5, 64.0, 8.0), build.faceDistance(x, 6.5, 64.0, 8.0), 1.0e-9,
                "the low level alone measures as before at x " + x);
        }
    }

    @Test
    void theVeilIsSharpAtTheFaceClearAStepOutAndNeverJumps() {
        LayeredBuild build = build(box(4, 8, 0, 4), new ChunkVoxels());
        assertEquals(0.0f, LayeredInside.amount(build, 32.0 - LayeredLevels.STEP, 8.0, 64.0), "clear a step out");
        assertEquals(0.0f, LayeredInside.amount(build, 32.0 - LayeredInside.CLEAR_OUTSIDE, 8.0, 64.0));
        assertEquals(1.0f, LayeredInside.amount(build, 32.0 + LayeredLevels.STEP, 8.0, 64.0), "full a step in");
        float atFace = LayeredInside.amount(build, 32.0, 8.0, 64.0);
        assertTrue(atFace > 0.1f && atFace < 0.5f, "closing in at the face: " + atFace);
        float before = LayeredInside.amount(build, 20.0, 8.0, 64.0);
        for (double x = 20.0; x <= 50.0; x += 0.05) {
            float now = LayeredInside.amount(build, x, 8.0, 64.0);
            assertTrue(now >= before - 1.0e-6f, "only closes in going in, at x " + x);
            assertTrue(now - before < 0.03f, "no jump at x " + x + ": " + before + " to " + now);
            before = now;
        }
    }

    @Test
    void overlappingLevelsCountAsOneCloud() {
        // A tall low cloud through the second level's base, whose box carries on east of it at the same height.
        int lowFrom = UPPER_BOTTOM / LayeredLevels.STEP - 3;
        LayeredBuild build = build(box(4, 4, lowFrom, lowFrom + 8), box(2, 6, 0, 2));
        double y = UPPER_BOTTOM + LayeredLevels.STEP;
        double lowEastFace = 8 * 8.0;
        double upperEastFace = 8 * 12.0;
        float least = 1.0f;
        for (double x = 40.0; x < upperEastFace - LayeredLevels.STEP; x += 0.25) {
            least = Math.min(least, LayeredInside.amount(build, x, y, 48.0));
        }
        assertEquals(1.0f, least, "no clearing where the low cloud's face lies inside the upper one");
        assertTrue(build.faceDistance(lowEastFace, y, 48.0, 8.0) >= LayeredLevels.STEP, "deep in the two together");
        assertTrue(LayeredInside.amount(build, upperEastFace + LayeredLevels.STEP, y, 48.0) == 0.0f, "clear a step past the upper box");
        assertEquals(1.0f, LayeredInside.amount(build(new ChunkVoxels(), box(2, 6, 0, 2)), 60.0, y, 48.0),
            "an upper level's own cloud veils the view too");
    }

    @Test
    void theVeilCrossesBetweenBuildsWithTheirFade() {
        LayeredBuild with = build(box(4, 8, 0, 4), new ChunkVoxels());
        LayeredBuild without = build(new ChunkVoxels(), new ChunkVoxels());
        assertEquals(1.0f, LayeredInside.amount(with, without, 0.0f, 64.0, 8.0, 64.0), "the box still fully shown");
        assertEquals(0.5f, LayeredInside.amount(with, without, 0.5f, 64.0, 8.0, 64.0), 1.0e-6f);
        assertEquals(0.0f, LayeredInside.amount(with, without, 1.0f, 64.0, 8.0, 64.0), "gone with its fade");
        assertEquals(0.25f, LayeredInside.amount(null, with, 0.25f, 64.0, 8.0, 64.0), 1.0e-6f, "the first build fades in from nothing");
    }

    private static LayeredBuild build(ChunkVoxels low, ChunkVoxels upper) {
        return new LayeredBuild(0, 0, new int[0], 0, List.of(), Map.of(LOW, low), false, LayeredLevels.MOST_LEVELS, 0.0, 0.0, null,
            Map.of(UPPER, upper));
    }

    /** A square of a grid's cells from {@code firstCell}, {@code cells} across, filled from one step up to another. */
    private static ChunkVoxels box(int firstCell, int cells, int bottomStep, int topStep) {
        ChunkVoxels voxels = new ChunkVoxels();
        for (int z = firstCell; z < firstCell + cells; z++) {
            for (int x = firstCell; x < firstCell + cells; x++) {
                int index = ChunkVoxels.index(x, z);
                voxels.low[index] |= StepBits.lowRange(bottomStep, topStep);
                voxels.high[index] |= StepBits.highRange(bottomStep, topStep);
            }
        }
        return voxels;
    }
}
