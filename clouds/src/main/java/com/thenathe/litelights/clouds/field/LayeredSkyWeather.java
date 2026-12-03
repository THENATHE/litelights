package com.thenathe.litelights.clouds.field;

import com.thenathe.layeredclouds.LayeredWeather;
import java.util.ArrayList;
import java.util.List;

/**
 * LiteLights' sky as the Layered clouds' weather (Layered Clouds' {@link LayeredWeather}, shared with Almanac): the
 * overcast of vanilla's rain and each storm formation's area at a tick, in cloud space. Read from the same sky the
 * Dynamic clouds are built from ({@link CloudSky}, from LiteLights' own weather or from Almanac's storms), so both
 * modes put their storms in the same places; only the storm formations are used, the fair-weather formations' shapes
 * are the Dynamic clouds' own business.
 */
public final class LayeredSkyWeather {
    private LayeredSkyWeather() {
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
