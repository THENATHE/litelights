package com.thenathe.layeredclouds;

/**
 * A chunk of one level's grid: {@link #CELLS} by {@link #CELLS} boxes, each {@code 1 << shift}
 * cells of the grid wide (far chunks have wider boxes). Chunks are fixed in cloud space, so one
 * that is still wanted is the same chunk from build to build however the camera moves.
 *
 * @param grid  the level's grid ({@link LayeredLevels#GRIDS})
 * @param shift how many times the boxes are doubled in width
 * @param x     the chunk's place along x, in chunks of its own size
 * @param z     the same along z
 */
public record ChunkKey(int grid, int shift, int x, int z) {
    public static final int CELLS = 32;

    /** How many of the grid's cells one box of this chunk is wide. */
    public int scale() {
        return 1 << shift;
    }

    /** The first grid cell the chunk covers, x. */
    public int firstCellX() {
        return x * CELLS * scale();
    }

    public int firstCellZ() {
        return z * CELLS * scale();
    }

    /** The chunk's width in blocks. */
    public double widthBlocks() {
        return (double) CELLS * scale() * LayeredLevels.grid(grid).cell();
    }

    public double minX() {
        return (double) firstCellX() * LayeredLevels.grid(grid).cell();
    }

    public double minZ() {
        return (double) firstCellZ() * LayeredLevels.grid(grid).cell();
    }

    /** The chunk next to this one at the same size, {@code dx} and {@code dz} chunks over. */
    public ChunkKey beside(int dx, int dz) {
        return new ChunkKey(grid, shift, x + dx, z + dz);
    }
}
