package com.thenathe.litelights.clouds.field;

import java.util.List;

/**
 * How much a weather mod's storms clear the fair-weather sky round them, at one tick: the air
 * sinking round a storm leaves few heaped clouds near it, so a storm stands in clearer sky rather
 * than in the same field of cumulus as anywhere else. Only LiteLights' own fair-weather heaped
 * clouds take it ({@link PuffShape}); the storms' own clouds and the layers do not.
 *
 * <p>Test code since 1.3.7: only the Dynamic clouds' field applied it (see {@link CloudField}).
 */
final class StormClearing {
    /**
     * Clear out to this many times the storm's ellipse at its size now past its cloud's outline (1:
     * as far beyond its edge as the ellipse's edge is from its middle, along each axis)...
     */
    private static final double CLEAR_PAST_OUTLINE = 1.0;
    /** ... and back to the usual sky by this many past it. */
    private static final double SKY_PAST_OUTLINE = 2.5;
    /** How much of the fair-weather cloud goes at most. */
    private static final double STRENGTH = 0.85;
    /** A young storm clears as at least this share of its full size, so it doesn't stand in a full field of cumulus. */
    private static final double SMALLEST_SHARE = 0.25;

    private final double[] centreX;
    private final double[] centreZ;
    private final double[] cos;
    private final double[] sin;
    private final double[] longAxis;
    private final double[] shortAxis;
    private final double[] weight;
    private final double[] clearTo;
    private final double[] skyFrom;

    StormClearing(List<RegionalStorm> storms, double tick) {
        int count = storms.size();
        centreX = new double[count];
        centreZ = new double[count];
        cos = new double[count];
        sin = new double[count];
        longAxis = new double[count];
        shortAxis = new double[count];
        weight = new double[count];
        clearTo = new double[count];
        skyFrom = new double[count];
        for (int i = 0; i < count; i++) {
            RegionalStorm storm = storms.get(i);
            double size = storm.size(tick);
            double shown = Math.max(size, SMALLEST_SHARE);
            centreX[i] = storm.centreX(tick);
            centreZ[i] = storm.centreZ(tick);
            cos[i] = Math.cos(storm.angle());
            sin[i] = Math.sin(storm.angle());
            // Its own ellipse: a long front clears a band along its length, not a circle as wide as it is long.
            longAxis[i] = storm.majorAxis() * shown;
            shortAxis[i] = storm.radius() / Math.sqrt(storm.stretch()) * shown;
            weight[i] = storm.presence() * FieldMath.smoothstep(0.0, 0.3, size);
            // A lobed outline reaches up to 1.6 of the ellipse; the clear sky starts past it.
            clearTo[i] = storm.outlineReach() + CLEAR_PAST_OUTLINE;
            skyFrom[i] = storm.outlineReach() + SKY_PAST_OUTLINE;
        }
    }

    /** How much of the fair-weather cloud is cleared at a world position, 0..1. */
    double at(double worldX, double worldZ) {
        double cleared = 0.0;
        for (int i = 0; i < weight.length; i++) {
            if (weight[i] <= 0.0) {
                continue;
            }
            double dx = worldX - centreX[i];
            double dz = worldZ - centreZ[i];
            double along = (dx * cos[i] + dz * sin[i]) / longAxis[i];
            double across = (dz * cos[i] - dx * sin[i]) / shortAxis[i];
            double distance = Math.sqrt(along * along + across * across);
            if (distance >= skyFrom[i]) {
                continue;
            }
            cleared = Math.max(cleared, weight[i] * (1.0 - FieldMath.smoothstep(clearTo[i], skyFrom[i], distance)));
        }
        return STRENGTH * cleared;
    }
}
