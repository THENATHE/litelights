package com.thenathe.layeredclouds;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * Turns a chunk's boxes into faces, as vanilla's Fancy clouds do: a box draws a side only where
 * the box beside it is empty, so the inside of a cloud has no faces. Faces in a row with the same
 * look are joined into one longer face (tops, bottoms and the north and south sides along x, the
 * west and east sides along z), up to {@link LayeredFaces#LONGEST_RUN} boxes; tops and bottoms
 * that match the ones in the rows before are then joined across rows too, up to
 * {@link LayeredFaces#DEEPEST_RUN} rows, so a deck's flat underside is a few big faces, and
 * walls that match the ones under them are joined up the wall, as many steps, lit flat with the
 * shade of their middle step.
 *
 * <p>Given the chunk as the last build had it, boxes that appeared or went since are drawn as a
 * change: the renderer fades them in or out over the change's second with a dither, never by
 * moving faces. Steady boxes keep their faces toward a changing box, so there is always a surface
 * behind one that is fading; a changing box draws no face toward a steady one, and an appearing box
 * and a going one beside each other both draw theirs, which the dither never shows together.
 *
 * <p>Faces are written chunk-local: word 0 holds the box's x and z within the chunk (8 bits each)
 * and how many rows the face covers less one (above them), placed in the build by {@link #place}.
 */
public final class LayeredMesher {
    private static final int EMPTY = 0;
    private static final int STEADY = 1;
    private static final int APPEARING = 2;
    private static final int GOING = 3;

    private final IntList faces = new IntList();
    // Runs being joined: for the sides joined along x, per side and step, the face and the x it last
    // reached in the current row; for those joined along z, per side, x and step.
    private final int[] rowFace = new int[4 * StepBits.STEPS];
    private final int[] rowEnd = new int[4 * StepBits.STEPS];
    private final int[] columnFace = new int[2 * ChunkKey.CELLS * StepBits.STEPS];
    private final int[] columnEnd = new int[2 * ChunkKey.CELLS * StepBits.STEPS];
    // Tops and bottoms of the row before, by their look and first x, for joining across rows.
    private Map<Long, Integer> lastRowFlats = new HashMap<>();
    private Map<Long, Integer> rowFlats = new HashMap<>();
    /** A face joined into the one in the row before it, to be left out. */
    private static final int JOINED = -1;

    /**
     * The faces of a chunk, as pairs of words.
     *
     * @param before    the chunk as the shown build had it, or null for no change
     * @param openSides for the north, south, west and east borders: whether the chunk beside is
     *                  drawn at another width (or not at all), so its own boxes don't hide this
     *                  chunk's border faces
     */
    public int[] mesh(ChunkKey key, ChunkVoxels now, @Nullable ChunkVoxels before, boolean[] openSides) {
        faces.clear();
        lastRowFlats.clear();
        Arrays.fill(columnEnd, Integer.MIN_VALUE);
        ChunkVoxels was = before != null ? before : now;
        int shift = key.shift();
        int grid = key.grid();
        for (int z = 0; z < ChunkKey.CELLS; z++) {
            Arrays.fill(rowEnd, Integer.MIN_VALUE);
            int rowStart = faces.size();
            for (int x = 0; x < ChunkKey.CELLS; x++) {
                int index = ChunkVoxels.index(x, z);
                long low = now.low[index] | was.low[index];
                long high = now.high[index] | was.high[index];
                if ((low | high) == 0L) {
                    continue;
                }
                int storm = now.storm[index] != 0 ? now.storm[index] : was.storm[index];
                long stepsLow = low;
                long stepsHigh = high;
                while ((stepsLow | stepsHigh) != 0L) {
                    int step;
                    if (stepsLow != 0L) {
                        step = Long.numberOfTrailingZeros(stepsLow);
                        stepsLow &= stepsLow - 1L;
                    } else {
                        step = 64 + Long.numberOfTrailingZeros(stepsHigh);
                        stepsHigh &= stepsHigh - 1L;
                    }
                    int state = state(now, was, index, step);
                    int shade = StepBits.countFrom(low, high, step + 1);
                    int change = state == APPEARING ? LayeredFaces.APPEARING : state == GOING ? LayeredFaces.GOING : LayeredFaces.STEADY;
                    if (shows(state, state(now, was, index, step - 1))) {
                        emit(x, z, step, LayeredFaces.DOWN, shift, grid, change, shade, storm);
                    }
                    if (shows(state, state(now, was, index, step + 1))) {
                        emit(x, z, step, LayeredFaces.UP, shift, grid, change, shade, storm);
                    }
                    if (shows(state, beside(now, was, x, z - 1, step, openSides))) {
                        emit(x, z, step, LayeredFaces.NORTH, shift, grid, change, shade, storm);
                    }
                    if (shows(state, beside(now, was, x, z + 1, step, openSides))) {
                        emit(x, z, step, LayeredFaces.SOUTH, shift, grid, change, shade, storm);
                    }
                    if (shows(state, beside(now, was, x - 1, z, step, openSides))) {
                        emit(x, z, step, LayeredFaces.WEST, shift, grid, change, shade, storm);
                    }
                    if (shows(state, beside(now, was, x + 1, z, step, openSides))) {
                        emit(x, z, step, LayeredFaces.EAST, shift, grid, change, shade, storm);
                    }
                }
            }
            joinRows(rowStart);
        }
        joinWalls();
        return withoutJoined();
    }

    /**
     * Joins each wall face into the one under it (the step before, the same place, length and look
     * but for the shade), up to {@link LayeredFaces#DEEPEST_RUN} steps. A wall's faces of one place
     * are made bottom up, so the one under a face always comes first.
     */
    private void joinWalls() {
        Map<Long, Integer> growing = new HashMap<>();
        int lookOnly = LayeredFaces.ALL_BUT_STEP_AND_SHADE;
        for (int face = 0; face < faces.size(); face += 2) {
            int place = faces.get(face);
            int description = faces.get(face + 1);
            if (place == JOINED || LayeredFaces.side(description) <= LayeredFaces.UP) {
                continue;
            }
            long key = (long) (description & lookOnly) << 16 | (place & 0xFFFF);
            Integer under = growing.get(key);
            if (under != null) {
                int underPlace = faces.get(under);
                int underDescription = faces.get(under + 1);
                int depth = (underPlace >>> 16 & 0xF) + 1;
                if (LayeredFaces.step(underDescription) + depth == LayeredFaces.step(description) && depth < LayeredFaces.DEEPEST_RUN) {
                    // The middle step's shade: one more step of cloud over each step further down.
                    int middleShade = LayeredFaces.shade(description) + depth / 2;
                    faces.set(under, (underPlace & 0xFFFF) | depth << 16);
                    faces.set(under + 1, LayeredFaces.withShade(underDescription, middleShade));
                    faces.set(face, JOINED);
                    continue;
                }
            }
            growing.put(key, face);
        }
    }

    /**
     * Joins this row's tops and bottoms into matching ones of the rows before: the same look, the
     * same first x and the same length.
     */
    private void joinRows(int rowStart) {
        rowFlats.clear();
        for (int face = rowStart; face < faces.size(); face += 2) {
            int description = faces.get(face + 1);
            if (LayeredFaces.side(description) > LayeredFaces.UP) {
                continue;
            }
            long key = (long) description << 8 | (faces.get(face) & 0xFF);
            Integer above = lastRowFlats.get(key);
            if (above != null) {
                int place = faces.get(above);
                int depth = (place >>> 16 & 0xF) + 1;
                if (depth < LayeredFaces.DEEPEST_RUN) {
                    faces.set(above, (place & 0xFFFF) | depth << 16);
                    faces.set(face, JOINED);
                    rowFlats.put(key, above);
                    continue;
                }
            }
            rowFlats.put(key, face);
        }
        Map<Long, Integer> swap = lastRowFlats;
        lastRowFlats = rowFlats;
        rowFlats = swap;
    }

    private int[] withoutJoined() {
        int kept = 0;
        for (int face = 0; face < faces.size(); face += 2) {
            if (faces.get(face) != JOINED) {
                kept += 2;
            }
        }
        int[] result = new int[kept];
        int at = 0;
        for (int face = 0; face < faces.size(); face += 2) {
            if (faces.get(face) != JOINED) {
                result[at++] = faces.get(face);
                result[at++] = faces.get(face + 1);
            }
        }
        return result;
    }

    /**
     * Writes a chunk's faces into a build's list, placed from its origin.
     *
     * @param originX the build's origin, in the grid's cells
     */
    public static void place(ChunkKey key, int[] chunkFaces, int originX, int originZ, int[] into, int at) {
        int scale = key.scale();
        int firstX = key.firstCellX() - originX;
        int firstZ = key.firstCellZ() - originZ;
        for (int face = 0; face < chunkFaces.length; face += 2) {
            int local = chunkFaces[face];
            int x = firstX + (local & 0xFF) * scale;
            int z = firstZ + (local >>> 8 & 0xFF) * scale;
            into[at + face] = LayeredFaces.place(x, z, (local >>> 16 & 0xF) + 1);
            into[at + face + 1] = chunkFaces[face + 1];
        }
    }

    private void emit(int x, int z, int step, int side, int shift, int grid, int change, int shade, int storm) {
        int description = LayeredFaces.describe(step, side, shift, grid, change, shade, storm);
        if (side <= LayeredFaces.SOUTH) {
            int slot = side * StepBits.STEPS + step;
            if (rowEnd[slot] == x - 1 && joins(rowFace[slot], description)) {
                rowEnd[slot] = x;
                return;
            }
            rowFace[slot] = add(x, z, description);
            rowEnd[slot] = x;
        } else {
            int slot = ((side - LayeredFaces.WEST) * ChunkKey.CELLS + x) * StepBits.STEPS + step;
            if (columnEnd[slot] == z - 1 && joins(columnFace[slot], description)) {
                columnEnd[slot] = z;
                return;
            }
            columnFace[slot] = add(x, z, description);
            columnEnd[slot] = z;
        }
    }

    /** Lengthens a face by one box if it looks the same as the next one and isn't at its longest. */
    private boolean joins(int face, int description) {
        int existing = faces.get(face + 1);
        if ((existing & LayeredFaces.ALL_BUT_RUN) != (description & LayeredFaces.ALL_BUT_RUN)) {
            return false;
        }
        int run = LayeredFaces.run(existing);
        if (run >= LayeredFaces.LONGEST_RUN) {
            return false;
        }
        faces.set(face + 1, LayeredFaces.withRun(existing, run + 1));
        return true;
    }

    private int add(int x, int z, int description) {
        int at = faces.size();
        faces.add(x | z << 8);
        faces.add(description);
        return at;
    }

    private static int state(ChunkVoxels now, ChunkVoxels was, int index, int step) {
        if (step < 0 || step >= StepBits.STEPS) {
            return EMPTY;
        }
        boolean in = StepBits.has(now.low[index], now.high[index], step);
        boolean wasIn = StepBits.has(was.low[index], was.high[index], step);
        if (in) {
            return wasIn ? STEADY : APPEARING;
        }
        return wasIn ? GOING : EMPTY;
    }

    private static int beside(ChunkVoxels now, ChunkVoxels was, int x, int z, int step, boolean[] openSides) {
        if (z < 0 && openSides[0] || z >= ChunkKey.CELLS && openSides[1] || x < 0 && openSides[2] || x >= ChunkKey.CELLS && openSides[3]) {
            return EMPTY;
        }
        return state(now, was, ChunkVoxels.index(x, z), step);
    }

    /** Whether a box in one state draws its face toward a neighbour in another. */
    private static boolean shows(int state, int neighbour) {
        return switch (state) {
            case STEADY -> neighbour != STEADY;
            case APPEARING -> neighbour == EMPTY || neighbour == GOING;
            case GOING -> neighbour == EMPTY || neighbour == APPEARING;
            default -> false;
        };
    }

    /** A growable list of ints, reused between chunks. */
    static final class IntList {
        private int[] values = new int[4096];
        private int size;

        void clear() {
            size = 0;
        }

        int size() {
            return size;
        }

        int get(int index) {
            return values[index];
        }

        void set(int index, int value) {
            values[index] = value;
        }

        void add(int value) {
            if (size == values.length) {
                values = Arrays.copyOf(values, values.length * 2);
            }
            values[size++] = value;
        }

        int[] toArray() {
            return Arrays.copyOf(values, size);
        }
    }
}
