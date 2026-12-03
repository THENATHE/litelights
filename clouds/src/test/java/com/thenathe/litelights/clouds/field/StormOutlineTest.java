package com.thenathe.litelights.clouds.field;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StormOutlineTest {
    private static final float FLOOR = 192.0f;
    /** Full grown at tick 0, centred on the origin, its long axis along x, twice as long as wide. */
    private static final double TICK = 0.0;
    /** A heart a little bigger than the ellipse and one lobe bulging out along +x, as Almanac's lobes are. */
    private static final List<StormLobe> LOBES = List.of(new StormLobe(0.02, -0.01, 1.08), new StormLobe(1.0, 0.1, 0.5));

    private static RegionalStorm storm(List<StormLobe> lobes) {
        return new RegionalStorm(3L, 0.0, 0.0, -10_000.0, 20_000.0, 0.0, 0.0, 800.0, 2.0, 0.0, 0.8f, false, 230, 0.36, 0.8, 1.0f, lobes);
    }

    private static Footprint deck(RegionalStorm storm) {
        CloudFormation deck = RegionalSky.formations(storm, FLOOR).getFirst();
        return new Footprint(deck, deck.centreXAt(TICK), deck.centreZAt(TICK), deck.lifeAt(TICK), 99L);
    }

    @Test
    void theLobesAreTheDecksOutline() {
        RegionalStorm storm = storm(LOBES);
        Footprint footprint = deck(storm);
        double longAxis = storm.majorAxis();
        double shortAxis = storm.radius() / Math.sqrt(storm.stretch());
        // Out along the bulging lobe, past the ellipse: cloud.
        assertTrue(footprint.value(1.35 * longAxis, 0.1 * shortAxis) > 0.9);
        // As far out across, where no lobe bulges: clear.
        assertEquals(0.0, footprint.value(0.0, 1.35 * shortAxis), 1.0e-9);
        assertTrue(footprint.reach() >= storm.outlineReach() * longAxis);
        assertEquals(Math.hypot(1.0, 0.1) + 0.5, storm.outlineReach(), 1.0e-9);
    }

    @Test
    void theRainCoreIsAlwaysUnderWholeCloud() {
        RegionalStorm storm = storm(LOBES);
        Footprint footprint = deck(storm);
        for (double heading = 0.0; heading < 2.0 * Math.PI; heading += Math.PI / 90.0) {
            double x = Math.cos(heading) * storm.rainCoreShare() * storm.majorAxis();
            double z = Math.sin(heading) * storm.rainCoreShare() * storm.radius() / Math.sqrt(storm.stretch());
            assertEquals(1.0, footprint.value(x, z), 1.0e-9, "at heading " + heading);
        }
    }

    @Test
    void withoutLobesTheOutlineIsAsBefore() {
        Footprint plain = deck(storm(List.of()));
        RegionalStorm storm = storm(List.of());
        assertEquals(storm.majorAxis() * 2.0, plain.reach(), 1.0e-6);
        assertEquals(1.0, storm.outlineReach(), 1.0e-9);
    }

    /** As a natural storm of Almanac's version 3 storm maths: light, a little stretched, with Almanac's lobes for storm id 1. */
    private static RegionalStorm lightStorm(List<StormLobe> lobes) {
        return new RegionalStorm(1L, 0.0, 0.0, -10_000.0, 20_000.0, 0.0, 0.0, 1_300.0, 1.6, 0.4, 0.3f, false, 210, 0.36, 0.8, 1.0f, lobes);
    }

    private static final List<StormLobe> ALMANAC_LOBES = List.of(new StormLobe(-0.03, 0.02, 1.12), new StormLobe(0.05, -0.84, 0.53),
        new StormLobe(1.02, 0.11, 0.54), new StormLobe(-0.57, 0.76, 0.48));

    @Test
    void aLightLobedStormIsSolidOverItsRainCoreFromAbove() {
        for (List<StormLobe> lobes : List.of(List.<StormLobe>of(), ALMANAC_LOBES)) {
            RegionalStorm storm = lightStorm(lobes);
            CloudField field = new CloudField(new CloudSky(5L, FLOOR, CloudWind.CALM, RegionalSky.formations(storm, FLOOR)));
            double cos = Math.cos(storm.angle());
            double sin = Math.sin(storm.angle());
            double longAxis = storm.majorAxis();
            double shortAxis = storm.radius() / Math.sqrt(storm.stretch());
            int solid = 0;
            int columns = 0;
            for (double share = 0.0; share <= 0.78; share += 0.13) {
                for (double heading = 0.0; heading < 2.0 * Math.PI; heading += Math.PI / 6.0) {
                    double along = Math.cos(heading) * share * longAxis;
                    double across = Math.sin(heading) * share * shortAxis;
                    CloudColumn column = TestSkies.column(field, TICK, along * cos - across * sin, along * sin + across * cos, 8.0);
                    columns++;
                    if (!column.isClear() && column.highestTop() - column.lowestBottom() > 20.0f) {
                        solid++;
                    }
                }
            }
            System.out.println("lobes " + lobes.size() + ": " + solid + " of " + columns + " columns over the rain core hold cloud");
            assertTrue(solid >= columns * 0.9, "lobes " + lobes.size() + ": only " + solid + " of " + columns);
        }
    }
}
