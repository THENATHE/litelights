package com.thenathe.litelights.render.feature.water;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Measuring the body of water the camera is in (water-124): a fish tank is small, a lake isn't. */
class WaterBodyFillTest {
    private final WaterBodyFill fill = new WaterBodyFill(CameraWaterBody.MAX_BLOCKS, CameraWaterBody.MAX_SPAN);

    /** Water inside a box, from (x0, y0, z0) to (x1, y1, z1) inclusive. */
    private static WaterBodyFill.WaterTest box(int x0, int y0, int z0, int x1, int y1, int z1) {
        return (x, y, z) -> x >= x0 && x <= x1 && y >= y0 && y <= y1 && z >= z0 && z <= z1;
    }

    @Test
    void aFishTankIsASmallBodyWithItsBox() {
        assertTrue(fill.fill(43, 3, 9, box(41, 2, 7, 45, 4, 11)));
        assertEquals(41, fill.minX());
        assertEquals(2, fill.minY());
        assertEquals(7, fill.minZ());
        assertEquals(45, fill.maxX());
        assertEquals(4, fill.maxY());
        assertEquals(11, fill.maxZ());
    }

    @Test
    void oneBlockOfWaterIsASmallBody() {
        assertTrue(fill.fill(0, 64, 0, box(0, 64, 0, 0, 64, 0)));
    }

    @Test
    void noWaterAtTheStartIsNoBody() {
        assertFalse(fill.fill(5, 64, 5, box(0, 64, 0, 3, 64, 3)));
    }

    @Test
    void theSeaIsNotASmallBody() {
        assertFalse(fill.fill(0, 60, 0, (x, y, z) -> y <= 62 && y > 40));
    }

    @Test
    void aLongCanalIsNotASmallBodyHoweverFewBlocksItHolds() {
        // 1 x 1 x 40: 40 blocks, but longer than the span.
        assertFalse(fill.fill(0, 62, 0, box(0, 62, 0, 0, 62, 39)));
    }

    @Test
    void aPoolLargerThanTheLimitIsNotASmallBody() {
        // 20 x 5 x 20 = 2000 blocks, within the span but past the limit.
        assertFalse(fill.fill(10, 60, 10, box(0, 58, 0, 19, 62, 19)));
    }

    @Test
    void waterOnlyDiagonallyNextToTheBodyIsNotPartOfIt() {
        WaterBodyFill.WaterTest tankAndCorner = (x, y, z) -> box(0, 0, 0, 2, 2, 2).isWater(x, y, z) || x == 3 && y == 3 && z == 3;
        assertTrue(fill.fill(1, 1, 1, tankAndCorner));
        assertEquals(2, fill.maxX());
    }

    @Test
    void aTankJoinedToTheSeaByAPipeIsPartOfTheSea() {
        WaterBodyFill.WaterTest tankAndSea = (x, y, z) -> box(0, 70, 0, 4, 72, 4).isWater(x, y, z)
            || x == 2 && z == 2 && y < 70 && y > 40;
        assertFalse(fill.fill(2, 71, 2, (x, y, z) -> tankAndSea.isWater(x, y, z) || y <= 41));
    }

    @Test
    void theFillCanBeUsedAgain() {
        assertFalse(fill.fill(0, 60, 0, (x, y, z) -> y <= 62));
        assertTrue(fill.fill(43, 3, 9, box(41, 2, 7, 45, 4, 11)));
        assertEquals(41, fill.minX());
    }
}
