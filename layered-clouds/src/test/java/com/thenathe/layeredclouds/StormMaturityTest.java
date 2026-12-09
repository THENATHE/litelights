package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A storm's domes since 1.5.0: towers over a broad base whose height follows the storm's maturity, leaning downwind,
 * a weak edge losing its towers first, and a mature thunderstorm's anvil spreading downwind; still one piece and the
 * same in every run.
 */
class StormMaturityTest {
    private static final long SEED = 0x57A7E5L;
    private static final int CELL = LayeredLevels.grid(0).cell();
    private static final double EAST = 0.0;
    private static final double WEST = Math.PI;

    @Test
    void aDomeComesOutTheSameEveryTime() {
        for (int i = 0; i < 20; i++) {
            LayeredBodies.Body first = dome(i, 1.0f, i / 20.0, i * 0.7);
            LayeredBodies.Body again = dome(i, 1.0f, i / 20.0, i * 0.7);
            assertEquals(first.minX(), again.minX());
            assertEquals(first.minZ(), again.minZ());
            assertArrayEquals(first.low(), again.low(), "dome " + i);
            assertArrayEquals(first.high(), again.high(), "dome " + i);
        }
    }

    @Test
    void aMatureStormStandsTallerThanAYoungOne() {
        double young = 0.0;
        double mature = 0.0;
        int least = Integer.MAX_VALUE;
        int most = 0;
        for (int i = 0; i < 200; i++) {
            young += top(dome(i, 1.0f, 0.1, WEST));
            int matureTop = top(dome(i, 1.0f, 0.9, WEST));
            mature += matureTop;
            least = Math.min(least, matureTop);
            most = Math.max(most, matureTop);
        }
        assertTrue(mature > young * 1.25, young / 200 + " then " + mature / 200 + " steps");
        // Uneven: the domes of a full-grown storm still differ.
        assertTrue(most > least * 1.4, least + " to " + most + " steps");
    }

    @Test
    void theTowersOfOneDomeStandAtDifferentHeights() {
        int uneven = 0;
        for (int i = 0; i < 100; i++) {
            LayeredBodies.Body dome = dome(i, 0.5f, 0.5, WEST);
            int topSteps = top(dome);
            // From the side: the dome's top seen along x, column by column across z. A skyline of towers rises and falls.
            int[] skyline = new int[dome.depth()];
            for (int z = 0; z < dome.depth(); z++) {
                for (int x = 0; x < dome.width(); x++) {
                    int index = x + z * dome.width();
                    skyline[z] = Math.max(skyline[z], StepBits.highest(dome.low()[index], dome.high()[index]) + 1);
                }
            }
            int peaks = 0;
            for (int z = 2; z < skyline.length - 2; z++) {
                boolean peak = skyline[z] >= skyline[z - 1] && skyline[z] >= skyline[z + 1] && skyline[z] > skyline[z - 2]
                    && skyline[z] > skyline[z + 2];
                peaks += peak && skyline[z] > topSteps / 2 ? 1 : 0;
            }
            uneven += peaks >= 2 ? 1 : 0;
        }
        assertTrue(uneven > 40, uneven + " of 100 domes show two towers or more from the side");
    }

    @Test
    void aWeakEdgeLosesItsTowersFirst() {
        double weak = 0.0;
        double core = 0.0;
        for (int i = 0; i < 200; i++) {
            weak += top(dome(i, 0.2f, 0.5, WEST));
            core += top(dome(i, 0.5f, 0.5, WEST));
        }
        // The lift alone makes a weak edge's domes about 0.78 as tall; without their towers they stand much lower.
        assertTrue(weak < core * 0.6, weak / 200 + " then " + core / 200 + " steps");
    }

    @Test
    void theTowersLeanDownwind() {
        double lean = 0.0;
        for (int i = 0; i < 60; i++) {
            lean += upperShift(dome(i, 0.5f, 0.6, EAST), EAST) - upperShift(dome(i, 0.5f, 0.6, WEST), EAST);
        }
        assertTrue(lean / 60 > CELL * 2.0, "the upper part leans " + lean / 60 + " blocks further downwind");
    }

    @Test
    void aMatureThunderstormSpreadsAnAnvilDownwind() {
        int anvils = 0;
        for (int i = 0; i < 60; i++) {
            double wind = i * 0.4;
            LayeredBodies.Body dome = dome(i, 1.0f, 0.95, wind);
            List<double[]> hanging = hanging(dome);
            if (hanging.isEmpty()) {
                continue;
            }
            anvils++;
            int topSteps = top(dome);
            double middleX = 0.0;
            double middleZ = 0.0;
            for (double[] column : hanging) {
                middleX += column[0];
                middleZ += column[1];
                assertTrue(column[2] >= topSteps / 2, "dome " + i + " hangs low");
            }
            middleX /= hanging.size();
            middleZ /= hanging.size();
            double[] floor = floorMiddle(dome);
            double downwind = (middleX - floor[0]) * Math.cos(wind) + (middleZ - floor[1]) * Math.sin(wind);
            assertTrue(downwind > 0.0, "dome " + i + "'s anvil reaches upwind");
        }
        assertTrue(anvils > 45, anvils + " of 60 mature thunderstorms spread an anvil");
        // A rain storm's domes and a young thunderstorm's spread none.
        for (int i = 0; i < 60; i++) {
            assertTrue(hanging(dome(i, 0.5f, 0.95, WEST)).isEmpty(), "rain dome " + i);
            assertTrue(hanging(dome(i, 1.0f, 0.1, WEST)).isEmpty(), "young dome " + i);
        }
    }

    @Test
    void theSkysDomesFollowItsMaturityAndTheWind() {
        LayeredWeather storm = LayeredWeather.of(0.0f, 0.0f, List.of(new LayeredWeather.StormArea(3L, 0.0, 0.0, 0.0, 3_000.0, 3_000.0,
            0.6, 1.0, 1.0f, 1.0f, true, List.of())));
        LayeredBodies bodies = new LayeredBodies();
        LayeredWeather.Sample scratch = new LayeredWeather.Sample();
        FairClouds fair = FairClouds.ONE_FOUR_DEFAULTS;
        FairAmounts amounts = FairAmounts.of(fair, 4);
        ClearPatches clear = ClearPatches.of(SEED, fair);
        int differ = 0;
        int domes = 0;
        for (int x = -3; x <= 3; x++) {
            for (int z = -3; z <= 3; z++) {
                LayeredBodies.Body west = bodies.get(SEED, true, x, z, storm, 4, 1, scratch, fair, amounts, clear, HorizonThinning.NONE);
                LayeredBodies.Body east = bodies.get(SEED, true, x, z, storm.withWind(1.0, 0.0), 4, 1, scratch, fair, amounts, clear,
                    HorizonThinning.NONE);
                if (west == null) {
                    continue;
                }
                domes++;
                LayeredBodies.Body again = bodies.get(SEED, true, x, z, storm, 4, 1, scratch, fair, amounts, clear, HorizonThinning.NONE);
                assertTrue(west == again, "a dome is kept and handed out again");
                differ += upperShift(east, EAST) > upperShift(west, EAST) ? 1 : 0;
            }
        }
        assertTrue(domes > 20 && differ > domes * 0.8, differ + " of " + domes + " domes lean the new way");
    }

    private static LayeredBodies.Body dome(int i, float lift, double maturity, double downwind) {
        return LayeredBodies.makeDome(LayeredNoise.hash(SEED, i), (i % 7) * 500.0, (i / 7) * 500.0, lift, lift, 4, maturity, downwind);
    }

    /** How far the middle of a dome's upper part (past half its height) is from its floor's middle, along a heading. */
    private static double upperShift(LayeredBodies.Body dome, double heading) {
        int half = top(dome) / 2;
        double upperX = 0.0;
        double upperZ = 0.0;
        int upper = 0;
        for (int z = 0; z < dome.depth(); z++) {
            for (int x = 0; x < dome.width(); x++) {
                int index = x + z * dome.width();
                if (StepBits.has(dome.low()[index], dome.high()[index], 0)
                    && StepBits.highest(dome.low()[index], dome.high()[index]) >= half) {
                    upperX += x;
                    upperZ += z;
                    upper++;
                }
            }
        }
        double[] floor = floorMiddle(dome);
        double dx = (upperX / upper + dome.minX() + 0.5) * CELL - floor[0];
        double dz = (upperZ / upper + dome.minZ() + 0.5) * CELL - floor[1];
        return dx * Math.cos(heading) + dz * Math.sin(heading);
    }

    private static double[] floorMiddle(LayeredBodies.Body dome) {
        double sumX = 0.0;
        double sumZ = 0.0;
        int count = 0;
        for (int z = 0; z < dome.depth(); z++) {
            for (int x = 0; x < dome.width(); x++) {
                int index = x + z * dome.width();
                if (StepBits.has(dome.low()[index], dome.high()[index], 0)) {
                    sumX += x;
                    sumZ += z;
                    count++;
                }
            }
        }
        return new double[] {(sumX / count + dome.minX() + 0.5) * CELL, (sumZ / count + dome.minZ() + 0.5) * CELL};
    }

    /** The columns that do not stand on the floor, as {x, z, lowest step}, x and z in blocks. */
    private static List<double[]> hanging(LayeredBodies.Body dome) {
        List<double[]> found = new ArrayList<>();
        for (int z = 0; z < dome.depth(); z++) {
            for (int x = 0; x < dome.width(); x++) {
                int index = x + z * dome.width();
                long low = dome.low()[index];
                long high = dome.high()[index];
                if ((low | high) != 0L && !StepBits.has(low, high, 0)) {
                    found.add(new double[] {(dome.minX() + x + 0.5) * CELL, (dome.minZ() + z + 0.5) * CELL, lowest(low, high)});
                }
            }
        }
        return found;
    }

    static int lowest(long low, long high) {
        return low != 0L ? Long.numberOfTrailingZeros(low) : 64 + Long.numberOfTrailingZeros(high);
    }

    private static int top(LayeredBodies.Body body) {
        int top = 0;
        for (int index = 0; index < body.low().length; index++) {
            top = Math.max(top, StepBits.highest(body.low()[index], body.high()[index]) + 1);
        }
        return top;
    }
}
