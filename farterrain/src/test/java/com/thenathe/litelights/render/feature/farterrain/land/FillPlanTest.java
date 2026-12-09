package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The fill's build order (FillPlan; litelights-idea.md, notes from play 2026-12-04), run as the
 * planner runs it with the camera still: the most urgent task taken, its tiles made, the plan
 * worked out again, until nothing is wanted. The order the tasks came in is then checked against
 * the owner's five stages.
 */
class FillPlanTest {
    private static final float FAR = 4096.0f;
    private static final float REACH = 16384.0f;
    private static final float MEDIUM = 256.0f;
    private static final double NEAR = 192.0;

    /** What one simulated fill did: the tasks in the order taken, and whether the first set was built before each. */
    private record Run(List<FillPlan.Task> taken, List<Boolean> firstSetBefore, LongOpenHashSet done) {
    }

    private static Run fill(float reach, float levelDistance) {
        return fill(0.0, 0.0, reach, levelDistance);
    }

    private static Run fill(double cameraX, double cameraZ, float reach, float levelDistance) {
        LongOpenHashSet done = new LongOpenHashSet();
        List<FillPlan.Task> taken = new ArrayList<>();
        List<Boolean> firstSetBefore = new ArrayList<>();
        while (true) {
            FillPlan.Result plan = FillPlan.plan(done::contains, cameraX, cameraZ, FAR, reach, levelDistance, levelDistance, NEAR);
            if (plan.tasks().isEmpty()) {
                return new Run(taken, firstSetBefore, done);
            }
            FillPlan.Task next = plan.tasks().getFirst();
            FillProgress.Reading reading = FillProgress.measure(done::contains, cameraX, cameraZ, FAR, reach, levelDistance, NEAR);
            firstSetBefore.add(PredictedLand.firstSetBuilt(reading));
            taken.add(next);
            make(next, done);
            assertTrue(taken.size() < 100_000, "the fill ends");
        }
    }

    /** The tiles a task makes, as PredictedLand.predict makes them. */
    private static void make(FillPlan.Task task, LongOpenHashSet done) {
        if (!task.children()) {
            done.add(task.key());
            return;
        }
        for (int quadrant = 0; quadrant < 4; quadrant++) {
            long child = TileKey.child(task.key(), quadrant);
            done.add(child);
            if ((task.withChildren() & 1 << quadrant) != 0) {
                for (int grandchild = 0; grandchild < 4; grandchild++) {
                    done.add(TileKey.child(child, grandchild));
                }
            }
        }
    }

    @Test
    void theStagesComeInTheOwnersOrderCoarsestFirstAndNearestFirst() {
        assertInOrder(fill(REACH, MEDIUM));
    }

    @Test
    void theOrderHoldsAtUltraWithTheCameraBetweenTiles() {
        Run run = fill(1000.5, -2999.5, 8192.0f, 1024.0f);
        assertInOrder(run);
        for (int i = 0; i < run.taken().size(); i++) {
            assertEquals(run.taken().get(i).step() > PredictedLand.STEP_COARSE, run.firstSetBefore().get(i), "task " + i);
        }
    }

    private static void assertInOrder(Run run) {
        List<FillPlan.Task> taken = run.taken();
        assertFalse(taken.isEmpty());
        boolean[] seen = new boolean[PredictedLand.FILL_STEPS];
        for (int i = 1; i < taken.size(); i++) {
            FillPlan.Task before = taken.get(i - 1);
            FillPlan.Task task = taken.get(i);
            seen[task.step()] = true;
            assertTrue(task.step() >= before.step(), "stage " + task.step() + " after stage " + before.step() + " at task " + i);
            if (task.step() == before.step()) {
                assertTrue(task.madeLevel() <= before.madeLevel(),
                    "within stage " + task.step() + ", level " + task.madeLevel() + " after level " + before.madeLevel() + " at task " + i);
                if (task.madeLevel() == before.madeLevel()) {
                    assertTrue(task.distance() >= before.distance() - 1.0e-6,
                        "within a level, " + task.distance() + " blocks out after " + before.distance() + " at task " + i);
                }
            }
        }
        for (int step = PredictedLand.STEP_NEAR; step <= PredictedLand.STEP_BEYOND; step++) {
            assertTrue(seen[step] || taken.getFirst().step() == step, "stage " + step + " has tasks");
        }
    }

    @Test
    void farLandShowsExactlyWhenTheFirstTwoStagesAreDone() {
        Run run = fill(REACH, MEDIUM);
        for (int i = 0; i < run.taken().size(); i++) {
            boolean firstTwoLeft = run.taken().get(i).step() <= PredictedLand.STEP_COARSE;
            assertEquals(!firstTwoLeft, run.firstSetBefore().get(i), "task " + i + " in stage " + run.taken().get(i).step());
        }
    }

    @Test
    void theLandPastTheDistanceIsWithinTheReachAndNeverDrawnLand() {
        Run run = fill(REACH, MEDIUM);
        int beyond = 0;
        for (FillPlan.Task task : run.taken()) {
            if (task.step() == PredictedLand.STEP_BEYOND) {
                beyond++;
                assertTrue(task.distance() > FAR && task.distance() <= REACH, task.distance() + " blocks out");
            } else {
                assertTrue(task.distance() <= FAR, "stage " + task.step() + " at " + task.distance() + " blocks out");
            }
        }
        assertTrue(beyond > 0);
        FillProgress.Reading reading = FillProgress.measure(run.done()::contains, 0.0, 0.0, FAR, REACH, MEDIUM, NEAR);
        assertTrue(reading.complete(), "the walk counts what the plan makes");
        for (int step = PredictedLand.STEP_NEAR; step <= PredictedLand.STEP_BEYOND; step++) {
            assertEquals(1.0, reading.steps().share(step), 1.0e-9, "stage " + step);
        }
    }

    @Test
    void withNoReachPastTheDistanceTheFillIsAsBefore() {
        Run run = fill(FAR, MEDIUM);
        for (FillPlan.Task task : run.taken()) {
            assertTrue(task.step() < PredictedLand.STEP_BEYOND, "nothing past the Distance");
        }
        Run further = fill(REACH, MEDIUM);
        List<Long> within = further.taken().stream().filter(task -> task.step() < PredictedLand.STEP_BEYOND).map(FillPlan.Task::key).toList();
        assertEquals(run.taken().stream().map(FillPlan.Task::key).toList(), within, "the land drawn is made in the same order whatever the reach");
    }

    @Test
    void theWalkFollowsTheStagesAsTheyGo() {
        LongOpenHashSet done = new LongOpenHashSet();
        FillProgress.Reading empty = FillProgress.measure(done::contains, 0.0, 0.0, FAR, REACH, MEDIUM, NEAR);
        assertEquals(PredictedLand.STEP_NEAR, empty.steps().nextStep());
        assertTrue(empty.steps().tiles()[PredictedLand.STEP_BEYOND] > 0, "the land past the Distance is wanted from the start");
        // The plan's next task is the walk's next step, all the way through.
        while (true) {
            FillPlan.Result plan = FillPlan.plan(done::contains, 0.0, 0.0, FAR, REACH, MEDIUM, MEDIUM, NEAR);
            if (plan.tasks().isEmpty()) {
                break;
            }
            FillProgress.Reading reading = FillProgress.measure(done::contains, 0.0, 0.0, FAR, REACH, MEDIUM, NEAR);
            assertEquals(plan.tasks().getFirst().step(), reading.steps().nextStep());
            make(plan.tasks().getFirst(), done);
        }
    }

    @Test
    void theStagesRankAboveLevelsAndLevelsAboveDistance() {
        double reach = FarLandSettings.FARTHEST_FILL_BLOCKS;
        assertTrue(FillPlan.priority(PredictedLand.STEP_NEAR, 0, 600.0, reach) < FillPlan.priority(PredictedLand.STEP_COARSE, 7, 0.0, reach));
        assertTrue(FillPlan.priority(PredictedLand.STEP_REFINE, 5, reach, reach) < FillPlan.priority(PredictedLand.STEP_REFINE, 4, 0.0, reach),
            "a coarser level first, however far");
        assertTrue(FillPlan.priority(PredictedLand.STEP_BEYOND, 0, reach, reach) < FillPlan.priority(PredictedLand.STEP_FEATURES, 1, 0.0, reach));
        assertTrue(FillPlan.priority(PredictedLand.STEP_FEATURES, 1, 2048.0, reach) < FillPlan.priority(PredictedLand.STEP_PASSES, 7, 0.0, reach),
            "features before the passes");
    }
}
