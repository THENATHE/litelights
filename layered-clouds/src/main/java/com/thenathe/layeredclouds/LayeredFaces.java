package com.thenathe.layeredclouds;

/**
 * How a face of the Layered clouds is packed for the GPU: two 32-bit words, read from a texel
 * buffer by {@code shaders/clouds/layered.vsh}, which expands each into a quad. Keep the two in
 * step.
 *
 * <ul>
 *   <li>Word 0: the box's place in its grid's cells from the build's origin, x in the low 14 bits
 *   and z in the next 14, both signed, and in the top 4 how deep the face is, less one: how many
 *   rows a top or bottom runs over along z, or how many steps a wall runs up.</li>
 *   <li>Word 1, from the lowest bit: the step (7 bits), the side (3: down, up, north, south, west,
 *   east), the boxes' width as a shift (3), how many boxes the face runs over less one (5; along x,
 *   or along z for the west and east sides), the grid (2), the change it is in (2: steady,
 *   appearing, going), how many steps of cloud are over it in its column (5) and how stormy the
 *   column is (5).</li>
 * </ul>
 */
public final class LayeredFaces {
    public static final int WORDS = 2;
    public static final int BYTES = WORDS * Integer.BYTES;

    public static final int DOWN = 0;
    public static final int UP = 1;
    public static final int NORTH = 2;
    public static final int SOUTH = 3;
    public static final int WEST = 4;
    public static final int EAST = 5;

    public static final int STEADY = 0;
    public static final int APPEARING = 1;
    public static final int GOING = 2;

    public static final int LONGEST_RUN = 32;
    public static final int DEEPEST_RUN = 16;
    public static final int MOST_SHADE = 31;

    static final int STEP_BITS = 0;
    static final int SIDE_BITS = 7;
    static final int SHIFT_BITS = 10;
    static final int RUN_BITS = 13;
    static final int GRID_BITS = 18;
    static final int CHANGE_BITS = 20;
    static final int SHADE_BITS = 22;
    static final int STORM_BITS = 27;
    /** Every field of word 1 but the run, for telling whether two faces can be joined. */
    static final int ALL_BUT_RUN = ~(31 << RUN_BITS);
    /** Every field of word 1 but the step and the shade, for joining wall faces up a wall. */
    static final int ALL_BUT_STEP_AND_SHADE = ~(127 << STEP_BITS | 31 << SHADE_BITS);

    private LayeredFaces() {
    }

    static int place(int x, int z, int depth) {
        return (x & 0x3FFF) | (z & 0x3FFF) << 14 | (depth - 1) << 28;
    }

    static int describe(int step, int side, int shift, int grid, int change, int shade, int storm) {
        return step << STEP_BITS | side << SIDE_BITS | shift << SHIFT_BITS | grid << GRID_BITS | change << CHANGE_BITS
            | Math.min(shade, MOST_SHADE) << SHADE_BITS | Math.min(storm, 31) << STORM_BITS;
    }

    public static int x(int place) {
        return place << 18 >> 18;
    }

    public static int z(int place) {
        return place << 4 >> 18;
    }

    /** How many rows a top or bottom runs over along z, or how many steps a wall runs up, 1 to {@link #DEEPEST_RUN}. */
    public static int depth(int place) {
        return (place >>> 28) + 1;
    }

    public static int step(int description) {
        return description >>> STEP_BITS & 127;
    }

    public static int side(int description) {
        return description >>> SIDE_BITS & 7;
    }

    public static int shift(int description) {
        return description >>> SHIFT_BITS & 7;
    }

    /** How many boxes the face runs over, 1 to {@link #LONGEST_RUN}. */
    public static int run(int description) {
        return (description >>> RUN_BITS & 31) + 1;
    }

    public static int grid(int description) {
        return description >>> GRID_BITS & 3;
    }

    public static int change(int description) {
        return description >>> CHANGE_BITS & 3;
    }

    public static int shade(int description) {
        return description >>> SHADE_BITS & 31;
    }

    public static int storm(int description) {
        return description >>> STORM_BITS & 31;
    }

    static int withShade(int description, int shade) {
        return (description & ~(31 << SHADE_BITS)) | Math.min(shade, MOST_SHADE) << SHADE_BITS;
    }

    static int withRun(int description, int run) {
        return (description & ~(31 << RUN_BITS)) | (run - 1) << RUN_BITS;
    }
}
