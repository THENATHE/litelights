package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * The fill's shape round the player (the owner, 2026-12-12: "it does not predict all sides
 * equally"): a fill run as the planner hands it to its workers, with the camera still near the
 * world's origin, read in eight directions as it goes (FillShape).
 */
class FillShapeTest {
    private static final float FAR = 4096.0f;
    private static final float REACH = 65536.0f;
    private static final float MEDIUM = 256.0f;
    private static final double NEAR = 64.0 + 256.0;

    @Test
    void theShapeReadsAStoredSquareFromItsMiddle() {
        LongOpenHashSet stored = new LongOpenHashSet();
        stored.add(TileKey.of(5, 0, 0));
        FillShape.Reading reading = FillShape.measure(stored::contains, 512.0, 512.0, 4096.0, MEDIUM);
        assertEquals(512.0, reading.reach()[0], FillShape.STEP);
        assertEquals(512.0, reading.reach()[2], FillShape.STEP);
        assertEquals(512.0 * Math.sqrt(2.0), reading.reach()[1], FillShape.STEP);
        assertEquals(0.0, reading.detail()[0], 1.0e-9, "a level-5 tile is far coarser than Detail wants by the camera");
        assertEquals(0, FillShape.levelAt(100.0, MEDIUM));
        assertEquals(1, FillShape.levelAt(600.0, MEDIUM));
        assertEquals(3, FillShape.levelAt(2100.0, MEDIUM));
    }

    /** One reading of a simulated fill: the tiles made so far and the shape. */
    record Moment(int tiles, FillShape.Reading shape) {
    }

    static List<Moment> simulate(double cameraX, double cameraZ, int workers, int every, int stopAfter) {
        LongOpenHashSet done = new LongOpenHashSet();
        List<Moment> moments = new ArrayList<>();
        int tiles = 0;
        int nextReading = every;
        while (tiles < stopAfter) {
            FillPlan.Result plan = FillPlan.plan(done::contains, cameraX, cameraZ, FAR, REACH, MEDIUM, MEDIUM, NEAR);
            if (plan.tasks().isEmpty()) {
                break;
            }
            for (FillPlan.Task task : plan.tasks().subList(0, Math.min(workers, plan.tasks().size()))) {
                tiles += make(task, done);
            }
            if (tiles >= nextReading) {
                nextReading += every;
                moments.add(new Moment(tiles, FillShape.measure(done::contains, cameraX, cameraZ, REACH, MEDIUM)));
            }
        }
        return moments;
    }

    private static int make(FillPlan.Task task, LongOpenHashSet done) {
        if (!task.children()) {
            done.add(task.key());
            return 1;
        }
        int made = 0;
        for (int quadrant = 0; quadrant < 4; quadrant++) {
            long child = TileKey.child(task.key(), quadrant);
            done.add(child);
            made++;
            if ((task.withChildren() & 1 << quadrant) != 0) {
                for (int grandchild = 0; grandchild < 4; grandchild++) {
                    done.add(TileKey.child(child, grandchild));
                    made++;
                }
            }
        }
        return made;
    }

    /**
     * With the camera near the origin, across both zero lines, every reading of the fill out to
     * the Distance has the land reaching about as far in all eight directions: within one tile of
     * the first cover (1,024 blocks across at 4 km, so its diagonal), and at Detail's level within
     * 256 blocks, until the
     * first direction is done. A side left behind (a sign slip across a zero line, a quadrant
     * planned last) would leave one direction thousands of blocks short.
     */
    @Test
    void theFillGrowsEvenlyRoundTheCameraAcrossTheZeroLines() {
        for (double[] camera : new double[][] {{150.0, -100.0}, {-1500.0, -1500.0}, {1500.0, 1500.0}, {-40.0, 2600.0}}) {
            List<Moment> moments = simulate(camera[0], camera[1], 4, 500, 12000);
            assertTrue(moments.size() > 10, "the fill was read as it went");
            for (Moment moment : moments) {
                String where = String.format(Locale.ROOT, "camera %.0f %.0f after %d tiles: reach %s detail %s", camera[0], camera[1], moment.tiles(),
                    radii(moment.shape().reach()), radii(moment.shape().detail()));
                if (least(moment.shape().reach()) < FAR) {
                    assertTrue(moment.shape().reachSpread() <= TileKey.span(PredictedLand.topLevel(FAR)) * Math.sqrt(2.0) + FillShape.STEP, where);
                }
                if (most(moment.shape().detail()) < FAR - TileKey.span(PredictedLand.topLevel(FAR))) {
                    assertTrue(moment.shape().detailSpread() <= 256.0, where);
                }
            }
        }
    }

    /** For a look at the numbers: the shape of a fill near the origin as it goes (only printed). */
    @Test
    void printTheShapeOfAFillNearTheOrigin() {
        for (Moment moment : simulate(150.0, -100.0, 4, 1000, 30000)) {
            System.out.printf(Locale.ROOT, "tiles %5d  reach %s spread %.0f  detail %s spread %.0f%n", moment.tiles(), radii(moment.shape().reach()),
                moment.shape().reachSpread(), radii(moment.shape().detail()), moment.shape().detailSpread());
        }
    }

    private static double least(double[] radii) {
        double least = Double.MAX_VALUE;
        for (double radius : radii) {
            least = Math.min(least, radius);
        }
        return least;
    }

    private static double most(double[] radii) {
        double most = 0.0;
        for (double radius : radii) {
            most = Math.max(most, radius);
        }
        return most;
    }

    private static String radii(double[] radii) {
        StringBuilder text = new StringBuilder("[");
        for (double radius : radii) {
            text.append(String.format(Locale.ROOT, "%6.0f", radius));
        }
        return text.append(" ]").toString();
    }
}
