package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Whether far terrain keeps, waits with or closes its session (SessionRule). Screens, pausing and
 * the window's focus are no part of the rule at all; these cases check what is.
 */
class SessionRuleTest {
    @Test
    void switchedOnInAWorldItRuns() {
        assertEquals(SessionRule.Step.RUN, SessionRule.step(true, 0L, true, true, 0));
    }

    @Test
    void aFailureKeepsTheSessionAndOnlyWaitsForTheRetry() {
        assertEquals(SessionRule.Step.WAIT, SessionRule.step(true, 0L, true, false, 1));
        assertEquals(SessionRule.Step.WAIT, SessionRule.step(true, 0L, true, false, SessionRule.FAILURES_BEFORE_REOPENING - 1));
        assertEquals(SessionRule.Step.RUN, SessionRule.step(true, 0L, true, true, SessionRule.FAILURES_BEFORE_REOPENING - 1));
    }

    @Test
    void failuresThatKeepComingOpenTheSessionAfresh() {
        assertEquals(SessionRule.Step.CLOSE, SessionRule.step(true, 0L, true, true, SessionRule.FAILURES_BEFORE_REOPENING));
        assertEquals(SessionRule.Step.CLOSE, SessionRule.step(true, 0L, true, false, SessionRule.FAILURES_BEFORE_REOPENING));
    }

    @Test
    void switchedOffTheLandIsKeptForAMinuteThenLetGo() {
        assertEquals(SessionRule.Step.WAIT, SessionRule.step(false, 0L, true, true, 0));
        assertEquals(SessionRule.Step.WAIT, SessionRule.step(false, SessionRule.KEEP_AFTER_SWITCHED_OFF_MILLIS - 1, true, true, 0));
        assertEquals(SessionRule.Step.CLOSE, SessionRule.step(false, SessionRule.KEEP_AFTER_SWITCHED_OFF_MILLIS, true, true, 0));
    }

    @Test
    void leavingTheWorldClosesAtOnce() {
        assertEquals(SessionRule.Step.CLOSE, SessionRule.step(true, 0L, false, true, 0));
        assertEquals(SessionRule.Step.CLOSE, SessionRule.step(false, 0L, false, true, 0));
    }
}
