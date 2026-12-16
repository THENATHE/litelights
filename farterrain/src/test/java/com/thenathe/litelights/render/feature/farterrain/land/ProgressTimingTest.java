package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** When the progress display on the screen comes and goes, and its bar (FarProgress). */
class ProgressTimingTest {
    private static final long FRAME = 16_000_000L;
    private static final long MS = 1_000_000L;

    /** Steps every frame from {@code from} up to {@code until}, busy or not; returns whether it showed at the end. */
    private static boolean run(ProgressTiming timing, long from, long until, boolean busy) {
        boolean shown = false;
        for (long now = from; now < until; now += FRAME) {
            shown = timing.step(busy, now);
        }
        return shown;
    }

    @Test
    void aShortBurstNeverShows() {
        ProgressTiming timing = new ProgressTiming();
        boolean everShown = false;
        for (long now = 0; now < 5_000 * MS; now += FRAME) {
            // A few tiles meshed while walking: 300 ms of work every 1.5 s.
            everShown |= timing.step(now % (1_500 * MS) < 300 * MS, now);
        }
        assertFalse(everShown);
    }

    @Test
    void workThatKeepsGoingShowsAfterTheDelayAcrossShortPauses() {
        ProgressTiming timing = new ProgressTiming();
        assertFalse(run(timing, 0, 800 * MS, true));
        assertFalse(run(timing, 800 * MS, 1_400 * MS, false), "a pause under a second doesn't end the work");
        assertTrue(run(timing, 1_400 * MS, 1_600 * MS, true), "shown once the work has gone on a second and a half, the pause included");
    }

    @Test
    void aLongerPauseStartsTheDelayAgain() {
        ProgressTiming timing = new ProgressTiming();
        run(timing, 0, 1_000 * MS, true);
        run(timing, 1_000 * MS, 2_200 * MS, false);
        assertFalse(run(timing, 2_200 * MS, 3_500 * MS, true));
        assertTrue(run(timing, 3_500 * MS, 3_800 * MS, true));
    }

    @Test
    void itStaysDoneForTheHoldThenGoes() {
        ProgressTiming timing = new ProgressTiming();
        run(timing, 0, 2_000 * MS, true);
        long last = 2_000 * MS - FRAME;
        assertTrue(run(timing, 2_000 * MS, 2_800 * MS, false));
        assertFalse(timing.stopped(2_800 * MS), "a short pause doesn't show it done");
        assertTrue(run(timing, 2_800 * MS, last + ProgressTiming.HOLD_NANOS, false));
        assertTrue(timing.stopped(last + ProgressTiming.HOLD_NANOS - MS), "shown done before it goes");
        assertFalse(run(timing, last + ProgressTiming.HOLD_NANOS, last + ProgressTiming.HOLD_NANOS + 100 * MS, false));
    }

    @Test
    void workComingBackDuringTheHoldCarriesOnAtOnce() {
        ProgressTiming timing = new ProgressTiming();
        run(timing, 0, 2_000 * MS, true);
        run(timing, 2_000 * MS, 4_000 * MS, false);
        assertTrue(timing.step(true, 4_000 * MS), "no second delay and no flicker");
        assertFalse(timing.stopped(4_000 * MS));
    }

    @Test
    void theBarNeverGoesBackForTheSameWork() {
        ProgressTiming timing = new ProgressTiming();
        assertEquals(0.4, timing.bar("predicting", 0.4));
        assertEquals(0.4, timing.bar("predicting", 0.3), "more land wanted: the bar waits");
        assertEquals(0.5, timing.bar("predicting", 0.5));
        assertEquals(0.1, timing.bar("building", 0.1), "other work starts its own bar");
        assertEquals(1.0, timing.bar("building", 1.7));
    }

    @Test
    void theBarStartsAgainOnceTheDisplayHasGone() {
        ProgressTiming timing = new ProgressTiming();
        run(timing, 0, 2_000 * MS, true);
        timing.bar("building", 0.9);
        run(timing, 2_000 * MS, 6_000 * MS, false);
        assertEquals(0.2, timing.bar("building", 0.2));
    }
}
