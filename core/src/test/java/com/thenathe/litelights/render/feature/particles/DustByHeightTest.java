package com.thenathe.litelights.render.feature.particles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.litelights.render.RenderSettings;
import com.thenathe.litelights.render.RenderSettings.DustAmount;
import org.junit.jupiter.api.Test;

/** The dust specks' amount by height and shelter from the sky (water-124). */
class DustByHeightTest {
    private static final float CLEAN = DustAmount.CLEAN.share;
    private static final float DUSTY = DustAmount.DUSTY.share;

    @Test
    void theSharesAreTheOwnersSteps() {
        assertEquals(0.0f, DustAmount.OFF.share);
        assertEquals(0.1f, DustAmount.SPOTLESS.share);
        assertEquals(0.25f, DustAmount.CLEAN.share);
        assertEquals(0.5f, DustAmount.TIDY.share);
        assertEquals(1.0f, DustAmount.DUSTY.share, "Dusty is the amount before 1.2.4");
        assertEquals(2.0f, DustAmount.FILTHY.share);
        assertEquals(DustAmount.CLEAN, RenderSettings.Particles.DEFAULTS.dustAboveGround());
        assertEquals(DustAmount.DUSTY, RenderSettings.Particles.DEFAULTS.dustBelowGround());
    }

    @Test
    void openSkyEasesFromBelowGroundAtY32ToAboveGroundAtY64() {
        assertEquals(DUSTY, DustByHeight.share(CLEAN, DUSTY, -40.0, 15));
        assertEquals(DUSTY, DustByHeight.share(CLEAN, DUSTY, 32.0, 15));
        assertEquals((CLEAN + DUSTY) / 2.0f, DustByHeight.share(CLEAN, DUSTY, 48.0, 15), 1.0e-6f, "half way at y 48");
        assertEquals(CLEAN, DustByHeight.share(CLEAN, DUSTY, 64.0, 15));
        assertEquals(CLEAN, DustByHeight.share(CLEAN, DUSTY, 200.0, 15));
        float last = Float.MAX_VALUE;
        for (double y = 20.0; y <= 80.0; y += 0.25) {
            float share = DustByHeight.share(CLEAN, DUSTY, y, 15);
            assertTrue(share <= last + 1.0e-7f, "never more dust higher up: y " + y);
            last = share;
        }
    }

    @Test
    void placesTheSkyDoesntReachAreBelowGroundAtAnyHeight() {
        assertEquals(DUSTY, DustByHeight.share(CLEAN, DUSTY, 110.0, 0), "a cave in a mountain");
        assertEquals((CLEAN + DUSTY) / 2.0f, DustByHeight.share(CLEAN, DUSTY, 110.0, 4), 1.0e-6f, "half way in from its mouth");
        assertEquals(CLEAN, DustByHeight.share(CLEAN, DUSTY, 110.0, 8), "open from sky light 8");
        assertEquals(CLEAN, DustByHeight.share(CLEAN, DUSTY, 110.0, 14));
    }

    @Test
    void aDeepPitOpenToTheSkyIsBelowGround() {
        assertEquals(DUSTY, DustByHeight.share(CLEAN, DUSTY, 12.0, 15));
        assertEquals(1.0f, DustByHeight.belowGround(12.0, 15));
        assertEquals(0.0f, DustByHeight.belowGround(70.0, 15));
    }

    @Test
    void bothRowsAtDustyAreTheOldAmountEverywhere() {
        for (double y = -64.0; y <= 320.0; y += 0.5) {
            for (int sky = 0; sky <= 15; sky++) {
                assertEquals(1.0f, DustByHeight.share(DUSTY, DUSTY, y, sky));
                assertEquals(0.0f, DustByHeight.share(0.0f, 0.0f, y, sky));
            }
        }
    }

    @Test
    void theRowsCanBeTheOtherWayRound() {
        float filthy = DustAmount.FILTHY.share;
        assertEquals(filthy, DustByHeight.share(filthy, CLEAN, 90.0, 15));
        assertEquals(CLEAN, DustByHeight.share(filthy, CLEAN, 0.0, 0));
    }
}
