package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class JumpHoldTest {
    @Test
    void nothingIsHeldBeforeAJump() {
        assertFalse(new JumpHold().holds(1_000L));
    }

    @Test
    void aJumpHoldsUntilAWalkFromTheNewPlaceFindsTheLandAtItsLevel() {
        JumpHold hold = new JumpHold();
        hold.jumped(10_000L);
        assertTrue(hold.holds(10_000L));
        hold.choiceMade(9_900L, 0, 9_900L);
        assertTrue(hold.holds(10_100L), "a walk started before the jump says nothing of the new place");
        hold.choiceMade(10_050L, 3, 10_050L);
        assertTrue(hold.holds(10_200L), "land near the camera still coarse or unmeshed");
        hold.choiceMade(10_300L, 0, 10_350L);
        assertFalse(hold.holds(10_400L));
        assertEquals(350L, hold.lastHeldMillis());
        assertFalse(hold.lastTimedOut());
    }

    @Test
    void aJumpHoldsNoLongerThanItsLimit() {
        JumpHold hold = new JumpHold();
        hold.jumped(0L);
        hold.choiceMade(100L, 12, 100L);
        assertTrue(hold.holds(JumpHold.MAX_MILLIS - 1));
        assertFalse(hold.holds(JumpHold.MAX_MILLIS));
        assertTrue(hold.lastTimedOut());
        hold.choiceMade(JumpHold.MAX_MILLIS + 100, 12, JumpHold.MAX_MILLIS + 100);
        assertFalse(hold.holds(JumpHold.MAX_MILLIS + 200), "once let go, it stays let go until the next jump");
    }

    @Test
    void aSecondJumpStartsAgain() {
        JumpHold hold = new JumpHold();
        hold.jumped(0L);
        hold.choiceMade(10L, 0, 10L);
        assertFalse(hold.holds(20L));
        hold.jumped(5_000L);
        hold.choiceMade(10L, 0, 10L);
        assertTrue(hold.holds(5_010L));
    }
}
