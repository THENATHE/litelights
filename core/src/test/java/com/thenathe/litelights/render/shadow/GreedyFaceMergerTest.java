package com.thenathe.litelights.render.shadow;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GreedyFaceMergerTest {
    private static List<Integer> merge(int[] rows) {
        List<Integer> rectangles = new ArrayList<>();
        GreedyFaceMerger.merge(rows, rectangles::add);
        return rectangles;
    }

    private static int[] rowsOf(boolean[] mask) {
        int[] rows = new int[16];
        for (int i = 0; i < 256; i++) {
            if (mask[i]) {
                rows[i >> 4] |= 1 << (i & 15);
            }
        }
        return rows;
    }

    /** The merger as first written, cell by cell over a boolean grid: the bit version must report exactly the same rectangles. */
    private static List<Integer> mergeCellByCell(boolean[] mask) {
        List<Integer> rectangles = new ArrayList<>();
        for (int v = 0; v < 16; v++) {
            for (int u = 0; u < 16; u++) {
                if (!mask[u + v * 16]) {
                    continue;
                }
                int width = 1;
                while (u + width < 16 && mask[u + width + v * 16]) {
                    width++;
                }
                int height = 1;
                while (v + height < 16 && rowFilled(mask, u, v + height, width)) {
                    height++;
                }
                for (int row = v; row < v + height; row++) {
                    for (int column = u; column < u + width; column++) {
                        mask[column + row * 16] = false;
                    }
                }
                rectangles.add(GreedyFaceMerger.pack(u, v, width, height));
            }
        }
        return rectangles;
    }

    private static boolean rowFilled(boolean[] mask, int u, int v, int width) {
        for (int column = u; column < u + width; column++) {
            if (!mask[column + v * 16]) {
                return false;
            }
        }
        return true;
    }

    private static boolean[] randomMask(Random random, int density) {
        boolean[] mask = new boolean[256];
        for (int i = 0; i < mask.length; i++) {
            mask[i] = random.nextInt(density) != 0;
        }
        return mask;
    }

    @Test
    void fullSliceBecomesOneQuad() {
        int[] rows = new int[16];
        java.util.Arrays.fill(rows, 0xFFFF);
        List<Integer> rectangles = merge(rows);
        assertEquals(1, rectangles.size());
        int rectangle = rectangles.getFirst();
        assertEquals(16, GreedyFaceMerger.width(rectangle));
        assertEquals(16, GreedyFaceMerger.height(rectangle));
    }

    @Test
    void emptySliceHasNoQuads() {
        assertTrue(merge(new int[16]).isEmpty());
    }

    @Test
    void rectanglesCoverExactlyTheMaskedCells() {
        Random random = new Random(7);
        for (int trial = 0; trial < 200; trial++) {
            boolean[] expected = randomMask(random, 3);
            int[] rows = rowsOf(expected);
            int[] covered = new int[256];
            for (int rectangle : merge(rows)) {
                for (int v = GreedyFaceMerger.v(rectangle); v < GreedyFaceMerger.v(rectangle) + GreedyFaceMerger.height(rectangle); v++) {
                    for (int u = GreedyFaceMerger.u(rectangle); u < GreedyFaceMerger.u(rectangle) + GreedyFaceMerger.width(rectangle); u++) {
                        covered[u + v * 16]++;
                    }
                }
            }
            for (int i = 0; i < 256; i++) {
                assertEquals(expected[i] ? 1 : 0, covered[i], "cell " + i + " in trial " + trial);
            }
            for (int row : rows) {
                assertEquals(0, row, "the rows are consumed");
            }
        }
    }

    @Test
    void sameRectanglesInTheSameOrderAsCellByCell() {
        Random random = new Random(11);
        for (int trial = 0; trial < 2000; trial++) {
            boolean[] mask = randomMask(random, 2 + trial % 6);
            if (trial % 7 == 0) {
                // Blocky masks, like terrain: whole runs and rows.
                mask = new boolean[256];
                for (int block = 0; block < 6; block++) {
                    int u0 = random.nextInt(16);
                    int v0 = random.nextInt(16);
                    int u1 = Math.min(16, u0 + 1 + random.nextInt(16));
                    int v1 = Math.min(16, v0 + 1 + random.nextInt(16));
                    for (int v = v0; v < v1; v++) {
                        for (int u = u0; u < u1; u++) {
                            mask[u + v * 16] = true;
                        }
                    }
                }
            }
            assertEquals(mergeCellByCell(mask.clone()), merge(rowsOf(mask)), "trial " + trial);
        }
    }

    @Test
    void lShapeNeedsTwoQuads() {
        int[] rows = new int[16];
        rows[0] = 0b1111;
        for (int v = 1; v < 4; v++) {
            rows[v] = 1;
        }
        assertEquals(2, merge(rows).size());
    }
}
