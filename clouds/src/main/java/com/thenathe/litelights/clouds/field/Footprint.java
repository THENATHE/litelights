package com.thenathe.litelights.clouds.field;

/**
 * A formation's area at one tick, in world space: an ellipse whose edge is pushed in and out by
 * noise that travels with it, fading from 1 inside to 0 at the edge.
 */
final class Footprint {
    /** How far the noise moves the edge, as a share of the distance from the centre. */
    private static final double EDGE_NOISE = 0.25;
    /** Inside this share of the (noisy) radius the area is at full strength (chosen by eye from the field's pictures). */
    private static final double FULL_INSIDE = 0.5;
    /** The noise never brings the edge farther out than this many radii. */
    static final double FARTHEST_EDGE = 1.0 / (1.0 - EDGE_NOISE);

    /*
     * A storm's area (CloudFormation.Edge.STORM) is whole over its rain core and fades to nothing
     * past the storm's own edge. Its outline wanders in broad lobes and bays (noise 0.7 radii
     * across), mostly outward: the noise scales the distance by 1 - STORM_EDGE_OUT plus or minus
     * STORM_EDGE_NOISE, so the edge lies between about 1.05 and 2 radii, and the area is whole to
     * STORM_WHOLE_PAST past the rain core, so the core stays under whole cloud.
     */
    private static final double STORM_EDGE_NOISE = 0.255;
    private static final double STORM_EDGE_OUT = 0.185;
    private static final double STORM_WHOLE_PAST = 0.08;
    /** How much a storm's edge noise is stretched before it is clamped to -1..1 (the fractal seldom reaches past half of that). */
    private static final double STORM_EDGE_STRETCH = 2.0;
    private static final double STORM_FADES_OUT_BY = 1.12;

    /*
     * A storm with a lobed outline (Almanac's Storm.lobes): the outline gives the broad lobes and
     * bays, so the noise only roughens it, finer (LOBED_NOISE_SIZE radii across) and both ways by
     * LOBED_EDGE_NOISE. Distances are then in the outline's own measure, 1 on a lobe's edge; Almanac
     * keeps the rain core inside 0.8 of it, so the area is whole to LOBED_WHOLE_INSIDE, past what the
     * noise can bring a point of the rain core to, and gone by STORM_FADES_OUT_BY.
     */
    private static final double LOBED_EDGE_NOISE = 0.15;
    private static final double LOBED_NOISE_SIZE = 0.35;
    private static final double LOBED_WHOLE_INSIDE = 0.8 * (1.0 + LOBED_EDGE_NOISE);

    private final boolean everywhere;
    private final double centreX;
    private final double centreZ;
    private final double cos;
    private final double sin;
    private final double longAxis;
    private final double shortAxis;
    private final double noiseSize;
    private final long seed;
    /** Full strength inside this distance, nothing past {@code fadedBy}, in radii; the noise moves the edge by {@code edgeNoise}. */
    private final double fullInside;
    private final double fadedBy;
    private final double edgeNoise;
    private final double edgeOut;
    private final double farthest;
    /** The lobes' centres and radii in the storm's unit-circle frame, or empty arrays for the plain ellipse. */
    private final double[] lobeAlong;
    private final double[] lobeAcross;
    private final double[] lobeRadius;

    /**
     * @param scale grows or shrinks the ellipse about its centre (its life, or an anvil's spread)
     */
    Footprint(CloudFormation formation, double centreX, double centreZ, double scale, long seed) {
        this.everywhere = formation.everywhere();
        this.centreX = centreX;
        this.centreZ = centreZ;
        this.cos = StrictMath.cos(formation.angle());
        this.sin = StrictMath.sin(formation.angle());
        double stretchRoot = Math.sqrt(formation.stretch());
        double radius = everywhere ? 1.0 : Math.max(1.0, formation.radius() * scale);
        this.longAxis = radius * stretchRoot;
        this.shortAxis = radius / stretchRoot;
        this.seed = seed;
        boolean storm = formation.edge() == CloudFormation.Edge.STORM;
        boolean lobed = storm && !formation.outline().isEmpty();
        int lobes = lobed ? formation.outline().size() : 0;
        this.lobeAlong = new double[lobes];
        this.lobeAcross = new double[lobes];
        this.lobeRadius = new double[lobes];
        double outlineReach = 1.0;
        for (int i = 0; i < lobes; i++) {
            StormLobe lobe = formation.outline().get(i);
            lobeAlong[i] = lobe.along();
            lobeAcross[i] = lobe.across();
            lobeRadius[i] = lobe.radius();
            outlineReach = Math.max(outlineReach, lobe.reach());
        }
        if (lobed) {
            this.noiseSize = radius * LOBED_NOISE_SIZE;
            this.fullInside = LOBED_WHOLE_INSIDE;
            this.fadedBy = STORM_FADES_OUT_BY;
            this.edgeNoise = LOBED_EDGE_NOISE;
            this.edgeOut = 0.0;
            // In the ellipse's measure: the farthest lobe, and the noise pushing its edge out.
            this.farthest = outlineReach * fadedBy / (1.0 - edgeNoise);
        } else {
            this.noiseSize = radius * (storm ? 0.7 : 0.4);
            this.fullInside = storm ? Math.min(formation.rainCoreShare() + STORM_WHOLE_PAST, STORM_FADES_OUT_BY - 0.05) : FULL_INSIDE;
            this.fadedBy = storm ? STORM_FADES_OUT_BY : 1.0;
            this.edgeNoise = storm ? STORM_EDGE_NOISE : EDGE_NOISE;
            this.edgeOut = storm ? STORM_EDGE_OUT : 0.0;
            this.farthest = fadedBy / (1.0 - edgeNoise - edgeOut);
        }
    }

    boolean everywhere() {
        return everywhere;
    }

    double centreX() {
        return centreX;
    }

    double centreZ() {
        return centreZ;
    }

    /** The ellipse's short semi-axis, in blocks: how far its edge is from the centre at the nearest. */
    double shortAxis() {
        return everywhere ? Double.POSITIVE_INFINITY : shortAxis;
    }

    /** No point farther than this from the centre is inside, in blocks. */
    double reach() {
        return everywhere ? Double.POSITIVE_INFINITY : longAxis * farthest;
    }

    /** The area's strength at a world position, 0..1. */
    double value(double worldX, double worldZ) {
        if (everywhere) {
            return 1.0;
        }
        double dx = worldX - centreX;
        double dz = worldZ - centreZ;
        double along = dx * cos + dz * sin;
        double across = dz * cos - dx * sin;
        double distance = ellipseDistance(along, across);
        if (distance >= farthest) {
            return 0.0;
        }
        if (lobeRadius.length > 0) {
            return lobedValue(along, across);
        }
        // The noise is read relative to the centre, so the ragged outline moves with the area.
        double noise = CloudNoise.fractal(seed, along / noiseSize, across / noiseSize, edgeOut > 0.0 ? 3 : 2, 0.0);
        if (edgeOut > 0.0) {
            // A storm's noise stretched to its whole range, so its outline has real bays and bulges.
            noise = Math.clamp(noise * STORM_EDGE_STRETCH, -1.0, 1.0);
        }
        double edged = distance * (1.0 - edgeOut + edgeNoise * noise);
        return 1.0 - FieldMath.smoothstep(fullInside, fadedBy, edged);
    }

    /** A lobed storm's strength: the nearest lobe's distance in its radii, roughened by the noise. */
    private double lobedValue(double along, double across) {
        double a = along / longAxis;
        double b = across / shortAxis;
        double nearest = Double.POSITIVE_INFINITY;
        for (int i = 0; i < lobeRadius.length; i++) {
            double fromLobeX = a - lobeAlong[i];
            double fromLobeZ = b - lobeAcross[i];
            nearest = Math.min(nearest, Math.sqrt(fromLobeX * fromLobeX + fromLobeZ * fromLobeZ) / lobeRadius[i]);
        }
        double noise = Math.clamp(CloudNoise.fractal(seed, along / noiseSize, across / noiseSize, 3, 0.0) * STORM_EDGE_STRETCH, -1.0, 1.0);
        double edged = nearest * (1.0 + edgeNoise * noise);
        return 1.0 - FieldMath.smoothstep(fullInside, fadedBy, edged);
    }

    /** The distance from the centre in radii of the plain ellipse: 1 on its edge. */
    double distance(double worldX, double worldZ) {
        if (everywhere) {
            return 0.0;
        }
        double dx = worldX - centreX;
        double dz = worldZ - centreZ;
        return ellipseDistance(dx * cos + dz * sin, dz * cos - dx * sin);
    }

    /**
     * The distance in radii from a point {@code shift} radii out along the long axis, where a
     * storm's highest part stands, so it builds off its middle rather than round it.
     */
    double fromPeak(double worldX, double worldZ, double shift) {
        double dx = worldX - centreX;
        double dz = worldZ - centreZ;
        return ellipseDistance(dx * cos + dz * sin - shift * longAxis, dz * cos - dx * sin);
    }

    /** Noise that travels with the area, about -1..1, of features {@code size} short radii across. */
    double noiseInArea(double worldX, double worldZ, double size, int octaves, long noiseSeed) {
        double dx = worldX - centreX;
        double dz = worldZ - centreZ;
        double scale = shortAxis * size;
        return CloudNoise.fractal(noiseSeed, (dx * cos + dz * sin) / scale, (dz * cos - dx * sin) / scale, octaves, 0.0);
    }

    private double ellipseDistance(double along, double across) {
        double a = along / longAxis;
        double b = across / shortAxis;
        return Math.sqrt(a * a + b * b);
    }
}
