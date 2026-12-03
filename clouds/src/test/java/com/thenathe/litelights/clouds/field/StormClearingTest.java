package com.thenathe.litelights.clouds.field;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StormClearingTest {
    /** A long front such as Almanac's storm maths version 3 makes: about 4,600 blocks long and 510 wide, along x, full grown at tick 0. */
    private static RegionalStorm front(double growShare) {
        return new RegionalStorm(7L, 0.0, 0.0, -50_000.0, 100_000.0, 0.0, 0.0, 766.0, 9.0, 0.0, 0.8f, false, 230, growShare, 0.8, 1.0f);
    }

    @Test
    void aLongFrontClearsABandAlongItNotACircle() {
        StormClearing clearing = new StormClearing(List.of(front(0.36)), 0.0);
        // Half the front's width out from its side: cleared.
        assertTrue(clearing.at(0.0, 255.0 * 1.5) > 0.8);
        // As far out from its side as its long semi-axis: past the clearing, though a circle as wide as the front is long reached there.
        assertEquals(0.0, clearing.at(0.0, 2_300.0), 1.0e-9);
        // Past its ends it still clears, as far beyond as the end is from its middle.
        assertTrue(clearing.at(3_400.0, 0.0) > 0.8);
    }

    @Test
    void eachStormGrowsAtItsOwnPace() {
        RegionalStorm quick = front(0.29);
        RegionalStorm slow = new RegionalStorm(8L, 0.0, 0.0, 0.0, 10_000.0, 0.0, 0.0, 766.0, 9.0, 0.0, 0.8f, false, 230, 0.42, 0.8, 1.0f);
        assertEquals(0.5, slow.size(2_100.0), 1.0e-9);
        assertEquals(1.0, slow.size(5_000.0), 1.0e-9);
        assertEquals(1.0, quick.size(0.0), 1.0e-9);
    }
}
