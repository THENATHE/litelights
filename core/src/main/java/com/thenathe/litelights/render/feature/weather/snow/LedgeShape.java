package com.thenathe.litelights.render.feature.weather.snow;

import java.util.Arrays;
import org.jspecify.annotations.Nullable;

/**
 * A block's shape as the visual snow's ledges read it (SnowLedges): where a block stands on a wider
 * one, the lower block's top shows round its foot, and snow lies on that ring. Worked out once per
 * block state from the flat (upward and downward) faces of what is drawn, on the grid of sixteenths
 * {@link SnowSurfaces} uses, so it holds for any block of any mod without a list of names.
 *
 * <ul>
 *   <li>{@link #standsOn}: a face looks down from the very bottom of the block's space, so the block
 *   stands on the one below it rather than hanging over it (a top slab, a trapdoor shut at the top);</li>
 *   <li>the foot: every sixteenth under a downward face in the lower half of the space. A wall's or a
 *   fence's arms count as foot, so an arm over the ledge covers it; a head high up (a lightning rod's)
 *   doesn't, and snow lies under it no deeper than its underside ({@link #headroom});</li>
 *   <li>the top: every sixteenth wholly under an upward face at the very top of the space, the face a
 *   block above stands on (a fence post's top, not its rails a sixteenth lower);</li>
 *   <li>the cover: every sixteenth under any flat face, as seen from the sky, for blocks further up
 *   the column, which keep the snow off whatever they hang over.</li>
 * </ul>
 *
 * <p>Masks are 256 bits, a bit per sixteenth of the footprint ({@code z * 16 + x}), in four longs.
 * The foot and the cover take every sixteenth a face touches at all, the top only those it covers
 * whole, so a ring never runs under the block above or past the edge of the block below.
 *
 * <p>Where the block's outline is given ({@link Builder#outline}), the foot, the cover and whether
 * it stands are read only within it (snow137): another mod's wrapper or a resource pack may hand
 * out parts of its own with the block's, and a layer over the whole floor would make a fence post
 * as wide as the wall under it. A guard: LambdaBetterGrass 2.10.0 was checked and adds none.
 */
public final class LedgeShape {
    static final int GRID = SnowSurfaces.GRID;
    static final int WORDS = GRID * GRID / Long.SIZE;
    /** Snow on a ledge is never higher than the block's own space. */
    static final int NO_HEAD = GRID;
    public static final LedgeShape EMPTY = new Builder().build();

    private static final double EPSILON = 1.0e-3;

    private final boolean standsOn;
    private final long[] foot;
    private final long[] top;
    private final long[] cover;
    private final byte[] headroom;

    private LedgeShape(boolean standsOn, long[] foot, long[] top, long[] cover, byte[] headroom) {
        this.standsOn = standsOn;
        this.foot = foot;
        this.top = top;
        this.cover = cover;
        this.headroom = headroom;
    }

    /** Whether the block stands on the block below it. */
    public boolean standsOn() {
        return standsOn;
    }

    /** Whether the block stands on the block below with a foot smaller than a whole block, so a ledge can show round it. */
    public boolean standsNarrow() {
        return standsOn && !isFull(foot);
    }

    /**
     * The sixteenths of {@code lower}'s top left showing round {@code upper}'s foot, or null where
     * there are none: where the upper block is as wide as the lower one or wider, or doesn't stand on it.
     */
    public static long @Nullable [] ledge(LedgeShape lower, LedgeShape upper) {
        if (!upper.standsOn) {
            return null;
        }
        long[] ledge = new long[WORDS];
        boolean any = false;
        for (int word = 0; word < WORDS; word++) {
            ledge[word] = lower.top[word] & ~upper.foot[word];
            any |= ledge[word] != 0L;
        }
        return any ? ledge : null;
    }

    /**
     * Whether {@code upper} rests on {@code lower}'s top: it stands on the floor of its space and its
     * foot meets the top of the block below. A chain or a fence over a bottom slab stands on nothing
     * (snow137): it hangs over the half block between them, so the slab keeps its snow round what
     * hangs over it instead of waiting for a ring that has no top to lie on.
     */
    public static boolean restsOn(LedgeShape lower, LedgeShape upper) {
        if (!upper.standsOn) {
            return false;
        }
        for (int word = 0; word < WORDS; word++) {
            if ((lower.top[word] & upper.foot[word]) != 0L) {
                return true;
            }
        }
        return false;
    }

    /** Takes out of {@code ledge} what this block, higher up the column, hangs over; whether anything is left. */
    public boolean shelter(long[] ledge) {
        boolean any = false;
        for (int word = 0; word < WORDS; word++) {
            ledge[word] &= ~cover[word];
            any |= ledge[word] != 0L;
        }
        return any;
    }

    /**
     * The height of snow {@code depth} sixteenths deep on each sixteenth of {@code ledge}, in this
     * block's own space: held under any part of this block over it, 0 off the ledge.
     */
    public int[] snowHeights(long[] ledge, int depth) {
        int[] heights = new int[GRID * GRID];
        for (int cell = 0; cell < heights.length; cell++) {
            if (has(ledge, cell)) {
                heights[cell] = Math.min(depth, headroom[cell]);
            }
        }
        return heights;
    }

    /** The lowest part of the block over a sixteenth of its footprint (above its foot), in sixteenths. */
    public int headroom(int x, int z) {
        return headroom[z * GRID + x];
    }

    public boolean inFoot(int x, int z) {
        return has(foot, z * GRID + x);
    }

    public boolean inTop(int x, int z) {
        return has(top, z * GRID + x);
    }

    public boolean inCover(int x, int z) {
        return has(cover, z * GRID + x);
    }

    static boolean has(long[] mask, int cell) {
        return (mask[cell >>> 6] & 1L << (cell & 63)) != 0L;
    }

    private static boolean isFull(long[] mask) {
        for (long word : mask) {
            if (word != -1L) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LedgeShape shape && standsOn == shape.standsOn && Arrays.equals(foot, shape.foot)
            && Arrays.equals(top, shape.top) && Arrays.equals(cover, shape.cover) && Arrays.equals(headroom, shape.headroom);
    }

    @Override
    public int hashCode() {
        int hash = Boolean.hashCode(standsOn);
        hash = 31 * hash + Arrays.hashCode(foot);
        hash = 31 * hash + Arrays.hashCode(top);
        hash = 31 * hash + Arrays.hashCode(cover);
        return 31 * hash + Arrays.hashCode(headroom);
    }

    /** Collects a block's flat faces, in blocks (0 to 1 across its space). */
    public static final class Builder {
        /** Every sixteenth under a downward face at the very bottom of the space. */
        private final long[] bottom = new long[WORDS];
        private final long[] outline = new long[WORDS];
        private final long[] foot = new long[WORDS];
        private final long[] top = new long[WORDS];
        private final long[] cover = new long[WORDS];
        private final byte[] headroom = new byte[GRID * GRID];

        public Builder() {
            Arrays.fill(headroom, (byte) NO_HEAD);
        }

        /**
         * A flat face at height {@code y}, looking up or down, over x from {@code minX} to
         * {@code maxX} and z from {@code minZ} to {@code maxZ}. {@code square}: its edges run along the
         * grid (a face turned on the slant only marks the foot and the cover, by its bounds).
         */
        public Builder face(double minX, double minZ, double maxX, double maxZ, double y, boolean up, boolean square) {
            int touchMinX = Math.max(0, (int) Math.floor(minX * GRID + EPSILON));
            int touchMinZ = Math.max(0, (int) Math.floor(minZ * GRID + EPSILON));
            int touchMaxX = Math.min(GRID, (int) Math.ceil(maxX * GRID - EPSILON));
            int touchMaxZ = Math.min(GRID, (int) Math.ceil(maxZ * GRID - EPSILON));
            if (touchMinX >= touchMaxX || touchMinZ >= touchMaxZ) {
                return this;
            }
            mark(cover, touchMinX, touchMinZ, touchMaxX, touchMaxZ);
            if (up) {
                if (square && y >= 1.0 - EPSILON) {
                    int wholeMinX = Math.max(0, (int) Math.ceil(minX * GRID - EPSILON));
                    int wholeMinZ = Math.max(0, (int) Math.ceil(minZ * GRID - EPSILON));
                    int wholeMaxX = Math.min(GRID, (int) Math.floor(maxX * GRID + EPSILON));
                    int wholeMaxZ = Math.min(GRID, (int) Math.floor(maxZ * GRID + EPSILON));
                    mark(top, wholeMinX, wholeMinZ, wholeMaxX, wholeMaxZ);
                }
                return this;
            }
            if (y <= EPSILON) {
                mark(bottom, touchMinX, touchMinZ, touchMaxX, touchMaxZ);
            }
            if (y <= 0.5 + EPSILON) {
                mark(foot, touchMinX, touchMinZ, touchMaxX, touchMaxZ);
                return this;
            }
            int underside = Math.min(NO_HEAD, (int) Math.floor(y * GRID + EPSILON));
            for (int z = touchMinZ; z < touchMaxZ; z++) {
                for (int x = touchMinX; x < touchMaxX; x++) {
                    headroom[z * GRID + x] = (byte) Math.min(headroom[z * GRID + x], underside);
                }
            }
            return this;
        }

        /**
         * A flat face turned on the slant (snow137: a sign's board at one of its diagonal turns), its
         * corners given in order: it marks the foot, the cover and the underside headroom on the
         * sixteenths whose middles lie inside it, so a thin board turned across the block covers a
         * thin diagonal band rather than the square round it. A face too thin to hold any middle
         * marks the sixteenth at its own middle.
         */
        public Builder slantedFace(float[] x, float[] z, double y, boolean up) {
            long[] cells = new long[WORDS];
            boolean any = false;
            for (int cellZ = 0; cellZ < GRID; cellZ++) {
                for (int cellX = 0; cellX < GRID; cellX++) {
                    if (inside(x, z, (cellX + 0.5) / GRID, (cellZ + 0.5) / GRID)) {
                        int cell = cellZ * GRID + cellX;
                        cells[cell >>> 6] |= 1L << (cell & 63);
                        any = true;
                    }
                }
            }
            if (!any) {
                double middleX = (x[0] + x[1] + x[2] + x[3]) / 4.0;
                double middleZ = (z[0] + z[1] + z[2] + z[3]) / 4.0;
                int cellX = Math.clamp((int) Math.floor(middleX * GRID), 0, GRID - 1);
                int cellZ = Math.clamp((int) Math.floor(middleZ * GRID), 0, GRID - 1);
                int cell = cellZ * GRID + cellX;
                cells[cell >>> 6] |= 1L << (cell & 63);
            }
            orInto(cover, cells);
            if (up) {
                return this;
            }
            if (y <= EPSILON) {
                orInto(bottom, cells);
            }
            if (y <= 0.5 + EPSILON) {
                orInto(foot, cells);
                return this;
            }
            int underside = Math.min(NO_HEAD, (int) Math.floor(y * GRID + EPSILON));
            for (int cell = 0; cell < GRID * GRID; cell++) {
                if (has(cells, cell)) {
                    headroom[cell] = (byte) Math.min(headroom[cell], underside);
                }
            }
            return this;
        }

        /** Whether a point lies inside a convex four-cornered face, whichever way round its corners run. */
        private static boolean inside(float[] x, float[] z, double pointX, double pointZ) {
            boolean anyLeft = false;
            boolean anyRight = false;
            for (int corner = 0; corner < 4; corner++) {
                int next = (corner + 1) % 4;
                double turn = (x[next] - x[corner]) * (pointZ - z[corner]) - (z[next] - z[corner]) * (pointX - x[corner]);
                anyLeft |= turn > 0.0;
                anyRight |= turn < 0.0;
            }
            return !(anyLeft && anyRight);
        }

        private static void orInto(long[] mask, long[] cells) {
            for (int word = 0; word < WORDS; word++) {
                mask[word] |= cells[word];
            }
        }

        /** Whether any flat face has been given. */
        public boolean hasFaces() {
            return !isEmpty(cover);
        }

        /** A box, as a shape's boxes come: its bottom looks down and its top looks up. */
        public Builder box(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
            face(minX, minZ, maxX, maxZ, minY, false, true);
            return face(minX, minZ, maxX, maxZ, maxY, true, true);
        }

        /**
         * A box of the block's outline, by its footprint in blocks: where the block itself is. Once
         * any is given, faces outside the outline count for neither the foot nor the cover.
         */
        public Builder outline(double minX, double minZ, double maxX, double maxZ) {
            int touchMinX = Math.max(0, (int) Math.floor(minX * GRID + EPSILON));
            int touchMinZ = Math.max(0, (int) Math.floor(minZ * GRID + EPSILON));
            int touchMaxX = Math.min(GRID, (int) Math.ceil(maxX * GRID - EPSILON));
            int touchMaxZ = Math.min(GRID, (int) Math.ceil(maxZ * GRID - EPSILON));
            mark(outline, touchMinX, touchMinZ, touchMaxX, touchMaxZ);
            return this;
        }

        public LedgeShape build() {
            boolean clipped = !isEmpty(outline);
            long[] keptFoot = foot.clone();
            long[] keptCover = cover.clone();
            boolean standsOn = false;
            for (int word = 0; word < WORDS; word++) {
                long within = clipped ? outline[word] : -1L;
                keptFoot[word] &= within;
                keptCover[word] &= within;
                standsOn |= (bottom[word] & within) != 0L;
            }
            return new LedgeShape(standsOn, keptFoot, top.clone(), keptCover, headroom.clone());
        }

        private static boolean isEmpty(long[] mask) {
            for (long word : mask) {
                if (word != 0L) {
                    return false;
                }
            }
            return true;
        }

        private static void mark(long[] mask, int minX, int minZ, int maxX, int maxZ) {
            for (int z = minZ; z < maxZ; z++) {
                for (int x = minX; x < maxX; x++) {
                    int cell = z * GRID + x;
                    mask[cell >>> 6] |= 1L << (cell & 63);
                }
            }
        }
    }
}
