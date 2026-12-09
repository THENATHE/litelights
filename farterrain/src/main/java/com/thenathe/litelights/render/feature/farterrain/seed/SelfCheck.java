package com.thenathe.litelights.render.feature.farterrain.seed;

import net.minecraft.world.level.LevelHeightAccessor;
import org.jspecify.annotations.Nullable;

/**
 * Before predicting in single player, a dozen columns near the player and far out are predicted
 * the way coarse tiles predict them and asked of the world's own generator (its
 * {@code getBaseColumn}, which goes through the generator's own noise chunk). A mod that changes
 * the land through the generator's own methods, rather than through its data, shows up here as
 * heights that differ, and seed generation then stands down instead of drawing land that isn't the
 * world's (seedgen-techniques, speed item 5).
 *
 * <p>The generator's column is the noise alone, before the material rules; a few kinds of
 * ground the rules raise (the badlands' pillars, icebergs) stand over it, so a column is only
 * counted as otherwise when it is more than {@link #TOLERANCE} blocks off, and the check fails only
 * when more than {@link #ALLOWED_OTHERWISE} columns are.
 */
public final class SelfCheck {
    /** Where the columns stand, in blocks from the player, on noise-cell corners: four near, eight out to 3 km. */
    private static final int[][] PLACES = {
        {0, 0}, {48, -32}, {-96, 64}, {160, 144},
        {512, 0}, {0, -768}, {-1024, 512}, {1280, 1280},
        {-2048, -1536}, {2560, -2048}, {-3072, 2816}, {3072, 3072}
    };
    private static final int TOLERANCE = 1;
    private static final int ALLOWED_OTHERWISE = 2;
    /** The grid step the columns are sampled at: a coarse tile's, so they are found round their ground as those are. */
    private static final int STEP = 16;

    /**
     * @param checked   columns compared
     * @param otherwise columns more than {@link #TOLERANCE} blocks from the generator's
     * @param worstOff  the largest difference, in blocks
     * @param worstAt   where that was, as "x, z" from the player, or null if none was off
     */
    public record Result(int checked, int otherwise, int worstOff, @Nullable String worstAt) {
        public boolean passed() {
            return otherwise <= ALLOWED_OTHERWISE;
        }
    }

    private SelfCheck() {
    }

    /** The highest block that isn't air in a column, as a generator makes it. */
    interface GeneratedTop {
        int at(int blockX, int blockZ);
    }

    /** Runs the check round a block position; any thread, a few tens of milliseconds. */
    public static Result run(PredictionInputs inputs, int aroundX, int aroundZ) {
        LevelHeightAccessor heights = LevelHeightAccessor.create(inputs.generator().getMinY(), inputs.generator().getGenDepth());
        return run(inputs, aroundX, aroundZ,
            (blockX, blockZ) -> inputs.generator().getBaseColumn(blockX, blockZ, heights, inputs.randomState()).topBlockY());
    }

    static Result run(PredictionInputs inputs, int aroundX, int aroundZ, GeneratedTop generator) {
        int minY = inputs.generator().getMinY();
        int height = inputs.generator().getGenDepth();
        TerrainColumns columns = new TerrainColumns(inputs, minY, height);
        columns.surfaceSearch = true;
        int centreX = Math.floorDiv(aroundX, STEP) * STEP;
        int centreZ = Math.floorDiv(aroundZ, STEP) * STEP;
        int otherwise = 0;
        int worstOff = 0;
        String worstAt = null;
        for (int[] place : PLACES) {
            int blockX = centreX + place[0];
            int blockZ = centreZ + place[1];
            // Voxels of a block: the rules run as at full detail, and no neighbours are needed to know what shows.
            columns.sample(blockX, blockZ, 1, STEP, 1);
            int predicted = minY + columns.tops[0];
            int generated = generator.at(blockX, blockZ);
            int off = Math.abs(predicted - generated);
            if (off > TOLERANCE) {
                otherwise++;
            }
            if (off > worstOff) {
                worstOff = off;
                worstAt = place[0] + ", " + place[1];
            }
        }
        return new Result(PLACES.length, otherwise, worstOff, worstAt);
    }
}
