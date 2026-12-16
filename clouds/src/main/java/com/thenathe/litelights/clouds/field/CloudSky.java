package com.thenathe.litelights.clouds.field;

import java.util.List;

/**
 * Everything the cloud field is made from: the input both sources fill (docs/CLOUDS-FIELD.md,
 * "The input"). Plain data, immutable, safe to hand to worker threads.
 *
 * @param seed        seeds the single clouds' shapes and lumps; the same for every player on a world
 *                    if they are to see the same sky
 * @param baseHeight  the sky's base height in world y, vanilla's cloud height in this dimension: the
 *                    floor, which no cloud's base goes below in any weather
 * @param wind        the wind at cloud height: how far it has carried the clouds by any tick
 * @param formations  the formations alive near the camera, in any order
 * @param clearing    a weather mod's storms, round which the Dynamic clouds' field (test code since
 *                    1.3.7) cleared LiteLights' own fair-weather heaped clouds; empty for LiteLights' own sky
 */
public record CloudSky(long seed, float baseHeight, CloudDrift wind, List<CloudFormation> formations, List<RegionalStorm> clearing) {
    public CloudSky {
        formations = List.copyOf(formations);
        clearing = List.copyOf(clearing);
    }

    /** A sky whose fair weather no storm clears. */
    public CloudSky(long seed, float baseHeight, CloudDrift wind, List<CloudFormation> formations) {
        this(seed, baseHeight, wind, formations, List.of());
    }

    /** A sky without clouds. */
    public static CloudSky clear(long seed, float baseHeight) {
        return new CloudSky(seed, baseHeight, CloudWind.CALM, List.of());
    }
}
