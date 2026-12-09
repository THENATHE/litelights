package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * The clouds a storm raises (1.2.0, heights from 1.3.0): broad domes, one piece standing on the floor (but for a mature
 * thunderstorm's anvil, since 1.5.0, StormMaturityTest), about half as
 * tall as the 1.1.0 towers stood, wider than they are tall and rounded rather than spired; a thunderstorm's clearly
 * larger and taller than a rain storm's; and fair-weather bodies a storm lifts stay wider than they are tall.
 */
class StormDomesTest {
    private static final long SEED = 0x5D0E5L;
    private static final int CELL = LayeredLevels.grid(0).cell();
    /**
     * The 1.1.0 towers' mean height over the floor in blocks, four levels shown, under a rain core (lift a half) and a
     * thunderstorm (a full lift): measured on 1.1.0 (88c35cb) over 400 towers made as {@link #dome} makes domes.
     */
    private static final double RAIN_TOWER_BLOCKS = 231.2;
    private static final double THUNDER_TOWER_BLOCKS = 432.4;

    @Test
    void everyDomeIsOnePieceStandingOnTheFloor() {
        for (int i = 0; i < 120; i++) {
            float lift = 0.25f + (i % 4) * 0.25f;
            LayeredBodies.Body dome = dome(i, lift, 1 + i % 4);
            assertEquals(1, LayeredFieldTest.pieces(dome), "dome " + i + " falls apart");
            int topSteps = top(dome);
            for (int index = 0; index < dome.low().length; index++) {
                if ((dome.low()[index] | dome.high()[index]) != 0L && !StepBits.has(dome.low()[index], dome.high()[index], 0)) {
                    // Since 1.5.0 a mature thunderstorm's anvil reaches out past the mass, high up; nothing else hangs.
                    int lowest = StormMaturityTest.lowest(dome.low()[index], dome.high()[index]);
                    assertTrue(lift > 0.5f && lowest >= topSteps / 2, "dome " + i + " has a column off the floor at step " + lowest);
                }
            }
            assertTrue(top(dome) <= LayeredLevels.stormTopSteps(1 + i % 4), "dome " + i + " reaches over the storms' top");
        }
    }

    @Test
    void domesAreWiderThanTallAndRoundedRatherThanSpired() {
        for (int i = 0; i < 120; i++) {
            LayeredBodies.Body dome = dome(i, i % 2 == 0 ? 0.5f : 1.0f, 4);
            int topSteps = top(dome);
            double heightBlocks = topSteps * (double) LayeredLevels.STEP;
            // Across a circle of the dome's ground.
            double acrossBlocks = 2.0 * Math.sqrt(columns(dome, 0) * (double) CELL * CELL / Math.PI);
            assertTrue(acrossBlocks > heightBlocks * 1.5, "dome " + i + ": " + acrossBlocks + " across, " + heightBlocks + " high");
            // A dome's upper half is broad: a good share of its columns rise past half its height, not a few spires.
            assertTrue(columns(dome, topSteps / 2) > columns(dome, 0) * 0.15, "dome " + i + " is spired");
        }
    }

    @Test
    void aThunderstormsDomesAreLargerThanARainStorms() {
        long rainColumns = 0;
        long thunderColumns = 0;
        long rainTops = 0;
        long thunderTops = 0;
        for (int i = 0; i < 80; i++) {
            LayeredBodies.Body rain = dome(i, 0.5f, 4);
            LayeredBodies.Body thunder = dome(i, 1.0f, 4);
            rainColumns += columns(rain, 0);
            thunderColumns += columns(thunder, 0);
            rainTops += top(rain);
            thunderTops += top(thunder);
        }
        assertTrue(thunderColumns > rainColumns * 1.6, rainColumns + " then " + thunderColumns);
        assertTrue(thunderTops > rainTops * 1.5, rainTops + " then " + thunderTops);
    }

    @Test
    void domesStandAboutHalfAsTallAsTheOldTowers() {
        double rain = 0.0;
        double thunder = 0.0;
        int count = 400;
        for (int i = 0; i < count; i++) {
            rain += top(dome(i, 0.5f, 4)) * (double) LayeredLevels.STEP;
            thunder += top(dome(i, 1.0f, 4)) * (double) LayeredLevels.STEP;
        }
        // A rain storm's keep 1.2.0's height, a little over half their tower, rather than coming out lower.
        assertEquals(0.55, rain / count / RAIN_TOWER_BLOCKS, 0.03, "a rain storm's domes stand " + rain / count + " blocks");
        assertEquals(0.5, thunder / count / THUNDER_TOWER_BLOCKS, 0.03, "a thunderstorm's domes stand " + thunder / count + " blocks");
    }

    @Test
    void aLiftedFairWeatherBodyStaysWiderThanTall() {
        for (int i = 0; i < 300; i++) {
            LayeredBodies.Body body = LayeredBodies.make(LayeredNoise.hash(SEED, i), false, 0.0, 0.0, 1.0f, 1.0f, 4, FairClouds.DEFAULTS);
            double heightBlocks = top(body) * (double) LayeredLevels.STEP;
            double acrossBlocks = Math.max(body.width(), body.depth()) * (double) CELL;
            assertTrue(acrossBlocks > heightBlocks, "body " + i + ": " + acrossBlocks + " across, " + heightBlocks + " high");
        }
    }

    private static LayeredBodies.Body dome(int i, float lift, int levels) {
        return LayeredBodies.makeDome(LayeredNoise.hash(SEED, i), (i % 7) * 500.0, (i / 7) * 500.0, lift, lift, levels);
    }

    /** The step over the body's highest box. */
    private static int top(LayeredBodies.Body body) {
        int top = 0;
        for (int index = 0; index < body.low().length; index++) {
            top = Math.max(top, StepBits.highest(body.low()[index], body.high()[index]) + 1);
        }
        return top;
    }

    /** How many columns hold cloud at or over a step. */
    private static int columns(LayeredBodies.Body body, int step) {
        int count = 0;
        for (int index = 0; index < body.low().length; index++) {
            count += StepBits.countFrom(body.low()[index], body.high()[index], step) > 0 ? 1 : 0;
        }
        return count;
    }
}
