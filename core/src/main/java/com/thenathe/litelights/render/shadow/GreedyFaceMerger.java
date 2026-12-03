package com.thenathe.litelights.render.shadow;

import java.util.function.IntConsumer;

/**
 * Merges a 16 by 16 grid of full block faces into as few rectangles as it can (greedy meshing).
 * Shadow casters for a flat field of stone become one quad per slice instead of 256.
 *
 * <p>The grid is 16 rows of 16 bits: bit {@code u} of {@code rows[v]} is the cell (u, v). Each
 * rectangle is reported as one packed int: {@code u | v << 4 | (width - 1) << 8 | (height - 1) << 12}.
 * Rows are scanned from v = 0 and each row from u = 0; a rectangle takes the longest run of cells
 * from its first cell, then as many following rows as hold that whole run.
 */
public final class GreedyFaceMerger {
    public static final int SIZE = 16;

    private GreedyFaceMerger() {
    }

    /**
     * Consumes {@code rows} (cells that need a face) and reports rectangles covering exactly those
     * cells. The rows are cleared as cells are covered; only their low 16 bits are read.
     */
    public static void merge(int[] rows, IntConsumer rectangles) {
        for (int v = 0; v < SIZE; v++) {
            int row = rows[v] & 0xFFFF;
            while (row != 0) {
                int u = Integer.numberOfTrailingZeros(row);
                // The run of set bits from u: the first clear bit above it, which the 17th bit always is.
                int width = Integer.numberOfTrailingZeros(~(row >>> u));
                int run = (-1 >>> (32 - width)) << u;
                int height = 1;
                while (v + height < SIZE && (rows[v + height] & run) == run) {
                    rows[v + height] &= ~run;
                    height++;
                }
                row &= ~run;
                rectangles.accept(pack(u, v, width, height));
            }
            rows[v] = 0;
        }
    }

    public static int pack(int u, int v, int width, int height) {
        return u | v << 4 | (width - 1) << 8 | (height - 1) << 12;
    }

    public static int u(int rectangle) {
        return rectangle & 15;
    }

    public static int v(int rectangle) {
        return rectangle >> 4 & 15;
    }

    public static int width(int rectangle) {
        return (rectangle >> 8 & 15) + 1;
    }

    public static int height(int rectangle) {
        return (rectangle >> 12 & 15) + 1;
    }
}
