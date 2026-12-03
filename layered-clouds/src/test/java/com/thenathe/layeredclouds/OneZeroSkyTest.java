package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A mod built against 1.0.0 makes its requests without the fair-weather settings, and on a newer library it must
 * draw the very sky it drew on 1.0.0. The fingerprint below was taken from the 1.0.0 field before the settings
 * existed: every level, near and far chunks, clear weather and a thunderstorm, at one to four levels.
 */
class OneZeroSkyTest {
    /** Measured on 1.0.0 (29fdd70). */
    private static final long ONE_ZERO_FINGERPRINT = -4942827102275398894L;

    @Test
    void theOneZeroSkyIsUnchanged() {
        assertEquals(ONE_ZERO_FINGERPRINT, fingerprint());
    }

    static long fingerprint() {
        long hash = 17L;
        List<LayeredWeather> skies = List.of(LayeredWeather.CLEAR, LayeredFieldTest.storm(300.0, -200.0, 900.0, true),
            LayeredWeather.of(0.6f, 0.5f, List.of()));
        for (LayeredWeather weather : skies) {
            for (int levels = 1; levels <= LayeredLevels.MOST_LEVELS; levels++) {
                LayeredField field = new LayeredField(LayeredField.skySeed(42L), levels, weather, new LayeredBodies(), 1);
                for (int grid = 0; grid < levels; grid++) {
                    for (int shift = 0; shift <= LayeredChunks.WIDEST_SHIFT; shift += 2) {
                        for (int chunk = 0; chunk < 4; chunk++) {
                            ChunkVoxels voxels = new ChunkVoxels();
                            field.sample(new ChunkKey(grid, shift, chunk % 2 - 1, chunk / 2 - 1), voxels);
                            for (int index = 0; index < voxels.low.length; index++) {
                                hash = hash * 31L + voxels.low[index];
                                hash = hash * 31L + voxels.high[index];
                                hash = hash * 31L + voxels.storm[index];
                            }
                        }
                    }
                }
            }
        }
        return hash;
    }
}
