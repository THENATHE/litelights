package com.thenathe.layeredclouds;

import java.util.List;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * One build of the Layered clouds: every face to draw round the camera, placed from the build's
 * origin in cloud space, where each chunk's faces lie in the list, and every level's near boxes
 * for what the renderer asks of the clouds round the camera (inside a cloud, under one, how high its
 * top is). Immutable once made; read on the render and client threads.
 *
 * @param originX       the build's origin in cloud space, in blocks (a whole number of every grid's cells)
 * @param faces         two words a face ({@link LayeredFaces}), {@code faceCount} faces
 * @param chunks        each chunk's run of faces, in the order they lie in the list
 * @param nearLow       the low grid's chunks at its own cell size, by key
 * @param nearUpper     the upper grids' chunks at their own cell sizes, by key (since 1.4.0)
 * @param changed       whether anything differs from the build before (a build that changed nothing need not be shown)
 * @param shadow        light let through each column of the shadow map, 0..255, or null when shadows weren't asked for
 */
public record LayeredBuild(int originX, int originZ, int[] faces, int faceCount, List<Chunk> chunks, Map<ChunkKey, ChunkVoxels> nearLow,
                           boolean changed, int levels, double cameraX, double cameraZ, @Nullable ShadowMap shadow,
                           Map<ChunkKey, ChunkVoxels> nearUpper) {
    private static final int LOW_CELL = LayeredLevels.grid(0).cell();
    /**
     * Every grid's cells and steps split the sky into boxes this many blocks across and a step high, each wholly in or
     * out of each grid's cloud: the greatest common divisor of the grids' cell widths (their bottoms are whole steps).
     */
    private static final int SHARED_COLUMN = LayeredLevels.GRIDS.stream().mapToInt(LayeredLevels.Grid::cell)
        .reduce(0, LayeredBuild::greatestCommonDivisor);

    /** A chunk's run of faces in the build's list, and its box in cloud space. */
    public record Chunk(ChunkKey key, int firstFace, int faceCount) {
    }

    /**
     * How much sunlight the clouds over each column let through, 0 to 255, over a square of
     * {@link #SIZE} texels of {@link #TEXEL} blocks round the build's origin.
     */
    public record ShadowMap(byte[] light, int cornerX, int cornerZ) {
        public static final int SIZE = 512;
        public static final int TEXEL = 16;
    }

    /** Whether a point of cloud space at a height over the floor is inside a low-level box. */
    public boolean solidAt(double cloudX, double overFloor, double cloudZ) {
        if (overFloor < 0.0) {
            return false;
        }
        int step = (int) Math.floor(overFloor / LayeredLevels.STEP);
        return step < StepBits.STEPS && solidCell(Math.floorDiv((long) Math.floor(cloudX), LOW_CELL), step,
            Math.floorDiv((long) Math.floor(cloudZ), LOW_CELL));
    }

    /**
     * How deep inside the low level's cloud a point is, in blocks: the distance to the nearest
     * box with no cloud (looked for up to {@code farthest} blocks away), or 0 outside the cloud.
     */
    public double depthInside(double cloudX, double overFloor, double cloudZ, double farthest) {
        if (!solidAt(cloudX, overFloor, cloudZ)) {
            return 0.0;
        }
        int reachCells = (int) Math.ceil(farthest / LOW_CELL);
        int reachSteps = (int) Math.ceil(farthest / LayeredLevels.STEP);
        long cellX = Math.floorDiv((long) Math.floor(cloudX), LOW_CELL);
        long cellZ = Math.floorDiv((long) Math.floor(cloudZ), LOW_CELL);
        int step = (int) Math.floor(overFloor / LayeredLevels.STEP);
        double nearest = farthest;
        for (int dz = -reachCells; dz <= reachCells; dz++) {
            for (int dx = -reachCells; dx <= reachCells; dx++) {
                double across = distanceToSpan(cloudX, (cellX + dx) * (double) LOW_CELL, LOW_CELL);
                double along = distanceToSpan(cloudZ, (cellZ + dz) * (double) LOW_CELL, LOW_CELL);
                double flat = Math.hypot(across, along);
                if (flat >= nearest) {
                    continue;
                }
                for (int dy = -reachSteps; dy <= reachSteps; dy++) {
                    int other = step + dy;
                    if (other >= 0 && other < StepBits.STEPS && solidCell(cellX + dx, other, cellZ + dz)) {
                        continue;
                    }
                    double up = other < 0 ? Math.max(0.0, overFloor) : distanceToSpan(overFloor, (double) other * LayeredLevels.STEP,
                        LayeredLevels.STEP);
                    nearest = Math.min(nearest, Math.hypot(flat, up));
                }
            }
        }
        return nearest;
    }

    /**
     * How far a point is inside the clouds of every level, in blocks, measured to the nearest face: positive inside a
     * cloud (the distance to the nearest point out of all of them), negative outside (less the distance to the nearest
     * cloud of any level), within {@code -farthest} to {@code farthest}. Where levels overlap it is the depth in all of
     * them together, so crossing from one level's box into another's doesn't count as reaching a face.
     *
     * @since 1.4.0
     */
    public double faceDistance(double cloudX, double overFloor, double cloudZ, double farthest) {
        boolean inside = solidInAnyGrid(Math.floor(cloudX), overFloor, Math.floor(cloudZ));
        long firstColumnX = (long) Math.floor((cloudX - farthest) / SHARED_COLUMN);
        long lastColumnX = (long) Math.floor((cloudX + farthest) / SHARED_COLUMN);
        long firstColumnZ = (long) Math.floor((cloudZ - farthest) / SHARED_COLUMN);
        long lastColumnZ = (long) Math.floor((cloudZ + farthest) / SHARED_COLUMN);
        int firstStep = (int) Math.floor((overFloor - farthest) / LayeredLevels.STEP);
        int lastStep = (int) Math.floor((overFloor + farthest) / LayeredLevels.STEP);
        double nearest = farthest;
        for (long columnZ = firstColumnZ; columnZ <= lastColumnZ; columnZ++) {
            double along = distanceToSpan(cloudZ, (double) columnZ * SHARED_COLUMN, SHARED_COLUMN);
            for (long columnX = firstColumnX; columnX <= lastColumnX; columnX++) {
                double flat = Math.hypot(distanceToSpan(cloudX, (double) columnX * SHARED_COLUMN, SHARED_COLUMN), along);
                if (flat >= nearest) {
                    continue;
                }
                for (int step = firstStep; step <= lastStep; step++) {
                    double up = distanceToSpan(overFloor, (double) step * LayeredLevels.STEP, LayeredLevels.STEP);
                    double distance = Math.hypot(flat, up);
                    if (distance < nearest && solidInAnyGrid((double) columnX * SHARED_COLUMN, step * (double) LayeredLevels.STEP,
                            (double) columnZ * SHARED_COLUMN) != inside) {
                        nearest = distance;
                    }
                }
            }
        }
        return inside ? nearest : -nearest;
    }

    /** The share of the low level's columns within {@code radius} blocks of a point that hold any cloud. */
    public float coverAround(double cloudX, double cloudZ, double radius) {
        int reachCells = (int) Math.ceil(radius / LOW_CELL);
        long cellX = Math.floorDiv((long) Math.floor(cloudX), LOW_CELL);
        long cellZ = Math.floorDiv((long) Math.floor(cloudZ), LOW_CELL);
        int columns = 0;
        int clouded = 0;
        for (int dz = -reachCells; dz <= reachCells; dz++) {
            for (int dx = -reachCells; dx <= reachCells; dx++) {
                if (dx * dx + dz * dz > reachCells * reachCells) {
                    continue;
                }
                columns++;
                ChunkVoxels voxels = chunkOf(cellX + dx, cellZ + dz);
                if (voxels != null && voxels.anyIn(local(cellX + dx), local(cellZ + dz))) {
                    clouded++;
                }
            }
        }
        return columns == 0 ? 0.0f : clouded / (float) columns;
    }

    /**
     * The top of the cloud the rain falls from within {@code radius} blocks of a point (each
     * column's lowest run of cloud), in blocks over the floor; -1 where there is none.
     */
    public float rainCloudTopAround(double cloudX, double cloudZ, double radius) {
        int reachCells = (int) Math.ceil(radius / LOW_CELL);
        long cellX = Math.floorDiv((long) Math.floor(cloudX), LOW_CELL);
        long cellZ = Math.floorDiv((long) Math.floor(cloudZ), LOW_CELL);
        int highest = -1;
        for (int dz = -reachCells; dz <= reachCells; dz++) {
            for (int dx = -reachCells; dx <= reachCells; dx++) {
                ChunkVoxels voxels = chunkOf(cellX + dx, cellZ + dz);
                if (voxels != null) {
                    highest = Math.max(highest, voxels.lowestRunTop(local(cellX + dx), local(cellZ + dz)));
                }
            }
        }
        return highest < 0 ? -1.0f : highest * (float) LayeredLevels.STEP;
    }

    /**
     * The underside of the low level's cloud round a point: the lowest step of cloud of the columns within {@code radius}
     * blocks, in blocks over the floor; -1 where there is none. Since 1.7.0 a tall cloud's underside lies over the floor
     * toward its rim and in its hollows, so this is where rain or a bolt would leave the cloud there; the floor itself
     * stays the lowest any cloud reaches.
     *
     * @since 1.7.0
     */
    public float cloudBaseAround(double cloudX, double cloudZ, double radius) {
        int reachCells = (int) Math.ceil(radius / LOW_CELL);
        long cellX = Math.floorDiv((long) Math.floor(cloudX), LOW_CELL);
        long cellZ = Math.floorDiv((long) Math.floor(cloudZ), LOW_CELL);
        int lowest = Integer.MAX_VALUE;
        for (int dz = -reachCells; dz <= reachCells; dz++) {
            for (int dx = -reachCells; dx <= reachCells; dx++) {
                if (dx * dx + dz * dz > reachCells * reachCells) {
                    continue;
                }
                ChunkVoxels voxels = chunkOf(cellX + dx, cellZ + dz);
                if (voxels != null) {
                    int underside = voxels.lowest(local(cellX + dx), local(cellZ + dz));
                    if (underside >= 0) {
                        lowest = Math.min(lowest, underside);
                    }
                }
            }
        }
        return lowest == Integer.MAX_VALUE ? -1.0f : lowest * (float) LayeredLevels.STEP;
    }

    /** Whether the box of every grid holding a point (its corner, in whole blocks over the floor) is cloud in any of them. */
    private boolean solidInAnyGrid(double blockX, double overFloor, double blockZ) {
        if (solidAt(blockX, overFloor, blockZ)) {
            return true;
        }
        for (int index = 1; index < LayeredLevels.GRIDS.size(); index++) {
            LayeredLevels.Grid grid = LayeredLevels.grid(index);
            double overBottom = overFloor - grid.bottom();
            if (overBottom < 0.0 || overBottom >= grid.steps() * (double) LayeredLevels.STEP) {
                continue;
            }
            long cellX = Math.floorDiv((long) blockX, grid.cell());
            long cellZ = Math.floorDiv((long) blockZ, grid.cell());
            ChunkVoxels voxels = nearUpper.get(new ChunkKey(index, 0, (int) Math.floorDiv(cellX, ChunkKey.CELLS),
                (int) Math.floorDiv(cellZ, ChunkKey.CELLS)));
            if (voxels != null && voxels.solid(local(cellX), (int) Math.floor(overBottom / LayeredLevels.STEP), local(cellZ))) {
                return true;
            }
        }
        return false;
    }

    private static int greatestCommonDivisor(int first, int second) {
        return second == 0 ? first : greatestCommonDivisor(second, first % second);
    }

    private boolean solidCell(long cellX, int step, long cellZ) {
        ChunkVoxels voxels = chunkOf(cellX, cellZ);
        return voxels != null && voxels.solid(local(cellX), step, local(cellZ));
    }

    private @Nullable ChunkVoxels chunkOf(long cellX, long cellZ) {
        return nearLow.get(new ChunkKey(0, 0, (int) Math.floorDiv(cellX, ChunkKey.CELLS), (int) Math.floorDiv(cellZ, ChunkKey.CELLS)));
    }

    private static int local(long cell) {
        return (int) Math.floorMod(cell, ChunkKey.CELLS);
    }

    private static double distanceToSpan(double point, double start, double length) {
        if (point < start) {
            return start - point;
        }
        return Math.max(0.0, point - (start + length));
    }
}
