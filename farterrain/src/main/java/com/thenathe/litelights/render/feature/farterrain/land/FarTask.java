package com.thenathe.litelights.render.feature.farterrain.land;

/**
 * Work for far terrain's background threads (the Background threads row), soonest first: meshes
 * by their tiles' urgency, and after every mesh waiting, seed generation's predictions
 * ({@link #PREDICTIONS}), so drawing what is known never waits on guessing more.
 *
 * <p>The two are kept apart by rank rather than by adding a large number to the predictions'
 * priorities (1.3.2 added 10^12, which rounds a prediction's priority to about a ten-thousandth:
 * enough for tiles of one level, whose distances differ by far more, but a rule that only held by
 * that margin).
 */
abstract class FarTask implements Runnable, Comparable<FarTask> {
    /** Meshes, and the stores' own work. */
    static final int MESHES = 0;
    /** Seed generation's predictions, behind every mesh. */
    static final int PREDICTIONS = 1;

    private final int rank;
    private final double priority;

    FarTask(double priority) {
        this(MESHES, priority);
    }

    FarTask(int rank, double priority) {
        this.rank = rank;
        this.priority = priority;
    }

    @Override
    public int compareTo(FarTask other) {
        if (rank != other.rank) {
            return Integer.compare(rank, other.rank);
        }
        return Double.compare(priority, other.priority);
    }
}
