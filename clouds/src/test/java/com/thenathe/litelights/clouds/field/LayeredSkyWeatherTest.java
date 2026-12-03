package com.thenathe.litelights.clouds.field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.layeredclouds.LayeredWeather;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * LiteLights' sky handed to the Layered clouds (the library's own tests cover the clouds): vanilla's rain closes the
 * deck over the whole sky with the rain, and a storm formation becomes a deck where it is, with thunder over it.
 */
class LayeredSkyWeatherTest {
    private static final long SEED = 1234L;
    private static final double TICK = 30_000.0;

    @Test
    void vanillaRainClosesTheDeckOverTheWholeSky() {
        LayeredWeather dry = weatherOf(VanillaWeatherSky.sky(SEED, 192.0f, TICK, 0.0f, 0.0f, 0.0, 0.0, 4_096.0));
        LayeredWeather half = weatherOf(VanillaWeatherSky.sky(SEED, 192.0f, TICK, 0.5f, 0.0f, 0.0, 0.0, 4_096.0));
        LayeredWeather wet = weatherOf(VanillaWeatherSky.sky(SEED, 192.0f, TICK, 1.0f, 0.0f, 0.0, 0.0, 4_096.0));
        assertTrue(dry.overcast() < half.overcast() && half.overcast() < wet.overcast(),
            dry.overcast() + " " + half.overcast() + " " + wet.overcast());
        assertTrue(wet.overcast() > 0.9f, "full rain's overcast " + wet.overcast());
    }

    @Test
    void aStormFormationIsADeckWithThunderOverIt() {
        float base = 192.0f;
        List<CloudFormation> formations = List.of(
            new CloudFormation(77L, CloudType.NIMBOSTRATUS, 0.0, 0.0, 0.0, 0.0, TICK - 20_000.0, 40_000.0, 0.2f, 0.2f, 1_200.0,
                1.3f, 0.4f, 0.97f, base + 30.0f, base + 900.0f, 1.0f, 0.8f, Precipitation.BY_BIOME, 0.8f, 0.8f, 1.0f,
                CloudFormation.Edge.STORM),
            new CloudFormation(78L, CloudType.CUMULONIMBUS, 0.0, 0.0, 0.0, 0.0, TICK - 20_000.0, 40_000.0, 0.2f, 0.2f, 1_020.0,
                1.3f, 0.4f, 0.6f, base + 6.0f, base + 1_400.0f, 1.0f, 0.9f, Precipitation.BY_BIOME, 1.0f, 0.6f, 1.0f,
                CloudFormation.Edge.STORM));
        LayeredWeather weather = LayeredSkyWeather.of(new CloudSky(SEED, base, CloudWind.CALM, formations), TICK, 0.0, 0.0);
        LayeredWeather.Sample sample = new LayeredWeather.Sample();
        weather.sample(0.0, 0.0, sample);
        assertEquals(1.0f, sample.deck);
        assertEquals(1.0f, sample.thunder);
        weather.sample(8_000.0, 0.0, sample);
        assertEquals(0.0f, sample.deck);
    }

    private static LayeredWeather weatherOf(CloudSky sky) {
        return LayeredSkyWeather.of(sky, TICK, sky.wind().driftX(TICK), sky.wind().driftZ(TICK));
    }
}
