package com.thenathe.layeredclouds;

import java.util.ArrayList;
import java.util.List;

/**
 * The weather the Layered clouds group themselves around, at one tick: the deck over the whole sky
 * (vanilla's rain) and where the storms are. Whoever draws the clouds hands it in: LiteLights from
 * its own sky (LiteLights' weather, or Almanac's storms through it), Almanac from its storms when it
 * draws the clouds itself; so both put their storms in the same places.
 *
 * <p>Everything here is in cloud space (the space that rides the wind), the same as the cells:
 * a storm's centre at the tick, less the wind's drift by then.
 */
public final class LayeredWeather {
    /**
     * Where the wind blows the clouds when no one says, in radians from +x toward +z: west, the way vanilla's clouds
     * drift.
     */
    static final double DEFAULT_DOWNWIND = Math.PI;

    /** A clear sky: no deck, no storm anywhere. */
    public static final LayeredWeather CLEAR = new LayeredWeather(0.0f, 0.0f, List.of(), DEFAULT_DOWNWIND);

    /** How far a storm's edge noise pushes its outline in and out, as a share of the distance from its middle. */
    private static final double EDGE_NOISE = 0.14;

    private final float overcast;
    private final float overcastStrength;
    private final List<Area> areas;
    private final double downwind;

    private LayeredWeather(float overcast, float overcastStrength, List<Area> areas, double downwind) {
        this.overcast = overcast;
        this.overcastStrength = overcastStrength;
        this.areas = areas;
        this.downwind = downwind;
    }

    /**
     * One storm's area at the tick, in cloud space: an ellipse (or, given lobes, the union of a few
     * ellipses shaped like it), solid inside {@code inner} of its size and fading out to {@code outer}.
     *
     * @param id       the storm's own number, for its ragged edge's noise
     * @param centreX  its middle in cloud space, x
     * @param centreZ  the same, z
     * @param angle    the direction of its long axis, in radians from +x toward +z
     * @param longAxis its long semi-axis, in blocks, at its size now
     * @param shortAxis its short semi-axis
     * @param inner    out to this part of its size the deck is whole (a weather mod's rain core)
     * @param outer    the deck fades out by this part of its size
     * @param amount   how much of it there is, 0..1
     * @param strength how dark and stormy, 0..1
     * @param thunder  whether it is a thunderstorm (tall dark bodies all the way up)
     * @param lobes    its outline as lobes in its own frame, where the ellipse is the unit circle; empty for the ellipse
     * @since 1.0.0
     */
    public record StormArea(long id, double centreX, double centreZ, double angle, double longAxis, double shortAxis,
                            double inner, double outer, float amount, float strength, boolean thunder, List<Lobe> lobes) {
        public StormArea {
            lobes = List.copyOf(lobes);
        }
    }

    /**
     * One lobe of a storm's outline: its centre {@code along} long semi-axes and {@code across}
     * short ones from the storm's middle, an ellipse shaped like the storm's, {@code radius} times it.
     *
     * @since 1.0.0
     */
    public record Lobe(double along, double across, double radius) {
    }

    /**
     * The weather of one tick.
     *
     * @param overcast         the deck over the whole sky, 0..1 (vanilla's rain closing in)
     * @param overcastStrength how dark that deck is, 0..1
     * @param storms           the storms' areas, in cloud space
     * @since 1.0.0
     */
    public static LayeredWeather of(float overcast, float overcastStrength, List<StormArea> storms) {
        List<Area> areas = new ArrayList<>(storms.size());
        for (StormArea storm : storms) {
            if (storm.amount() > 0.0f && storm.longAxis() > 0.0 && storm.shortAxis() > 0.0) {
                areas.add(Area.of(storm));
            }
        }
        return new LayeredWeather(overcast, overcastStrength, List.copyOf(areas), DEFAULT_DOWNWIND);
    }

    /**
     * The same weather with the wind blowing toward a direction in cloud space: the way the clouds drift. A mature
     * storm's anvil spreads and its towers lean that way. Without it the wind blows west, as vanilla's clouds drift; a
     * still wind (both 0) keeps the direction it had.
     *
     * @param towardX the wind's x, in any unit (a velocity will do)
     * @param towardZ the wind's z, in the same unit
     * @since 1.5.0
     */
    public LayeredWeather withWind(double towardX, double towardZ) {
        if (!Double.isFinite(towardX) || !Double.isFinite(towardZ) || towardX == 0.0 && towardZ == 0.0) {
            return this;
        }
        return new LayeredWeather(overcast, overcastStrength, areas, Math.atan2(towardZ, towardX));
    }

    /** Where the wind blows the clouds, in radians from +x toward +z. */
    double downwind() {
        return downwind;
    }

    /** The deck over the whole sky (vanilla's rain), 0..1. */
    public float overcast() {
        return overcast;
    }

    /** Whether any storm's area reaches into a rectangle of cloud space. */
    public boolean touches(double minX, double minZ, double maxX, double maxZ) {
        for (Area area : areas) {
            if (area.reaches(minX, minZ, maxX, maxZ)) {
                return true;
            }
        }
        return false;
    }

    /** The storms that reach into a rectangle, to sample many cells inside it without looking at the rest. */
    public LayeredWeather within(double minX, double minZ, double maxX, double maxZ) {
        List<Area> near = new ArrayList<>();
        for (Area area : areas) {
            if (area.reaches(minX, minZ, maxX, maxZ)) {
                near.add(area);
            }
        }
        return near.size() == areas.size() ? this : new LayeredWeather(overcast, overcastStrength, near, downwind);
    }

    /** The weather at a point of cloud space. */
    public void sample(double cloudX, double cloudZ, Sample into) {
        float deck = overcast;
        float storm = overcast * overcastStrength;
        float localDeck = 0.0f;
        float thunder = 0.0f;
        for (Area area : areas) {
            float value = area.value(cloudX, cloudZ);
            if (value <= 0.0f) {
                continue;
            }
            storm = Math.max(storm, value * area.strength);
            if (area.thunder) {
                thunder = Math.max(thunder, value);
            } else {
                localDeck = Math.max(localDeck, value);
            }
        }
        deck = Math.max(deck, localDeck);
        // A thunderstorm stands over a deck of its own.
        deck = Math.max(deck, thunder);
        into.deck = deck;
        into.storm = Math.min(1.0f, storm);
        into.thunder = thunder;
        // Clouds build up where a storm is, not under the plain overcast of a rainy day: the rain
        // cores (a weather mod's storms, or LiteLights' own cores in vanilla rain) lift them part
        // way, a thunderstorm all the way.
        into.lift = Math.max(0.5f * localDeck, thunder);
    }

    /** The weather at a point: how much deck, how dark, how much thunder, and how far it lifts the clouds there. */
    public static final class Sample {
        public float deck;
        public float storm;
        public float thunder;
        public float lift;
    }

    /** One storm's area at the tick, in cloud space. */
    private record Area(double centreX, double centreZ, double cos, double sin, double longAxis, double shortAxis, double inner,
                        double outer, float amount, float strength, boolean thunder, long seed, double[] lobes, double extent) {
        static Area of(StormArea storm) {
            double[] lobes = new double[storm.lobes().size() * 3];
            double extent = 1.0;
            for (int i = 0; i < storm.lobes().size(); i++) {
                Lobe lobe = storm.lobes().get(i);
                lobes[i * 3] = lobe.along();
                lobes[i * 3 + 1] = lobe.across();
                lobes[i * 3 + 2] = lobe.radius();
                extent = Math.max(extent, Math.hypot(lobe.along(), lobe.across()) + lobe.radius() * storm.outer());
            }
            return new Area(storm.centreX(), storm.centreZ(), StrictMath.cos(storm.angle()), StrictMath.sin(storm.angle()),
                storm.longAxis(), storm.shortAxis(), storm.inner(), storm.outer(), storm.amount(), storm.strength(),
                storm.thunder(), LayeredNoise.hash(storm.id(), 0x1A7E5L), lobes, lobes.length == 0 ? 1.0 : extent / storm.outer());
        }

        boolean reaches(double minX, double minZ, double maxX, double maxZ) {
            double reach = longAxis * outer * extent / (1.0 - EDGE_NOISE);
            double dx = Math.max(0.0, Math.max(minX - centreX, centreX - maxX));
            double dz = Math.max(0.0, Math.max(minZ - centreZ, centreZ - maxZ));
            return dx * dx + dz * dz < reach * reach;
        }

        float value(double x, double z) {
            double dx = x - centreX;
            double dz = z - centreZ;
            double along = dx * cos + dz * sin;
            double across = dz * cos - dx * sin;
            double a = along / longAxis;
            double b = across / shortAxis;
            double distance;
            if (lobes.length == 0) {
                distance = Math.sqrt(a * a + b * b);
            } else {
                // The nearest lobe's own distance: inside the outline where it is under 1.
                distance = Double.MAX_VALUE;
                for (int i = 0; i < lobes.length; i += 3) {
                    double u = a - lobes[i];
                    double v = b - lobes[i + 1];
                    distance = Math.min(distance, Math.sqrt(u * u + v * v) / lobes[i + 2]);
                }
            }
            if (distance >= outer / (1.0 - EDGE_NOISE)) {
                return 0.0f;
            }
            // The outline wanders in lobes that travel with the storm.
            double noiseSize = shortAxis * 0.35;
            double noise = LayeredNoise.fractal(seed, along / noiseSize, across / noiseSize, 2) * 2.0 - 1.0;
            double edged = distance * (1.0 + EDGE_NOISE * noise);
            if (edged >= outer) {
                return 0.0f;
            }
            if (edged <= inner) {
                return amount;
            }
            double t = (edged - inner) / (outer - inner);
            return (float) (amount * (1.0 - t * t * (3.0 - 2.0 * t)));
        }
    }
}
