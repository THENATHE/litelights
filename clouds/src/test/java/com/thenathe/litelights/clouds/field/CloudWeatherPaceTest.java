package com.thenathe.litelights.clouds.field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The weather's pace (user, 2026-11-25): the clouds close in 30 to 40 seconds, the rain shown waits
 * for them and eases in and out, and where the weather can be seen coming the clouds start early.
 * Since 1.3.3 that is Almanac's pace ({@link CloudWeather.Pace#SKY}); without Almanac the sky follows
 * vanilla's own rain quickly ({@link CloudWeather.Pace#QUICK}).
 */
class CloudWeatherPaceTest {
    /** Vanilla's own rain ramp: 0.01 a tick. */
    private static float vanillaRamp(int tick, int start) {
        return Math.clamp((tick - start) * 0.01f, 0.0f, 1.0f);
    }

    @Test
    void withNoForecastTheFirstDropsFallUnderADarkeningSky() {
        CloudWeather weather = new CloudWeather();
        weather.tick(0.0f, 0.0f);
        int firstDrop = -1;
        int fullRain = -1;
        for (int tick = 1; tick <= 1_200; tick++) {
            weather.tick(vanillaRamp(tick, 0), 0.0f);
            if (firstDrop < 0 && weather.shownRain(1.0f) > 0.0f) {
                firstDrop = tick;
                assertTrue(weather.rain() >= CloudWeather.RAIN_FROM, "the deck is under way when the first drops fall");
            }
            if (fullRain < 0 && weather.shownRain(1.0f) >= 0.99f) {
                fullRain = tick;
            }
        }
        System.out.println("weather pace, no forecast: first drops at " + firstDrop + " ticks, full rain at " + fullRain);
        assertTrue(firstDrop >= 200 && firstDrop <= 400, "first drops after " + firstDrop + " ticks");
        assertTrue(fullRain <= 1_000, "full rain only after " + fullRain + " ticks");
    }

    @Test
    void aForecastClosesTheDeckBeforeTheRainStarts() {
        CloudWeather weather = new CloudWeather();
        weather.tick(0.0f, 0.0f);
        int rainStarts = 1_000;
        for (int tick = 1; tick < rainStarts; tick++) {
            float due = CloudWeather.dueness(rainStarts - tick, CloudWeather.RAIN_LEAD_TICKS);
            weather.tick(0.0f, 0.0f, due, 0.0f);
            assertEquals(0.0f, weather.shownRain(1.0f), "no rain is shown before the server's");
        }
        assertTrue(weather.rain() >= 0.9f, "the deck is closed as the rain begins: " + weather.rain());
        int fullRain = -1;
        for (int tick = rainStarts; tick < rainStarts + 600; tick++) {
            weather.tick(vanillaRamp(tick, rainStarts), 0.0f, 1.0f, 0.0f);
            if (fullRain < 0 && weather.shownRain(1.0f) >= 0.99f) {
                fullRain = tick - rainStarts;
            }
        }
        System.out.println("weather pace, forecast: deck closed when the rain began, full rain " + fullRain + " ticks after");
        assertTrue(fullRain >= 0 && fullRain <= 250, "with the clouds ready the rain eases in within seconds: " + fullRain);
    }

    @Test
    void theRainFadesOutWhileTheCloudsLinger() {
        CloudWeather weather = new CloudWeather();
        weather.tick(1.0f, 0.0f);
        int dry = -1;
        for (int tick = 1; tick <= 2_000; tick++) {
            weather.tick(1.0f - vanillaRamp(tick, 0), 0.0f);
            if (dry < 0 && weather.shownRain(1.0f) == 0.0f) {
                dry = tick;
                assertTrue(weather.rain() > 0.7f, "the deck is still there when the last drops fall");
            }
        }
        assertTrue(dry > 100 && dry <= 400, "the rain eased out over " + dry + " ticks");
    }

    @Test
    void thunderNeedsItsTowersAndNeverOutrunsTheRain() {
        CloudWeather weather = new CloudWeather();
        weather.tick(1.0f, 0.0f);
        int firstThunder = -1;
        for (int tick = 1; tick <= 4_000; tick++) {
            weather.tick(1.0f, vanillaRamp(tick, 0), 0.0f, 0.0f);
            assertTrue(weather.shownThunder(1.0f) <= weather.shownRain(1.0f) + 1.0e-6f);
            if (firstThunder < 0 && weather.shownThunder(1.0f) > 0.0f) {
                firstThunder = tick;
                assertTrue(weather.thunder() >= CloudWeather.THUNDER_FROM, "the towers are building when the thunder shows");
            }
        }
        assertTrue(firstThunder > 0 && firstThunder <= 800, "thunder first showed at " + firstThunder);
    }

    @Test
    void partialTicksBlendTheShownLevels() {
        CloudWeather weather = new CloudWeather();
        weather.tick(1.0f, 0.0f);
        weather.tick(0.0f, 0.0f);
        float before = weather.shownRain(0.0f);
        float after = weather.shownRain(1.0f);
        assertTrue(after < before);
        assertEquals((before + after) * 0.5f, weather.shownRain(0.5f), 1.0e-6f);
    }

    @Test
    void theWorldsRainRisesAtThePaceOfTheRainShown() {
        CloudWeather weather = new CloudWeather();
        weather.tick(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        for (int tick = 1; tick <= 1_200; tick++) {
            float rain = vanillaRamp(tick, 0);
            // A desert out of season: the player's share is the whole level, so the two must match.
            weather.tick(rain, 0.0f, rain, 0.0f, 0.0f, 0.0f);
            assertEquals(weather.shownRain(1.0f), weather.shownWorldRain(1.0f), 1.0e-6f, "tick " + tick);
            if (weather.shownRain(1.0f) == 0.0f) {
                assertEquals(0.0f, weather.shownWorldRain(1.0f), "no world rain before the first drops, tick " + tick);
            }
        }
        assertEquals(1.0f, weather.shownWorldRain(1.0f), 1.0e-6f);
    }

    @Test
    void theWorldsRainAndThunderFallWithTheRainShown() {
        CloudWeather weather = new CloudWeather();
        weather.tick(1.0f, 1.0f, 1.0f, 1.0f, 0.0f, 0.0f);
        int worldDry = -1;
        for (int tick = 1; tick <= 2_000; tick++) {
            float rain = 1.0f - vanillaRamp(tick, 0);
            weather.tick(rain, rain, rain, rain, 0.0f, 0.0f);
            assertTrue(weather.shownWorldThunder(1.0f) <= weather.shownWorldRain(1.0f) + 1.0e-6f);
            if (worldDry < 0 && weather.shownWorldRain(1.0f) == 0.0f) {
                worldDry = tick;
            }
        }
        assertTrue(worldDry > 100 && worldDry <= 400, "the world's rain eased out over " + worldDry + " ticks, not vanilla's 100");
    }

    @Test
    void theWorldsThunderWaitsForItsTowers() {
        CloudWeather weather = new CloudWeather();
        weather.tick(1.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f);
        for (int tick = 1; tick <= 4_000; tick++) {
            float thunder = vanillaRamp(tick, 0);
            weather.tick(1.0f, thunder, 1.0f, thunder, 0.0f, 0.0f);
            assertEquals(weather.shownThunder(1.0f), weather.shownWorldThunder(1.0f), 1.0e-6f, "tick " + tick);
            if (weather.thunder() < CloudWeather.THUNDER_FROM) {
                assertEquals(0.0f, weather.shownWorldThunder(1.0f), "no haboob before the towers, tick " + tick);
            }
        }
    }

    @Test
    void withoutASeasonsModTheWorldsLevelsAreThePlayers() {
        CloudWeather shared = new CloudWeather();
        CloudWeather plain = new CloudWeather();
        shared.tick(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        plain.tick(0.0f, 0.0f, 0.0f, 0.0f);
        for (int tick = 1; tick <= 3_000; tick++) {
            float rain = tick < 1_500 ? vanillaRamp(tick, 0) : 1.0f - vanillaRamp(tick, 1_500);
            float thunder = rain * vanillaRamp(tick, 200);
            float due = CloudWeather.dueness(Math.max(0, 300 - tick), CloudWeather.RAIN_LEAD_TICKS);
            plain.tick(rain, thunder, due, 0.0f);
            assertEquals(plain.shownRain(1.0f), plain.shownWorldRain(1.0f), "tick " + tick);
            assertEquals(plain.shownThunder(1.0f), plain.shownWorldThunder(1.0f), "tick " + tick);
            shared.tick(rain, thunder, rain, thunder, due, 0.0f);
            assertEquals(plain.shownRain(1.0f), shared.shownRain(1.0f), "tick " + tick);
            assertEquals(plain.rain(), shared.rain(), "tick " + tick);
        }
    }

    @Test
    void whereThePlayersShareIsNothingTheWorldsRainStillComesAtThePace() {
        CloudWeather weather = new CloudWeather();
        weather.tick(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
        int worldFirst = -1;
        for (int tick = 1; tick <= 1_200; tick++) {
            // The rain event doesn't reach the player's climate: their share stays 0, the world's rains.
            weather.tick(0.0f, 0.0f, vanillaRamp(tick, 0), 0.0f, 0.0f, 0.0f);
            assertEquals(0.0f, weather.shownRain(1.0f), "nothing shown where the player stands");
            assertEquals(0.0f, weather.rain(), "no deck over the player");
            if (worldFirst < 0 && weather.shownWorldRain(1.0f) > 0.0f) {
                worldFirst = tick;
            }
        }
        assertTrue(worldFirst >= 200 && worldFirst <= 400, "the world's rain came in after " + worldFirst + " ticks, as the rain shown would");
        assertEquals(1.0f, weather.shownWorldRain(1.0f), 1.0e-6f);
    }

    @Test
    void dueness() {
        assertEquals(0.0f, CloudWeather.dueness(2_000, 800));
        assertEquals(0.5f, CloudWeather.dueness(400, 800), 1.0e-6f);
        assertEquals(1.0f, CloudWeather.dueness(0, 800));
    }

    @Test
    void aBoltBeforeTheTowersHurriesThem() {
        CloudWeather calm = new CloudWeather();
        CloudWeather struck = new CloudWeather();
        calm.tick(1.0f, 0.0f);
        struck.tick(1.0f, 0.0f);
        int calmTicks = 0;
        int struckTicks = 0;
        for (int tick = 0; tick < 4_000; tick++) {
            calm.tick(1.0f, 1.0f);
            struck.tick(1.0f, 1.0f);
            if (tick == 100) {
                struck.boltStruck();
            }
            calmTicks += calm.thunder() < 1.0f ? 1 : 0;
            struckTicks += struck.thunder() < 1.0f ? 1 : 0;
        }
        assertTrue(calmTicks >= 2_300, "unhurried, the towers take two minutes: " + calmTicks);
        assertTrue(struckTicks < 1_100, "once a bolt struck they catch up in under a minute: " + struckTicks);
        // Once caught up, a later storm builds at the usual pace again.
        for (int tick = 0; tick < 6_000; tick++) {
            struck.tick(1.0f, 0.0f);
        }
        int again = 0;
        for (int tick = 0; tick < 4_000; tick++) {
            struck.tick(1.0f, 1.0f);
            again += struck.thunder() < 1.0f ? 1 : 0;
        }
        assertTrue(again >= 2_300, "the hurry ends with the storm it was for: " + again);
    }

    @Test
    void underAlmanacsStormsTheRainShownIsAlmanacsOnceItsCloudIsOverhead() {
        CloudWeather weather = new CloudWeather();
        // The storm's cloud is already overhead (it reaches past its rain): the rain shows as Almanac eases it in.
        for (int tick = 0; tick <= 120; tick++) {
            float rain = vanillaRamp(tick, 20);
            weather.tickUnder(rain, 0.0f, rain, 0.0f, 1.0f);
            assertEquals(rain, weather.shownRain(1.0f), 1.0e-6f, "at tick " + tick);
        }
        // Nothing falls where Almanac says nothing falls, however much cloud there is.
        weather.tickUnder(0.0f, 0.0f, 0.0f, 0.0f, 1.0f);
        assertEquals(0.0f, weather.shownRain(1.0f));
        assertEquals(1.0f, weather.rain(), "the clouds' level is the cloud over the camera");
    }

    @Test
    void underAStormStillClosingInTheRainWaitsForItsCloud() {
        CloudWeather weather = new CloudWeather();
        weather.tickUnder(1.0f, 1.0f, 1.0f, 1.0f, 0.2f);
        assertEquals(0.0f, weather.shownRain(1.0f), "no rain from a sky with hardly any cloud in it");
        weather.tickUnder(1.0f, 1.0f, 1.0f, 1.0f, 0.65f);
        float half = weather.shownRain(1.0f);
        assertTrue(half > 0.2f && half < 0.8f, "rain under a half-closed cloud: " + half);
        assertTrue(weather.shownThunder(1.0f) <= half, "thunder never above the rain");
        weather.tickUnder(1.0f, 1.0f, 1.0f, 1.0f, 0.95f);
        assertEquals(1.0f, weather.shownRain(1.0f));
        assertEquals(1.0f, weather.shownWorldRain(1.0f));
    }

    @Test
    void almanacsPaceIsExactlyTheOneBefore133() {
        CloudWeather.Pace sky = CloudWeather.Pace.SKY;
        assertEquals(new CloudWeather.Pace(1.0f / 700.0f, 1.0f / 2_400.0f, 1.0f / 2_400.0f, 1.0f / 3_600.0f, 1.0f / 900.0f,
            1.0f / 200.0f, 1.0f / 300.0f, 800, 2_600), sky);
        assertEquals(sky, new CloudWeather().pace(), "a new CloudWeather keeps the sky's pace until told otherwise");
        // The same weather through the default and through the sky's pace named outright: tick for tick the same levels.
        CloudWeather plain = new CloudWeather();
        CloudWeather named = new CloudWeather();
        named.use(CloudWeather.Pace.SKY);
        for (int tick = 0; tick <= 9_000; tick++) {
            float rain = tick < 4_000 ? vanillaRamp(tick, 100) : 1.0f - vanillaRamp(tick, 4_000);
            float thunder = rain * vanillaRamp(tick, 1_000);
            float due = CloudWeather.dueness(Math.max(0, 600 - tick), CloudWeather.RAIN_LEAD_TICKS);
            plain.tick(rain, thunder, due, 0.0f);
            named.tick(rain, thunder, due, 0.0f);
            assertEquals(plain.rain(), named.rain(), "tick " + tick);
            assertEquals(plain.thunder(), named.thunder(), "tick " + tick);
            assertEquals(plain.shownRain(1.0f), named.shownRain(1.0f), "tick " + tick);
            assertEquals(plain.shownThunder(1.0f), named.shownThunder(1.0f), "tick " + tick);
        }
    }

    @Test
    void withoutAlmanacTheSkyIsTheRainSkyAsVanillasRainReachesFullStrength() {
        CloudWeather weather = new CloudWeather();
        weather.use(CloudWeather.Pace.QUICK);
        weather.tick(0.0f, 0.0f);
        int firstDrop = -1;
        int deckClosed = -1;
        int fullRain = -1;
        float lastDeck = 0.0f;
        for (int tick = 1; tick <= 400; tick++) {
            weather.tick(vanillaRamp(tick, 0), 0.0f);
            assertTrue(weather.rain() - lastDeck <= CloudWeather.QUICK_RAIN_IN + 1.0e-6f, "the deck closes smoothly, never at once");
            lastDeck = weather.rain();
            if (firstDrop < 0 && weather.shownRain(1.0f) > 0.0f) {
                firstDrop = tick;
                assertTrue(weather.rain() >= CloudWeather.RAIN_FROM, "the deck is under way when the first drops fall");
            }
            if (deckClosed < 0 && weather.rain() >= 0.9f) {
                deckClosed = tick;
            }
            if (fullRain < 0 && weather.shownRain(1.0f) >= 0.99f) {
                fullRain = tick;
            }
        }
        System.out.println("quick pace, no forecast: first drops at " + firstDrop + " ticks, deck closed at " + deckClosed
            + ", full rain at " + fullRain);
        // Vanilla's rain is full at 100 ticks.
        assertTrue(deckClosed <= 100, "the deck closed at " + deckClosed);
        assertTrue(firstDrop >= 30 && firstDrop <= 60, "first drops at " + firstDrop);
        assertTrue(fullRain <= 120, "full rain at " + fullRain);
    }

    @Test
    void withoutAlmanacTheThunderheadsAndTheClearingAreQuickToo() {
        CloudWeather weather = new CloudWeather();
        weather.use(CloudWeather.Pace.QUICK);
        weather.tick(1.0f, 0.0f);
        int towersBuilt = -1;
        for (int tick = 1; tick <= 600; tick++) {
            weather.tick(1.0f, vanillaRamp(tick, 0));
            if (towersBuilt < 0 && weather.thunder() >= 0.9f) {
                towersBuilt = tick;
            }
        }
        int dry = -1;
        int cleared = -1;
        for (int tick = 1; tick <= 1_000; tick++) {
            float rain = 1.0f - vanillaRamp(tick, 0);
            weather.tick(rain, rain);
            if (dry < 0 && weather.shownRain(1.0f) == 0.0f) {
                dry = tick;
            }
            if (cleared < 0 && weather.rain() <= 0.1f && weather.thunder() <= 0.1f) {
                cleared = tick;
            }
        }
        System.out.println("quick pace: thunderheads built at " + towersBuilt + " ticks; rain gone at " + dry + ", sky clear at " + cleared);
        assertTrue(towersBuilt <= 160, "thunderheads built at " + towersBuilt);
        assertTrue(dry <= 120, "the rain eased out over " + dry + " ticks");
        // Clearing is a little slower than building: about ten to fifteen seconds.
        assertTrue(cleared >= 160 && cleared <= 300, "the sky cleared at " + cleared);
    }

    @Test
    void aBuildCanLookAheadToWhereTheLevelsAreGoing() {
        CloudWeather weather = new CloudWeather();
        weather.use(CloudWeather.Pace.QUICK);
        weather.tick(0.0f, 0.0f);
        assertEquals(0.0f, weather.rainAhead(40), "nothing ahead while the weather holds clear");
        for (int tick = 1; tick <= 20; tick++) {
            weather.tick(vanillaRamp(tick, 0), 0.0f);
        }
        float now = weather.rain();
        assertEquals(now, weather.rainAhead(0));
        assertEquals(Math.min(1.0f, now + CloudWeather.QUICK_RAIN_IN * 30), weather.rainAhead(30), 1.0e-6f);
        assertEquals(1.0f, weather.rainAhead(10_000), "never past where vanilla's rain is going");
        // Reading ahead changes nothing: the levels go on as before.
        weather.tick(vanillaRamp(21, 0), 0.0f);
        assertEquals(Math.min(1.0f, now + CloudWeather.QUICK_RAIN_IN), weather.rain(), 1.0e-6f);
        for (int tick = 1; tick <= 400; tick++) {
            weather.tick(1.0f - vanillaRamp(tick, 0), 0.0f);
            if (tick == 40) {
                assertEquals(weather.rain(), weather.rainAhead(20), "clearing, the deck as it is: rain still falls from it");
            }
        }
        assertEquals(0.0f, weather.thunderAhead(100));
    }
}
