package com.thenathe.litelights.clouds.field;

/**
 * One lobe of a storm's cloud outline (Almanac's {@code Storm.Lobe}), in the storm's own frame,
 * where its full-grown ellipse is the unit circle: the lobe's centre is {@code along} long semi-axes
 * and {@code across} short ones from the storm's centre, and the lobe is an ellipse shaped like the
 * storm's, {@code radius} of it. Everything scales with the storm's size. The union of a storm's
 * lobes is its cloud's outline; its rain stays on the ellipse.
 */
public record StormLobe(double along, double across, double radius) {
    public StormLobe {
        if (!(radius > 0.0)) {
            throw new IllegalArgumentException("a lobe needs a radius above 0: " + radius);
        }
    }

    /** How far out the lobe reaches, in the storm's ellipse (1 is its edge). */
    public double reach() {
        return Math.hypot(along, across) + radius;
    }
}
