package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A mod built against 1.0.0 or 1.1.0 draws its fair-weather sky on a newer library exactly as it did. The fingerprints
 * below were taken from 1.1.0's field, whose fair weather was 1.0.0's: every level, near and far chunks, a clear sky
 * and vanilla's overcast, at one to four levels, with 1.0.0's settings and 1.1.0's defaults. The clouds a storm raises
 * were reshaped in 1.2.0 (towers into domes) for every caller, at the user's word, so skies with storms are not pinned.
 * Settings with 1.3.0's or 1.4.0's meaning draw 1.0.0's sky too at 1.0.0's values with no clear patches, so 1.2.1's sky can
 * still be chosen. A mod built against 1.3.0 keeps its fair-weather sky on a newer library: its defaults and its rows at
 * their most are pinned as 1.3.0 drew them.
 */
class OneZeroSkyTest {
    /** Measured on 1.1.0 (88c35cb), with 1.0.0's settings. */
    private static final long FAIR_FINGERPRINT = 2620723487836028094L;
    /** The same with 1.1.0's default fair-weather settings. */
    private static final long DEFAULTS_FINGERPRINT = -1603580717707623543L;
    /** Measured on 1.3.0 (e2b436c), with its defaults ({@link FairClouds#ONE_THREE_DEFAULTS}). */
    private static final long ONE_THREE_DEFAULTS_FINGERPRINT = 2078496523012210782L;
    /** The same with every row at its most: 200 %, not shared, 300 %, 100 %, 80 % and Clear patches 100 %. */
    private static final long ONE_THREE_MOST_FINGERPRINT = 8903608922394323252L;

    @Test
    void theFairWeatherSkyIsUnchanged() {
        List<LayeredWeather> fair = List.of(LayeredWeather.CLEAR, LayeredWeather.of(0.6f, 0.5f, List.of()));
        assertEquals(FAIR_FINGERPRINT, fingerprint(fair, FairClouds.AS_ONE_ZERO));
        assertEquals(DEFAULTS_FINGERPRINT, fingerprint(fair, FairClouds.DEFAULTS));
        assertEquals(FAIR_FINGERPRINT, fingerprint(fair, new FairClouds(50, false, 100, 0, 20, 0)));
        assertEquals(FAIR_FINGERPRINT, fingerprint(fair, new FairClouds(50, false, 100, 0, 20, 0).withShapes(FairClouds.Shapes.ONE_FOUR)));
    }

    @Test
    void aOneThreeModsSkyIsUnchanged() {
        List<LayeredWeather> fair = List.of(LayeredWeather.CLEAR, LayeredWeather.of(0.6f, 0.5f, List.of()));
        assertEquals(ONE_THREE_DEFAULTS_FINGERPRINT, fingerprint(fair, FairClouds.ONE_THREE_DEFAULTS));
        assertEquals(ONE_THREE_MOST_FINGERPRINT, fingerprint(fair, new FairClouds(200, false, 300, 100, 80, 100)));
    }

    static long fingerprint(List<LayeredWeather> skies, FairClouds fairClouds) {
        long hash = 17L;
        for (LayeredWeather weather : skies) {
            for (int levels = 1; levels <= LayeredLevels.MOST_LEVELS; levels++) {
                LayeredField field = new LayeredField(LayeredField.skySeed(42L), levels, weather, new LayeredBodies(), 1, fairClouds);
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
