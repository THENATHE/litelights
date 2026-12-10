package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The sky's census ({@link SkyCensus}) at the defaults, printed when asked for ({@code -Playeredclouds.probe=true}): in
 * fair weather, under an overcast and round a rain storm, over three squares of 6 km.
 */
class SkyCensusProbe {
    @Test
    void census() {
        assumeTrue(Boolean.getBoolean("layeredclouds.probe"));
        LayeredWeather overcast = LayeredWeather.of(0.5f, 0.5f, List.of());
        LayeredWeather rain = LayeredFieldTest.storm(0.0, 0.0, 2_000.0, false);
        print("clear, the defaults", SkyCensus.of(FairClouds.ONE_FOUR_DEFAULTS, LayeredWeather.CLEAR, 3, 6_144));
        print("overcast 0.5, the defaults", SkyCensus.of(FairClouds.ONE_FOUR_DEFAULTS, overcast, 3, 6_144));
        print("rain storm 2 km, the defaults", SkyCensus.of(FairClouds.ONE_FOUR_DEFAULTS, rain, 3, 6_144));
    }

    private static void print(String name, SkyCensus census) {
        System.out.println("== " + name);
        System.out.print(census);
    }
}
