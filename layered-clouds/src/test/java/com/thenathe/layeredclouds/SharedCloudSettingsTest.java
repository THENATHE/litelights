package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/** The highest priority owns the clouds; a change on either side is heard at once; each keeps its own values. */
class SharedCloudSettingsTest {
    private static final class Kept implements SharedCloudSettings.Holder {
        private final String owner;
        private final List<String> kinds;
        private String kind;
        private int levels = 4;

        Kept(String owner, List<String> kinds, String kind) {
            this.owner = owner;
            this.kinds = kinds;
            this.kind = kind;
        }

        @Override
        public String owner() {
            return owner;
        }

        @Override
        public List<String> kinds() {
            return kinds;
        }

        @Override
        public String kind() {
            return kind;
        }

        @Override
        public void setKind(String kind) {
            this.kind = kind;
            SharedCloudSettings.changed();
        }

        @Override
        public int levels() {
            return levels;
        }

        @Override
        public void setLevels(int levels) {
            this.levels = levels;
            SharedCloudSettings.changed();
        }
    }

    @AfterEach
    void forget() {
        SharedCloudSettings.reset();
    }

    @Test
    void theHighestPriorityOwnsTheCloudsAndTheOtherKeepsItsOwnChoice() {
        Kept almanac = new Kept("almanac", List.of("vanilla", "grouped", "layered"), "grouped");
        SharedCloudSettings.register(almanac, 0);
        assertTrue(SharedCloudSettings.owns("almanac"));
        Kept litelights = new Kept("litelights", List.of(SharedCloudSettings.OFF, SharedCloudSettings.FLAT,
            SharedCloudSettings.FANCY, SharedCloudSettings.LAYERED, SharedCloudSettings.VOLUMETRIC), SharedCloudSettings.FANCY);
        SharedCloudSettings.register(litelights, 100);
        assertTrue(SharedCloudSettings.owns("litelights"));
        assertFalse(SharedCloudSettings.owns("almanac"));
        // Almanac's screen changes the owner's choice; its own stays as it was.
        AtomicInteger heard = new AtomicInteger();
        SharedCloudSettings.addListener(heard::incrementAndGet);
        SharedCloudSettings.owner().setKind(SharedCloudSettings.LAYERED);
        assertEquals(SharedCloudSettings.LAYERED, litelights.kind());
        assertEquals("grouped", almanac.kind());
        assertEquals(1, heard.get());
        assertEquals(List.of(litelights, almanac), SharedCloudSettings.holders());
    }

    @Test
    void aHolderFromOneZeroHasNoFairWeatherSettings() {
        // Kept implements only the 1.0.0 methods, as a mod built against 1.0.0 does.
        Kept oneZero = new Kept("litelights", List.of(SharedCloudSettings.LAYERED), SharedCloudSettings.LAYERED);
        assertNull(oneZero.fairClouds());
        oneZero.setFairClouds(FairClouds.DEFAULTS);
        assertNull(oneZero.fairClouds(), "nothing to change");
    }

    @Test
    void withNobodyRegisteredThereIsNoOwner() {
        assertEquals(null, SharedCloudSettings.owner());
        assertFalse(SharedCloudSettings.owns("almanac"));
    }
}
