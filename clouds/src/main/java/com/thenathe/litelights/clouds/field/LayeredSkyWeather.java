package com.thenathe.litelights.clouds.field;

import com.thenathe.layeredclouds.LayeredWeather;
import java.util.ArrayList;
import java.util.List;

/**
 * LiteLights' sky as the Layered clouds' weather (Layered Clouds' {@link LayeredWeather}, shared with Almanac): the
 * overcast of vanilla's rain and each storm formation's area at a tick, in cloud space, and the wind the clouds drift
 * on. Read from LiteLights' sky ({@link CloudSky}, from LiteLights' own weather or from Almanac's storms); only the
 * storm formations are used (the Dynamic clouds, retired in 1.3.0, drew the fair-weather formations too).
 */
public final class LayeredSkyWeather {
    /** The wind's heading is taken from the drift over this many ticks before the build's: a second, short against its turning. */
    static final double WIND_TICKS = 20.0;

    private LayeredSkyWeather() {
    }

    /**
     * The storms of a sky at a tick, with the wind the clouds drift on then, so a storm's towers lean and its anvil
     * reaches the way the clouds go (Layered Clouds 1.5.0). A still wind leaves the library's own, west.
     */
    public static LayeredWeather of(CloudSky sky, double tick, CloudDrift drift) {
        double driftX = drift.driftX(tick);
        double driftZ = drift.driftZ(tick);
        double[] wind = wind(drift, tick);
        return of(sky, tick, driftX, driftZ).withWind(wind[0], wind[1]);
    }

    /** Where the wind carried the clouds over the second before a tick, x then z, in blocks. */
    static double[] wind(CloudDrift drift, double tick) {
        return new double[] {drift.driftX(tick) - drift.driftX(tick - WIND_TICKS), drift.driftZ(tick) - drift.driftZ(tick - WIND_TICKS)};
    }

    /**
     * The storms of a sky at a tick.
     *
     * @param driftX how far the wind has carried cloud space by the tick, x
     * @param driftZ the same, z
     */
    public static LayeredWeather of(CloudSky sky, double tick, double driftX, double driftZ) {
        float overcast = 0.0f;
        float overcastStrength = 0.0f;
        List<LayeredWeather.StormArea> storms = new ArrayList<>();
        for (CloudFormation formation : sky.formations()) {
            boolean deck = formation.type() == CloudType.NIMBOSTRATUS;
            boolean thunder = formation.type() == CloudType.CUMULONIMBUS;
            if (!deck && !thunder || !formation.aliveAt(tick) || formation.presence() <= 0.0f) {
                continue;
            }
            if (formation.everywhere()) {
                float amount = formation.presence() * formation.lifeAt(tick) * formation.coverage();
                if (amount > overcast) {
                    overcast = amount;
                    overcastStrength = formation.strength();
                }
                continue;
            }
            LayeredWeather.StormArea area = area(formation, tick, driftX, driftZ, thunder);
            if (area != null) {
                storms.add(area);
            }
        }
        return LayeredWeather.of(overcast, overcastStrength, storms);
    }

    /** One storm formation's ellipse at the tick, in cloud space, or null while it has none. */
    private static LayeredWeather.StormArea area(CloudFormation formation, double tick, double driftX, double driftZ,
                                                 boolean thunder) {
        float life = formation.lifeAt(tick);
        boolean storm = formation.edge() == CloudFormation.Edge.STORM;
        // A weather mod's storm is exactly its size (from nothing); LiteLights' own formations grow from half theirs.
        double scale = storm ? life : 0.5 + 0.5 * life;
        float amount = storm ? formation.presence() : formation.presence() * life;
        if (scale <= 0.0 || amount <= 0.0f) {
            return null;
        }
        double radius = formation.radius() * scale;
        double stretchRoot = Math.sqrt(formation.stretch());
        double inner = storm ? Math.min(formation.rainCoreShare(), 1.0) : 0.5;
        double outer = storm ? 1.12 : 1.0;
        return new LayeredWeather.StormArea(formation.id(), formation.centreXAt(tick) - driftX, formation.centreZAt(tick) - driftZ,
            formation.angle(), radius * stretchRoot, radius / stretchRoot, inner, outer, amount, formation.strength(), thunder,
            List.of());
    }
}
