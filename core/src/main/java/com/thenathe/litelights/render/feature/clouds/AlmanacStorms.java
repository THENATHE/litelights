package com.thenathe.litelights.render.feature.clouds;

import com.thenathe.almanac.api.AlmanacApi;
import com.thenathe.almanac.api.Storm;
import com.thenathe.almanac.api.Wind;
import com.thenathe.litelights.clouds.field.IntegratedWind;
import com.thenathe.litelights.clouds.field.RegionalStorm;
import com.thenathe.litelights.clouds.field.StormLobe;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jspecify.annotations.Nullable;

/**
 * Almanac's regional weather for the Dynamic clouds, through its public API (0.4.0's
 * {@code regionalWeather}, {@code stormsNear}, {@code weatherTick} and {@code prevailingWind};
 * Almanac's docs/INTEGRATION.md, "Added in 0.4.0"). Reached only through {@link DynamicClouds#regionalWeather},
 * once LiteLights takes its climate from an Almanac new enough for this (AlmanacVersions.MINIMUM),
 * so nothing here loads without one. On a client every call is safe from any thread.
 */
final class AlmanacStorms {
    /**
     * {@code Storm.growth()}, each storm's own share of its life spent growing (Almanac 1.2.0 on),
     * or null with an Almanac before it, which LiteLights is built against.
     */
    private static final @Nullable MethodHandle GROWTH = findGrowth();
    /**
     * {@code Storm.lobes()} and {@code Storm.Lobe}'s accessors (Almanac 1.2.0 on), each storm's
     * cloud outline as a few lobes, or null with an Almanac before it.
     */
    private static final @Nullable LobeHandles LOBES = findLobes();
    /** At most this many storms' lobes are kept; they never change for a storm, so each is asked once. */
    private static final int LOBES_KEPT = 256;
    private static final Map<Long, List<StormLobe>> lobesById = new LinkedHashMap<>(LOBES_KEPT, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, List<StormLobe>> eldest) {
            return size() > LOBES_KEPT;
        }
    };

    private record LobeHandles(MethodHandle lobes, MethodHandle along, MethodHandle across, MethodHandle radius) {
    }

    private AlmanacStorms() {
    }

    /** Whether Almanac's storms decide the weather in the level now (false before the server's weather has arrived). */
    static boolean regional(ClientLevel level) {
        return AlmanacApi.regionalWeather(level);
    }

    /** The weather tick now: the game time less any time the weather stood still. */
    static double weatherTick(ClientLevel level, float partialTicks) {
        return AlmanacApi.weatherTick(level, partialTicks).orElse(level.getGameTime() + (double) partialTicks);
    }

    /** Every storm whose cloud comes within {@code radius} of a place now, as plain numbers. */
    static List<RegionalStorm> near(ClientLevel level, double x, double z, double radius) {
        List<Storm> storms = AlmanacApi.stormsNear(level, x, z, radius);
        List<RegionalStorm> near = new ArrayList<>(storms.size());
        for (Storm storm : storms) {
            near.add(of(storm));
        }
        return near;
    }

    /** One of Almanac's storms as the clouds take it, drawn whole. */
    static RegionalStorm of(Storm storm) {
        return new RegionalStorm(storm.id(), storm.birthX(), storm.birthZ(), storm.birthTick(), storm.lifeTicks(), storm.velocityX(),
            storm.velocityZ(), storm.radius(), storm.stretch(), storm.angle(), storm.strength(), storm.thunder(), storm.cloudTop(),
            growShare(storm), Storm.RAIN_CORE, 1.0f, lobes(storm));
    }

    /**
     * The share of this storm's life it spends growing (and again shrinking): its own {@code growth}
     * where Almanac gives one, each storm its own since Almanac 1.2.0 (0.36, 0.42 in winter, 0.29 for
     * storms born on older storm maths); otherwise worked out from the storm's size early in its life,
     * so Almanac's share is followed either way rather than compiled in.
     */
    static double growShare(Storm storm) {
        MethodHandle growth = GROWTH;
        if (growth != null) {
            try {
                return Math.clamp((double) growth.invoke(storm), 0.0, 0.5);
            } catch (RuntimeException | Error unexpected) {
                throw unexpected;
            } catch (Throwable unexpected) {
                throw new IllegalStateException("Almanac's Storm.growth failed", unexpected);
            }
        }
        double early = 0.01;
        double size = storm.size(storm.birthTick() + storm.lifeTicks() * early);
        return size > 0.0 ? Math.clamp(early / size, early, 0.5) : 0.29;
    }

    /** The storm's cloud outline as lobes, or none with an Almanac that has no {@code Storm.lobes}. */
    static List<StormLobe> lobes(Storm storm) {
        LobeHandles handles = LOBES;
        if (handles == null) {
            return List.of();
        }
        synchronized (lobesById) {
            List<StormLobe> known = lobesById.get(storm.id());
            if (known != null) {
                return known;
            }
        }
        List<StormLobe> lobes = new ArrayList<>();
        try {
            for (Object lobe : (List<?>) handles.lobes().invoke(storm)) {
                lobes.add(new StormLobe((double) handles.along().invoke(lobe), (double) handles.across().invoke(lobe),
                    (double) handles.radius().invoke(lobe)));
            }
        } catch (RuntimeException | Error unexpected) {
            throw unexpected;
        } catch (Throwable unexpected) {
            throw new IllegalStateException("Almanac's Storm.lobes failed", unexpected);
        }
        List<StormLobe> kept = List.copyOf(lobes);
        synchronized (lobesById) {
            lobesById.put(storm.id(), kept);
        }
        return kept;
    }

    private static @Nullable LobeHandles findLobes() {
        try {
            MethodHandles.Lookup lookup = MethodHandles.publicLookup();
            Class<?> lobe = Class.forName("com.thenathe.almanac.api.Storm$Lobe", false, Storm.class.getClassLoader());
            return new LobeHandles(lookup.findVirtual(Storm.class, "lobes", MethodType.methodType(List.class)),
                lookup.findVirtual(lobe, "along", MethodType.methodType(double.class)),
                lookup.findVirtual(lobe, "across", MethodType.methodType(double.class)),
                lookup.findVirtual(lobe, "radius", MethodType.methodType(double.class)));
        } catch (ReflectiveOperationException | LinkageError absent) {
            return null;
        }
    }

    private static @Nullable MethodHandle findGrowth() {
        try {
            return MethodHandles.publicLookup().findVirtual(Storm.class, "growth", MethodType.methodType(double.class));
        } catch (ReflectiveOperationException | LinkageError absent) {
            return null;
        }
    }

    /**
     * Almanac's prevailing wind at cloud height for a level, summed into a drift (Almanac gives its
     * velocity at any weather tick; the clouds need how far it has carried them).
     */
    static IntegratedWind wind(ClientLevel level) {
        return new IntegratedWind((tick, out) -> {
            Optional<Wind> wind = AlmanacApi.prevailingWind(level, tick);
            out[0] = wind.map(Wind::velocityX).orElse(0.0);
            out[1] = wind.map(Wind::velocityZ).orElse(0.0);
        });
    }
}
