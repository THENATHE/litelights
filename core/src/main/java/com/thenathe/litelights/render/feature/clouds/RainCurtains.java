package com.thenathe.litelights.render.feature.clouds;

import com.thenathe.litelights.clouds.field.CloudType;
import com.thenathe.litelights.clouds.field.RegionalStorm;
import java.util.Arrays;
import java.util.List;

/**
 * The rain falling under Almanac's storms, drawn as grey curtains between a distant storm's base and the
 * ground ({@code layered_rain.fsh}): each storm
 * near the camera as the ellipse its rain falls in (its rain core, at its size now), the height of
 * its cloud's base and how hard it rains, placed every frame from the storm's own numbers, so the
 * curtains travel and grow with their storms and nothing changes when the cloud maps are rebuilt.
 * The rain near the camera is the weather particles'; the curtains begin further out.
 */
final class RainCurtains {
    /** How much a block of a storm's rain at full strength dims what is behind it. */
    static final float RAIN_EXTINCTION = 0.0011f;
    /** The curtains begin this far from the camera: the rain round it is the weather particles'. */
    static final float RAIN_NEAR = 96.0f;
    /** At most this many storms' rain is drawn: the nearest. */
    static final int MOST = 16;
    /** Floats a storm takes: centre x, z (camera-relative), the long axis's cos and sin; the long and short semi-axes, the base (camera-relative y), the rain's strength. */
    static final int FLOATS = 8;
    /** Rain falls from a storm's deck, whose base sits this far over the floor (its ragged base hangs lower). */
    private static final float BASE_OVER_FLOOR = CloudType.NIMBOSTRATUS.heights().base();

    /** How far over the floor the rain begins: a deck's base, or the clouds' own. */
    private final float baseOverFloor;

    private final float[] areas = new float[MOST * FLOATS];
    private final double[] distances = new double[MOST];
    private int count;

    RainCurtains() {
        this(BASE_OVER_FLOOR);
    }

    /** For clouds whose decks sit elsewhere (the Layered clouds' sit on the floor). */
    RainCurtains(float baseOverFloor) {
        this.baseOverFloor = baseOverFloor;
    }

    /** The storms' rain at a tick round the camera; empty for LiteLights' own sky. */
    void update(List<RegionalStorm> storms, double tick, double cameraX, double cameraY, double cameraZ, float floorY, double reach) {
        count = 0;
        Arrays.fill(distances, Double.POSITIVE_INFINITY);
        for (RegionalStorm storm : storms) {
            double size = storm.size(tick);
            double strength = storm.presence() * smoothstep(0.0, 0.3, size) * (0.55 + 0.45 * storm.strength());
            if (strength <= 0.01) {
                continue;
            }
            double stretch = Math.sqrt(storm.stretch());
            double longAxis = storm.radius() * stretch * size * storm.rainCoreShare();
            double shortAxis = storm.radius() / stretch * size * storm.rainCoreShare();
            double dx = storm.centreX(tick) - cameraX;
            double dz = storm.centreZ(tick) - cameraZ;
            double distance = Math.max(Math.sqrt(dx * dx + dz * dz) - longAxis, 0.0);
            if (distance > reach) {
                continue;
            }
            // Keep the nearest: replace the farthest held once all slots are taken.
            int slot = count < MOST ? count++ : farthest();
            if (distance >= distances[slot]) {
                continue;
            }
            distances[slot] = distance;
            int at = slot * FLOATS;
            areas[at] = (float) dx;
            areas[at + 1] = (float) dz;
            areas[at + 2] = (float) Math.cos(storm.angle());
            areas[at + 3] = (float) Math.sin(storm.angle());
            areas[at + 4] = (float) Math.max(longAxis, 1.0);
            areas[at + 5] = (float) Math.max(shortAxis, 1.0);
            areas[at + 6] = floorY + baseOverFloor;
            areas[at + 7] = (float) strength;
        }
    }

    private int farthest() {
        int slot = 0;
        for (int i = 1; i < MOST; i++) {
            if (distances[i] > distances[slot]) {
                slot = i;
            }
        }
        return slot;
    }

    int count() {
        return count;
    }

    float[] areas() {
        return areas;
    }

    void clear() {
        count = 0;
    }

    private static double smoothstep(double from, double to, double value) {
        double t = Math.clamp((value - from) / (to - from), 0.0, 1.0);
        return t * t * (3.0 - 2.0 * t);
    }
}
