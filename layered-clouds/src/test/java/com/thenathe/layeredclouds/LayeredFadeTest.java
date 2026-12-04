package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * How builds take over on screen (1.3.0): the fade's ease, the shown build staying until the next is uploaded and its
 * own fade has ended, and an old build fading out on exactly the pixels a new one doesn't yet show.
 */
class LayeredFadeTest {
    /** The 4 by 4 dither the shaders use: a pixel shows a fading-in build where its value is under the fade. */
    private static final float[] DITHER = new float[16];

    static {
        int[] bayer = {0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5};
        for (int i = 0; i < 16; i++) {
            DITHER[i] = bayer[i] / 16.0f + 0.5f / 16.0f;
        }
    }

    @Test
    void theEaseStartsAndEndsGently() {
        assertEquals(0.0f, LayeredFade.ease(0.0));
        assertEquals(1.0f, LayeredFade.ease(1.0));
        assertEquals(0.5f, LayeredFade.ease(0.5), 1.0e-6f);
        assertEquals(0.0f, LayeredFade.ease(-3.0));
        assertEquals(1.0f, LayeredFade.ease(7.0));
        float last = 0.0f;
        for (int step = 1; step <= 100; step++) {
            float eased = LayeredFade.ease(step / 100.0);
            assertTrue(eased >= last, "it never goes back");
            last = eased;
        }
        // Slow at both ends: the first and last tenth of the time cover under 3 % of the way each.
        assertTrue(LayeredFade.ease(0.1) < 0.03f);
        assertTrue(LayeredFade.ease(0.9) > 0.97f);
        // Symmetric about the middle.
        assertEquals(1.0f - LayeredFade.ease(0.3), LayeredFade.ease(0.7), 1.0e-6f);
    }

    @Test
    void theShownBuildStaysUntilTheNextIsReady() {
        LayeredFade fade = new LayeredFade();
        // Nothing shown yet: the first build takes over as soon as it is in, and fades in from an empty sky.
        assertFalse(fade.mayTakeOver(false, true, 0.0));
        assertTrue(fade.mayTakeOver(true, true, 0.0));
        fade.tookOver(LayeredFade.Takeover.FIRST, 0.0, LayeredFade.FIRST_SECONDS);
        assertEquals(0.0f, fade.whole(0.0));
        assertEquals(1.0f, fade.change(0.0), "the first build has no change of its own to fade");
        // A weather build ready while the first still fades in waits for it, and for its upload.
        assertFalse(fade.mayTakeOver(true, false, 1.0));
        assertFalse(fade.mayTakeOver(false, false, LayeredFade.FIRST_SECONDS + 1.0));
        assertTrue(fade.mayTakeOver(true, false, LayeredFade.FIRST_SECONDS + 1.0));
        assertEquals(1.0f, fade.whole(LayeredFade.FIRST_SECONDS + 1.0));

        double swapped = 10.0;
        fade.tookOver(LayeredFade.Takeover.CHANGE, swapped, LayeredFade.CHANGE_SECONDS);
        assertEquals(1.0f, fade.whole(swapped), "a change leaves the rest of the sky whole");
        assertEquals(0.0f, fade.change(swapped));
        assertEquals(0.5f, fade.change(swapped + LayeredFade.CHANGE_SECONDS / 2.0), 1.0e-6f);
        // Builds keep coming in during the fade; none takes over until it ends.
        for (double now = swapped; now < swapped + LayeredFade.CHANGE_SECONDS; now += 0.1) {
            assertFalse(fade.mayTakeOver(true, false, now), "at " + now);
        }
        assertTrue(fade.mayTakeOver(true, false, swapped + LayeredFade.CHANGE_SECONDS));
        // A jump takes over once uploaded, even mid-fade, but never before.
        assertFalse(fade.mayTakeOver(false, true, swapped + 0.2));
        assertTrue(fade.mayTakeOver(true, true, swapped + 0.2));
    }

    @Test
    void aSettingsChangeHurriesTheFadeWithoutAJump() {
        LayeredFade fade = new LayeredFade();
        fade.tookOver(LayeredFade.Takeover.CHANGE, 0.0, LayeredFade.CHANGE_SECONDS);
        float before = fade.change(1.0);
        fade.hurry(1.0, 0.25);
        assertEquals(before, fade.change(1.0), 1.0e-6f, "no jump where it stood");
        assertFalse(fade.settled(1.2));
        assertTrue(fade.settled(1.25 + 1.0e-9));
        assertTrue(fade.change(1.2) > before && fade.change(1.2) < 1.0f);
        // A fade already ending sooner is left alone.
        fade.tookOver(LayeredFade.Takeover.CHANGE, 10.0, 1.0);
        fade.hurry(10.9, 0.25);
        assertTrue(fade.settled(11.0));
        assertFalse(fade.settled(10.95));
    }

    @Test
    void anOldBuildFadesOutWhereTheNewOneIsNotYetShown() {
        LayeredFade fade = new LayeredFade();
        fade.tookOver(LayeredFade.Takeover.WHOLE, 5.0, LayeredFade.WHOLE_SECONDS);
        for (double now = 5.0; now <= 5.0 + LayeredFade.WHOLE_SECONDS + 0.5; now += 0.05) {
            float in = fade.whole(now);
            boolean leaving = fade.leaving(now);
            float from = fade.leavingFrom(now);
            for (float pixel : DITHER) {
                boolean newShows = pixel < in;
                boolean oldShows = leaving && pixel >= from;
                // Every pixel of the sky shows exactly one of the two: never both, never neither.
                assertTrue(newShows != oldShows, "at " + now + ", dither " + pixel + ": new " + newShows + ", old " + oldShows);
            }
        }
        assertFalse(fade.leaving(5.0 + LayeredFade.WHOLE_SECONDS));
        fade.reset();
        assertTrue(fade.settled(0.0));
        assertEquals(1.0f, fade.whole(0.0));
    }
}
