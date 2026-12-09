package com.thenathe.litelights.render.feature.farterrain.land;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongPredicate;

/**
 * What seed generation's fill wants predicted next round the camera, in the owner's order
 * (litelights-idea.md, notes from play 2026-12-04; DECISIONS, seedgen-124), worked out afresh at
 * every plan so it follows the player:
 *
 * <ol>
 * <li>the land near the camera, out to {@link PredictedLand#NEAR_RING_BLOCKS} past the render
 * distance, coarsest level first and then each finer one down to its own detail;</li>
 * <li>the coarsest pass alone over all the rest out to the Distance: the whole far distance at the
 * cover's level, then each finer level Detail Low draws;</li>
 * <li>far land is shown (Wait for detail lets go: {@link PredictedLand#firstSetBuilt});</li>
 * <li>the land out to the Distance refined to the Detail chosen, coarsest level first;</li>
 * <li>the land past the Distance, out to the First fill reach, coarsest level first: not drawn,
 * ready for travel or a longer Distance.</li>
 * </ol>
 *
 * Within a stage a level is finished before the next finer one starts, and the tiles of a level
 * go nearest first, so the fill grows outwards ring by ring instead of jumping about. The one
 * exception is kept from before: a level-2 tile's children whose own children the same stage
 * wants are made with them, from one sampling (PredictedLand.madeWithChildren), so full detail
 * near the camera arrives with the level over it. Keep refining's features and passes come after
 * the land out to the Distance and before the land past it ({@link PredictedLand#BEYOND_RANK}).
 *
 * <p>Pure, so the unit tests can run the fill without the game: {@code done} says which tiles exist.
 */
final class FillPlan {
    /** One step's priorities: a whole number per level a task makes, and the distance as the fraction. */
    static final int STEP_SPAN = TileKey.MAX_LEVEL + 2;

    /**
     * A task: a tile, or the four children of {@code key} when {@code children}, made at
     * {@code madeLevel}; {@code withChildren} marks children made with their own children too.
     */
    record Task(long key, boolean children, int step, int madeLevel, double distance, double priority, int withChildren, boolean refining) {
    }

    /** The tasks wanted, most urgent first, and whether the whole far distance has its cover yet. */
    record Result(List<Task> tasks, boolean covered) {
    }

    private final LongPredicate done;
    private final double cameraX;
    private final double cameraZ;
    private final float farDistance;
    private final float reach;
    private final float levelDistance;
    private final float plannedDistance;
    private final double nearRing;
    private final int top;
    private final List<Task> tasks = new ArrayList<>();

    private FillPlan(LongPredicate done, double cameraX, double cameraZ, float farDistance, float reach, float levelDistance, float plannedDistance,
                     double nearDistance) {
        this.done = done;
        this.cameraX = cameraX;
        this.cameraZ = cameraZ;
        this.farDistance = farDistance;
        this.reach = Math.max(reach, farDistance);
        this.levelDistance = levelDistance;
        this.plannedDistance = plannedDistance;
        this.nearRing = PredictedLand.nearRing(nearDistance);
        this.top = PredictedLand.topLevel(farDistance);
    }

    /**
     * The fill's tasks round the camera. {@code levelDistance} is Detail's, {@code plannedDistance}
     * the level distance land is wanted at out to the Distance (Detail's, or Keep refining's pass's),
     * {@code reach} how far the fill goes on past the Distance (the First fill row), and
     * {@code nearDistance} how far the near terrain reaches.
     */
    static Result plan(LongPredicate done, double cameraX, double cameraZ, float farDistance, float reach, float levelDistance, float plannedDistance,
                       double nearDistance) {
        FillPlan plan = new FillPlan(done, cameraX, cameraZ, farDistance, reach, levelDistance, plannedDistance, nearDistance);
        boolean covered = plan.planWithin();
        plan.planBeyond();
        plan.tasks.sort((a, b) -> Double.compare(a.priority(), b.priority()));
        return new Result(plan.tasks, covered);
    }

    /**
     * The order, lowest first: by stage; within one, the tiles a task makes coarsest level first;
     * within a level, nearest first. {@code reach} only scales the distance into a fraction.
     */
    static double priority(int step, int madeLevel, double distance, double reach) {
        return step * (double) STEP_SPAN + (TileKey.MAX_LEVEL - madeLevel) + Math.min(distance / (reach * 2.0), 0.999);
    }

    // --- Out to the Distance: stages 1, 2 and 4 ---

    private boolean planWithin() {
        int span = TileKey.span(top);
        int minX = (int) Math.floor((cameraX - farDistance) / span);
        int maxX = (int) Math.floor((cameraX + farDistance) / span);
        int minZ = (int) Math.floor((cameraZ - farDistance) / span);
        int maxZ = (int) Math.floor((cameraZ + farDistance) / span);
        boolean covered = true;
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                long key = TileKey.of(top, x, z);
                double distance = distance(key);
                if (distance > farDistance) {
                    continue;
                }
                if (!done.test(key)) {
                    covered = false;
                    int step = PredictedLand.stepOf(top, distance, true, nearRing);
                    tasks.add(new Task(key, false, step, top, distance, priority(step, top, distance, reach), 0, false));
                } else {
                    planChildren(key);
                }
            }
        }
        return covered;
    }

    private void planChildren(long key) {
        int level = TileKey.level(key);
        if (level == 0) {
            return;
        }
        double distance = distance(key);
        if (distance >= (double) plannedDistance * (1 << level)) {
            return;
        }
        if (!childrenDone(key)) {
            // Split only for a refining pass: Detail itself would leave this tile whole.
            boolean refining = distance >= (double) levelDistance * (1 << level);
            int step = refining ? PredictedLand.STEP_PASSES : PredictedLand.stepOf(level, distance, false, nearRing);
            int withChildren = level == 2 ? madeWithChildren(key, step) : 0;
            tasks.add(new Task(key, true, step, level - 1, distance, priority(step, level - 1, distance, reach), withChildren, refining));
            return;
        }
        for (int quadrant = 0; quadrant < 4; quadrant++) {
            long child = TileKey.child(key, quadrant);
            if (distance(child) <= farDistance) {
                planChildren(child);
            }
        }
    }

    /**
     * Of a level-2 tile's four children, those whose own children (full detail) the fill will want
     * in the same stage: they are made together, from one sampling of the child's square
     * (TerrainSampler.sampleWithChildren), a bit for each quadrant. The rest wait for their own turn.
     */
    private int madeWithChildren(long key, int step) {
        int quadrants = 0;
        for (int quadrant = 0; quadrant < 4; quadrant++) {
            double distance = distance(TileKey.child(key, quadrant));
            if (distance < plannedDistance * 2.0 && PredictedLand.stepOf(1, distance, false, nearRing) <= step) {
                quadrants |= 1 << quadrant;
            }
        }
        return quadrants;
    }

    // --- Past the Distance: stage 5 ---

    /**
     * The land past the Distance out to the reach, as Detail would draw it there: from the coarsest
     * level's tiles over the reach, a tile wholly past the Distance is wanted, and split as Detail
     * splits it. A tile reaching across the Distance belongs to the fill within it, or, above the
     * cover's level, isn't made at all; past it its parts are looked at one by one.
     */
    private void planBeyond() {
        if (reach <= farDistance) {
            return;
        }
        int span = TileKey.span(TileKey.MAX_LEVEL);
        int minX = (int) Math.floor((cameraX - reach) / span);
        int maxX = (int) Math.floor((cameraX + reach) / span);
        int minZ = (int) Math.floor((cameraZ - reach) / span);
        int maxZ = (int) Math.floor((cameraZ + reach) / span);
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                planAcross(TileKey.of(TileKey.MAX_LEVEL, x, z));
            }
        }
    }

    private void planAcross(long key) {
        double distance = distance(key);
        if (distance > reach || farthest(key) <= farDistance) {
            return;
        }
        int level = TileKey.level(key);
        if (distance > farDistance) {
            if (!done.test(key)) {
                tasks.add(new Task(key, false, PredictedLand.STEP_BEYOND, level, distance, priority(PredictedLand.BEYOND_RANK, level, distance, reach), 0, false));
            } else {
                planBeyondChildren(key);
            }
            return;
        }
        // Across the Distance. Above the cover's level such a tile isn't made; at it and below, the
        // fill within the Distance makes its children, and once it has, their parts past it are ours.
        boolean across = level > top || (done.test(key) && splits(key, distance) && childrenDone(key));
        if (across && level > 0) {
            for (int quadrant = 0; quadrant < 4; quadrant++) {
                planAcross(TileKey.child(key, quadrant));
            }
        }
    }

    private void planBeyondChildren(long key) {
        int level = TileKey.level(key);
        double distance = distance(key);
        if (!splits(key, distance)) {
            return;
        }
        if (!childrenDone(key)) {
            tasks.add(new Task(key, true, PredictedLand.STEP_BEYOND, level - 1, distance,
                priority(PredictedLand.BEYOND_RANK, level - 1, distance, reach), 0, false));
            return;
        }
        for (int quadrant = 0; quadrant < 4; quadrant++) {
            long child = TileKey.child(key, quadrant);
            if (distance(child) <= reach) {
                planBeyondChildren(child);
            }
        }
    }

    /** Whether Detail splits this tile: its children are the land's at its distance. */
    private boolean splits(long key, double distance) {
        int level = TileKey.level(key);
        return level > 0 && distance < (double) levelDistance * (1 << level);
    }

    private boolean childrenDone(long key) {
        for (int quadrant = 0; quadrant < 4; quadrant++) {
            if (!done.test(TileKey.child(key, quadrant))) {
                return false;
            }
        }
        return true;
    }

    /** From the camera to the tile's nearest point, across the ground. */
    private double distance(long key) {
        return nearest(key, cameraX, cameraZ);
    }

    private double farthest(long key) {
        return farthest(key, cameraX, cameraZ);
    }

    static double nearest(long key, double cameraX, double cameraZ) {
        int span = TileKey.span(TileKey.level(key));
        double dx = axis(cameraX, TileKey.originX(key), TileKey.originX(key) + span);
        double dz = axis(cameraZ, TileKey.originZ(key), TileKey.originZ(key) + span);
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** From the camera to the tile's farthest corner, across the ground. */
    static double farthest(long key, double cameraX, double cameraZ) {
        int span = TileKey.span(TileKey.level(key));
        double dx = Math.max(Math.abs(cameraX - TileKey.originX(key)), Math.abs(cameraX - (TileKey.originX(key) + span)));
        double dz = Math.max(Math.abs(cameraZ - TileKey.originZ(key)), Math.abs(cameraZ - (TileKey.originZ(key) + span)));
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static double axis(double camera, double low, double high) {
        return camera < low ? low - camera : camera > high ? camera - high : 0.0;
    }
}
