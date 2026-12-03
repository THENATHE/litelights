package com.thenathe.litelights.render.feature.water;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The shore field's texels for a few made-up windows (a coast, a lake, an inland forest with no
 * water, scattered posts and unknown columns), against what 1.1.9 worked out for them: the field's
 * speed-ups must not change a single texel.
 */
class ShoreFieldSameOutputTest {
    private static final int N = ShoreField.SIZE;
    private static final double SEA = 62.0 + 8.0 / 9.0;

    static int[] window(long seed, int kind) {
        Random random = new Random(seed);
        int[] columns = new int[N * N];
        byte[] kinds = new byte[N * N];
        int ocean = OceanColumns.OCEAN_BIOME | OceanColumns.STILL | OceanColumns.SCANNED;
        for (int z = 0; z < N; z++) {
            for (int x = 0; x < N; x++) {
                boolean water = switch (kind) {
                    case 0 -> x + z / 3 + random.nextInt(5) > 280;
                    case 1 -> (x - 120) * (x - 120) + (z - 90) * (z - 90) < 900 + random.nextInt(60);
                    case 2 -> false;
                    default -> random.nextInt(7) == 0 || x > 200;
                };
                boolean unknown = kind == 3 && random.nextInt(11) == 0 || kind == 2 && z > 230;
                int i = x + z * N;
                if (unknown) {
                    columns[i] = 0;
                } else if (water) {
                    columns[i] = FluidColumnGrid.column(SEA, -64, 60 + random.nextInt(4), false, random.nextInt(40) == 0, false, false);
                    kinds[i] = (byte) (kind == 1 ? OceanColumns.STILL | OceanColumns.SCANNED : random.nextInt(9) == 0 ? OceanColumns.SCANNED : ocean);
                } else {
                    columns[i] = FluidColumnGrid.column(Double.NaN, -64, 61 + random.nextInt(5), false, false, false, false);
                }
            }
        }
        int[] texels = new int[N * N];
        new ShoreField().compute(columns, kinds, texels);
        return texels;
    }

    @Test
    void theTexelsAreAsBefore() {
        long[] expected = {EXPECTED_0, EXPECTED_1, EXPECTED_2, EXPECTED_3};
        for (int kind = 0; kind < 4; kind++) {
            assertEquals(expected[kind], Arrays.hashCode(window(17 + kind, kind)) & 0xFFFFFFFFL, "window " + kind);
        }
    }

    private static final long EXPECTED_0 = 1690409773L;
    private static final long EXPECTED_1 = 495296396L;
    private static final long EXPECTED_2 = 1378099201L;
    private static final long EXPECTED_3 = 823911766L;
}
