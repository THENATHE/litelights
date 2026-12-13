package com.thenathe.litelights.render.feature.farterrain.land;

import java.util.function.LongPredicate;

/**
 * How far land reaches from the camera in eight directions (east first, then every 45 degrees
 * toward the south, as the world's x and z run): along each, the distance to the first point no
 * tile covers ({@code reach}), and to the first point not covered at the level Detail draws there
 * or finer ({@code detail}). The spread between the best and the worst direction shows whether a
 * fill grows evenly round the player or runs ahead on one side.
 *
 * <p>Pure, so the unit tests and the QA read it the same way: {@code stored} says which tiles exist.
 */
final class FillShape {
    static final int DIRECTIONS = 8;
    /** The step along each direction, in blocks: half a level-0 tile. */
    static final double STEP = 16.0;

    record Reading(double[] reach, double[] detail) {
        double reachSpread() {
            return spread(reach);
        }

        double detailSpread() {
            return spread(detail);
        }

        private static double spread(double[] radii) {
            double least = Double.MAX_VALUE;
            double most = 0.0;
            for (double radius : radii) {
                least = Math.min(least, radius);
                most = Math.max(most, radius);
            }
            return most - least;
        }
    }

    private FillShape() {
    }

    /**
     * Walks out from the camera in each direction to {@code limit} blocks. {@code levelDistance}
     * is Detail's, which says the level wanted at each distance.
     */
    static Reading measure(LongPredicate stored, double cameraX, double cameraZ, double limit, float levelDistance) {
        double[] reach = new double[DIRECTIONS];
        double[] detail = new double[DIRECTIONS];
        for (int direction = 0; direction < DIRECTIONS; direction++) {
            double angle = direction * Math.PI / 4.0;
            double stepX = Math.cos(angle);
            double stepZ = Math.sin(angle);
            boolean detailed = true;
            double radius = 0.0;
            for (; radius <= limit; radius += STEP) {
                int x = (int) Math.floor(cameraX + stepX * radius);
                int z = (int) Math.floor(cameraZ + stepZ * radius);
                int finest = finestLevel(stored, x, z);
                if (finest < 0) {
                    break;
                }
                if (detailed && finest > levelAt(radius, levelDistance)) {
                    detail[direction] = radius;
                    detailed = false;
                }
            }
            reach[direction] = Math.min(radius, limit);
            if (detailed) {
                detail[direction] = reach[direction];
            }
        }
        return new Reading(reach, detail);
    }

    /** The finest level with a tile over this column, or -1 where none is. */
    static int finestLevel(LongPredicate stored, int x, int z) {
        for (int level = 0; level <= TileKey.MAX_LEVEL; level++) {
            int span = TileKey.span(level);
            if (stored.test(TileKey.of(level, Math.floorDiv(x, span), Math.floorDiv(z, span)))) {
                return level;
            }
        }
        return -1;
    }

    /** The level Detail draws land at this far out: a tile splits while it is closer than {@code levelDistance << level}. */
    static int levelAt(double distance, float levelDistance) {
        int level = 0;
        while (level < TileKey.MAX_LEVEL && distance >= (double) levelDistance * (2 << level)) {
            level++;
        }
        return level;
    }
}
