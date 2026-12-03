package com.thenathe.litelights.render.feature.farterrain.seed;

import com.thenathe.litelights.farterrain.api.PredictedSquare;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** A square of predicted columns as other mods' prediction providers see it (far terrain's API). */
final class ColumnsSquare implements PredictedSquare {
    private final TerrainColumns columns;
    private final PredictionInputs inputs;

    ColumnsSquare(TerrainColumns columns, PredictionInputs inputs) {
        this.columns = columns;
        this.inputs = inputs;
    }

    private int column(int x, int z) {
        int dx = x - columns.originX;
        int dz = z - columns.originZ;
        return dx < 0 || dz < 0 || dx >= columns.size || dz >= columns.size ? -1 : dx + dz * columns.size;
    }

    @Override
    public String dimension() {
        return inputs.dimension();
    }

    @Override
    public long seed() {
        return inputs.seed();
    }

    @Override
    public int minX() {
        return columns.originX;
    }

    @Override
    public int minZ() {
        return columns.originZ;
    }

    @Override
    public int size() {
        return columns.size;
    }

    @Override
    public int minY() {
        return columns.minY();
    }

    @Override
    public int height() {
        return columns.height();
    }

    @Override
    public BlockState getBlock(int x, int y, int z) {
        int column = column(x, z);
        int row = y - columns.minY();
        if (column < 0 || row < 0 || row >= columns.height()) {
            return Blocks.AIR.defaultBlockState();
        }
        BlockState state = columns.columns[column][row];
        return state == null ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override
    public void setBlock(int x, int y, int z, BlockState state) {
        int column = column(x, z);
        int row = y - columns.minY();
        if (column >= 0 && row >= 0 && row < columns.height() && state != null) {
            columns.columns[column][row] = state;
            if (!state.isAir() && row > columns.tops[column]) {
                columns.tops[column] = row;
            }
        }
    }

    @Override
    public int topY(int x, int z) {
        int column = column(x, z);
        return column < 0 ? columns.minY() - 1 : columns.minY() + columns.tops[column];
    }
}
