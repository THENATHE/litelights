package com.thenathe.litelights.render.feature.water;

import org.joml.Vector4f;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FluidSpriteCellsTest {
    /** The shader's side: the cell a texture coordinate falls in, and whether its bit is set. */
    private static boolean marked(long cells, float u, float v) {
        int x = Math.clamp((int) (u * FluidSpriteCells.GRID), 0, FluidSpriteCells.GRID - 1);
        int y = Math.clamp((int) (v * FluidSpriteCells.GRID), 0, FluidSpriteCells.GRID - 1);
        return (cells >>> (y * FluidSpriteCells.GRID + x) & 1L) != 0;
    }

    @Test
    void everyTexelInsideARectangleIsInAMarkedCell() {
        Vector4f[] rects = {new Vector4f(0.1f, 0.2f, 0.115625f, 0.215625f), new Vector4f(0.24f, 0.49f, 0.26f, 0.51f),
            new Vector4f(0.984375f, 0.984375f, 1.0f, 1.0f)};
        long cells = FluidSpriteCells.of(rects);
        for (Vector4f rect : rects) {
            for (int step = 0; step < 64; step++) {
                float u = rect.x + (rect.z - rect.x) * step / 64.0f;
                float v = rect.y + (rect.w - rect.y) * (63 - step) / 64.0f;
                assertTrue(marked(cells, u, v), "inside " + rect + " at " + u + ", " + v);
            }
        }
    }

    @Test
    void aRectangleAcrossACellBorderMarksBothCells() {
        long cells = FluidSpriteCells.of(new Vector4f(0.24f, 0.49f, 0.26f, 0.51f));
        assertEquals(4, Long.bitCount(cells));
    }

    @Test
    void aSpriteOffTheAtlasMarksNothing() {
        assertEquals(0L, FluidSpriteCells.of(new Vector4f(2.0f, 2.0f, 2.0f, 2.0f)));
    }

    @Test
    void mostOfTheAtlasStaysUnmarked() {
        long cells = FluidSpriteCells.of(new Vector4f(0.5f, 0.5f, 0.515625f, 0.515625f));
        assertEquals(1, Long.bitCount(cells));
        assertTrue(!marked(cells, 0.1f, 0.9f));
    }
}
