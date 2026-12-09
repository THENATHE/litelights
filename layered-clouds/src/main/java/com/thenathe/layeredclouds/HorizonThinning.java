package com.thenathe.layeredclouds;

/**
 * Fewer fair-weather clouds toward the horizon (since 1.5.0). Seen from the ground, a line of sight toward the horizon
 * passes through a level's clouds at an ever shallower angle, so past some distance it crosses more than one of them
 * and the far sky piles up into a white band. From there on each fair-weather body is kept with a chance that falls
 * with its distance, {@code start / distance}, which keeps the apparent cover about even out to the reach, and a
 * level's flat clouds thin by the same share.
 *
 * <p>Where the piling up starts follows from how high the level stands over the camera and how wide its clouds are
 * against how thick: a line of sight at distance d crosses about (thickness × d) / (height × width) clouds, which is
 * one at {@code height × width / thickness}. The height is taken from a camera on the ground under the overworld's
 * clouds ({@link #GROUND_BELOW}), not the camera's own, so the thinning only ever eases off as the camera climbs toward
 * the clouds (it would otherwise start nearer, the higher the camera), and is gone once the camera is among them or
 * above.
 *
 * <p>A body is kept or dropped whole, from its own hash against the chance, so the bodies kept further out are a part
 * of those kept nearer and nothing changes shape. The camera it is measured from is snapped to a coarse grid
 * ({@link #PLACE_STEP}, {@link #HEIGHT_STEP}) and kept with each chunk, so it changes only now and then, and the chunks
 * it touches are sampled again and fade. Storms are never thinned: their own bodies and the deck are left alone, and a
 * fair-weather body a storm lifts goes back to the weather's own number as it lifts.
 */
final class HorizonThinning {
    /** No thinning: a caller that gives no camera height, or a sky other than the rounded one. */
    static final HorizonThinning NONE = new HorizonThinning(0.0, 0.0, Double.NaN);

    /** The camera's place is snapped to this many blocks. */
    static final double PLACE_STEP = 256.0;
    /** The camera's height is snapped to this many blocks. */
    static final double HEIGHT_STEP = 16.0;
    /**
     * A body's width against its thickness, for where lines of sight start to cross more than one: a middling body is
     * about 150 blocks across and 35 thick.
     */
    static final double BODY_WIDTH_PER_THICKNESS = 4.5;
    /** How far the low level's floor stands over a camera on the ground, in blocks: the overworld's 192 over sea level. */
    static final double GROUND_BELOW = 128.0;
    /** With the clouds this far over the camera, in blocks, the thinning is whole; at the other, gone. */
    static final double WHOLE_BELOW = 112.0;
    static final double GONE_BELOW = 16.0;

    private final double cameraX;
    private final double cameraZ;
    private final double cameraHeight;
    /** Per grid: where its flat clouds start to thin, and how much of the thinning there is (0 none). */
    private final double[] flatStart = new double[LayeredLevels.GRIDS.size()];
    private final double[] flatWeight = new double[LayeredLevels.GRIDS.size()];
    private final double bodyStart;
    private final double bodyWeight;

    private HorizonThinning(double cameraX, double cameraZ, double cameraHeight) {
        this.cameraX = cameraX;
        this.cameraZ = cameraZ;
        this.cameraHeight = cameraHeight;
        boolean known = !Double.isNaN(cameraHeight);
        for (LayeredLevels.Grid grid : LayeredLevels.GRIDS) {
            double widthPerThickness = grid.feature() / (grid.flatSteps() * (double) LayeredLevels.STEP);
            flatStart[grid.index()] = (GROUND_BELOW + grid.bottom()) * widthPerThickness;
            flatWeight[grid.index()] = known ? weight(grid.bottom() - cameraHeight) : 0.0;
        }
        bodyStart = GROUND_BELOW * BODY_WIDTH_PER_THICKNESS;
        bodyWeight = known ? weight(LayeredLevels.grid(0).bottom() - cameraHeight) : 0.0;
    }

    /**
     * The thinning seen from a camera, snapped to the coarse grid.
     *
     * @param cameraHeight the camera's height over the clouds' floor in blocks, below it negative; NaN for none
     */
    static HorizonThinning from(double cameraX, double cameraZ, double cameraHeight) {
        if (!Double.isFinite(cameraHeight) || !Double.isFinite(cameraX) || !Double.isFinite(cameraZ)) {
            return NONE;
        }
        double height = Math.round(cameraHeight / HEIGHT_STEP) * HEIGHT_STEP;
        if (weight(LayeredLevels.grid(0).bottom() - height) <= 0.0) {
            return NONE;
        }
        return new HorizonThinning(Math.round(cameraX / PLACE_STEP) * PLACE_STEP, Math.round(cameraZ / PLACE_STEP) * PLACE_STEP, height);
    }

    boolean active() {
        return bodyWeight > 0.0;
    }

    /** The chance a fair-weather body whose middle is here is kept, against having no thinning: 1 near, falling far off. */
    double keepBody(double x, double z) {
        return keep(bodyWeight, bodyStart, x, z);
    }

    /** The share of a level's flat cloud cover kept here. */
    double keepFlat(int grid, double x, double z) {
        return keep(flatWeight[grid], flatStart[grid], x, z);
    }

    /**
     * Whether thinning could change anything in a rectangle of a grid: whether any of it, or any body reaching into it
     * from {@code bodyReach} away, lies past where the thinning starts.
     */
    boolean reaches(int grid, double minX, double minZ, double maxX, double maxZ, double bodyReach) {
        if (!active()) {
            return false;
        }
        double farX = Math.max(Math.abs(cameraX - minX), Math.abs(cameraX - maxX));
        double farZ = Math.max(Math.abs(cameraZ - minZ), Math.abs(cameraZ - maxZ));
        double farthest = Math.hypot(farX, farZ);
        boolean flat = flatWeight[grid] > 0.0 && farthest > flatStart[grid];
        boolean body = grid == 0 && farthest + bodyReach > bodyStart;
        return flat || body;
    }

    private double keep(double weight, double start, double x, double z) {
        if (weight <= 0.0) {
            return 1.0;
        }
        double distance = Math.hypot(x - cameraX, z - cameraZ);
        if (distance <= start) {
            return 1.0;
        }
        return 1.0 - weight * (1.0 - start / distance);
    }

    /** How much of the thinning there is with the clouds this far over the camera, in blocks: eased off as it climbs. */
    private static double weight(double below) {
        double t = Math.clamp((below - GONE_BELOW) / (WHOLE_BELOW - GONE_BELOW), 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof HorizonThinning that && Double.compare(cameraX, that.cameraX) == 0
            && Double.compare(cameraZ, that.cameraZ) == 0 && Double.compare(cameraHeight, that.cameraHeight) == 0;
    }

    @Override
    public int hashCode() {
        return Double.hashCode(cameraX) * 31 * 31 + Double.hashCode(cameraZ) * 31 + Double.hashCode(cameraHeight);
    }
}
