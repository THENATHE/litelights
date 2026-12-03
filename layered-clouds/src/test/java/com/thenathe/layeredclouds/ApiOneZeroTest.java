package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.ForkJoinPool;
import org.junit.jupiter.api.Test;

/**
 * Every call of the 1.0.0 API, as LiteLights and Almanac make them. Fabric Loader keeps only the newest copy of the
 * library when both mods bring one, so an older mod may run on a newer library: within 1.x the API only gains, and
 * this test, which must keep compiling and passing unchanged, is the check. A change that breaks it is a 2.0 with a
 * new mod id.
 */
class ApiOneZeroTest {
    @Test
    void theOneZeroCallsStillWork() {
        LayeredWeather weather = LayeredWeather.of(0.3f, 0.5f, List.of(new LayeredWeather.StormArea(1L, 0.0, 0.0, 0.2, 900.0, 600.0,
            0.8, 1.12, 1.0f, 0.7f, true, List.of(new LayeredWeather.Lobe(0.0, 0.0, 1.1), new LayeredWeather.Lobe(0.9, 0.1, 0.5)))));
        assertTrue(weather.touches(-100.0, -100.0, 100.0, 100.0));
        LayeredWeather.Sample sample = new LayeredWeather.Sample();
        weather.sample(0.0, 0.0, sample);
        assertTrue(sample.deck > 0.0f && sample.thunder > 0.0f && sample.storm > 0.0f && sample.lift > 0.0f);
        assertEquals(0.3f, weather.overcast());
        weather.within(-10.0, -10.0, 10.0, 10.0);
        LayeredWeather.CLEAR.overcast();

        LayeredBuilder builder = new LayeredBuilder(ForkJoinPool.commonPool());
        LayeredBuild build = builder.build(new LayeredBuilder.Request(LayeredField.skySeed(42L), 2, weather, 0.0, 0.0, 600.0, 1, true,
            true));
        assertTrue(build.faceCount() > 0);
        int[] faces = build.faces();
        int place = faces[0];
        int description = faces[1];
        LayeredFaces.x(place);
        LayeredFaces.z(place);
        LayeredFaces.depth(place);
        LayeredFaces.step(description);
        LayeredFaces.side(description);
        LayeredFaces.shift(description);
        LayeredFaces.run(description);
        LayeredFaces.grid(description);
        LayeredFaces.change(description);
        LayeredFaces.shade(description);
        LayeredFaces.storm(description);
        build.originX();
        build.originZ();
        build.chunks();
        build.shadow();
        assertEquals(LayeredFaces.WORDS * Integer.BYTES, LayeredFaces.BYTES);
        LayeredLevels.grid(0).cell();
        LayeredLevels.topSteps(4);
        LayeredLevels.stormTopSteps(4);
        assertEquals(4, LayeredLevels.MOST_LEVELS);
        assertEquals(4, LayeredLevels.STEP);
        assertTrue(LayeredLevels.GRIDS.size() == 4);
        assertTrue(SharedCloudSettings.owner() == null || SharedCloudSettings.owner() != null);
    }
}
