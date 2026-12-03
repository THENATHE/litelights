package com.thenathe.litelights.farterrain.api;

import net.minecraft.world.level.block.state.BlockState;

/**
 * A square of land being predicted from the seed, every block column of it, for a
 * {@link PredictionProvider} to add to. Coordinates are the world's; writes outside the square are
 * dropped. Only valid during the call it is handed to.
 */
public interface PredictedSquare {
    String dimension();

    long seed();

    int minX();

    int minZ();

    /** Block columns across, in x and in z. */
    int size();

    int minY();

    int height();

    BlockState getBlock(int x, int y, int z);

    void setBlock(int x, int y, int z, BlockState state);

    /** The height of the column's highest block that isn't air, or {@link #minY()} - 1 where it has none. */
    int topY(int x, int z);
}
