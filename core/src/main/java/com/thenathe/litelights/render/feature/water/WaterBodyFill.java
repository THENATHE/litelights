package com.thenathe.litelights.render.feature.water;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;

/**
 * Measures a body of water by filling it from one block through the six faces, giving up as soon as
 * it is too big to be a small one (CameraWaterBody): more blocks than the limit, or wider, taller or
 * longer than the span on any axis. The fill never visits more than the limit, so a lake or the sea
 * costs no more than a tank does.
 */
final class WaterBodyFill {
    /** Whether the block at a world position holds water (a source, flowing or waterlogged). */
    @FunctionalInterface
    interface WaterTest {
        boolean isWater(int x, int y, int z);
    }

    private final int maxBlocks;
    private final int maxSpan;
    private final LongOpenHashSet visited = new LongOpenHashSet();
    private final long[] queue;

    private int minX;
    private int minY;
    private int minZ;
    private int maxX;
    private int maxY;
    private int maxZ;

    WaterBodyFill(int maxBlocks, int maxSpan) {
        this.maxBlocks = maxBlocks;
        this.maxSpan = maxSpan;
        this.queue = new long[maxBlocks];
    }

    /**
     * Fills the water from the block at x, y, z. Returns true when it is a whole small body, whose box
     * {@link #minX()} to {@link #maxX()} (and so on) then holds; false when the block holds no water
     * or the body is too big.
     */
    boolean fill(int x, int y, int z, WaterTest water) {
        visited.clear();
        if (!water.isWater(x, y, z)) {
            return false;
        }
        minX = maxX = x;
        minY = maxY = y;
        minZ = maxZ = z;
        long start = BlockPos.asLong(x, y, z);
        visited.add(start);
        queue[0] = start;
        int head = 0;
        int tail = 1;
        while (head < tail) {
            long block = queue[head++];
            int bx = BlockPos.getX(block);
            int by = BlockPos.getY(block);
            int bz = BlockPos.getZ(block);
            for (int face = 0; face < 6; face++) {
                int nx = bx + (face == 0 ? -1 : face == 1 ? 1 : 0);
                int ny = by + (face == 2 ? -1 : face == 3 ? 1 : 0);
                int nz = bz + (face == 4 ? -1 : face == 5 ? 1 : 0);
                long neighbour = BlockPos.asLong(nx, ny, nz);
                if (visited.contains(neighbour) || !water.isWater(nx, ny, nz)) {
                    continue;
                }
                if (tail == maxBlocks) {
                    return false;
                }
                visited.add(neighbour);
                queue[tail++] = neighbour;
                minX = Math.min(minX, nx);
                minY = Math.min(minY, ny);
                minZ = Math.min(minZ, nz);
                maxX = Math.max(maxX, nx);
                maxY = Math.max(maxY, ny);
                maxZ = Math.max(maxZ, nz);
                if (maxX - minX >= maxSpan || maxY - minY >= maxSpan || maxZ - minZ >= maxSpan) {
                    return false;
                }
            }
        }
        return true;
    }

    int minX() {
        return minX;
    }

    int minY() {
        return minY;
    }

    int minZ() {
        return minZ;
    }

    int maxX() {
        return maxX;
    }

    int maxY() {
        return maxY;
    }

    int maxZ() {
        return maxZ;
    }
}
