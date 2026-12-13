package com.thenathe.litelights.render.feature.weather.snow;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jspecify.annotations.Nullable;

/**
 * Shapes for the visual snow where a block's outline isn't what is drawn (visual-snow-120): an
 * unlit campfire's four logs (its outline is one slab), an open fence gate's posts and swung
 * leaves (its outline stays shut), and a standing sign's board, facing one of the four ways (its
 * outline is a post). Boxes in blocks, six numbers each, as {@link SnowSurfaces#ofBoxes} takes them.
 */
final class DrawnShapes {
    private static final double P = 1.0 / 16.0;

    private DrawnShapes() {
    }

    /** The boxes drawn for this state, or null to take its outline. */
    static double @Nullable [] boxes(BlockState state, Block block) {
        if (block instanceof CampfireBlock) {
            return campfire(state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH).getAxis());
        }
        if (block instanceof FenceGateBlock && state.getValueOrElse(BlockStateProperties.OPEN, false)) {
            return openGate(state.getValueOrElse(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH),
                state.getValueOrElse(BlockStateProperties.IN_WALL, false));
        }
        if (block instanceof StandingSignBlock) {
            return signBoard(state.getValueOrElse(BlockStateProperties.ROTATION_16, 0));
        }
        return null;
    }

    /** Two logs on the ground and two crossing them on top; along the facing's axis below. */
    static double[] campfire(Direction.Axis facing) {
        double[] alongZ = {
            1 * P, 0, 0, 5 * P, 4 * P, 1, 11 * P, 0, 0, 15 * P, 4 * P, 1,
            0, 3 * P, 1 * P, 1, 7 * P, 5 * P, 0, 3 * P, 11 * P, 1, 7 * P, 15 * P,
        };
        return facing == Direction.Axis.Z ? alongZ : swapXZ(alongZ);
    }

    /**
     * The two posts, and the two leaves swung inward from them toward the gate's facing: a gate opens
     * away from whoever opens it, and its facing is set to the way they look (the game's open gate
     * model has its leaves to the south for a gate facing south).
     */
    static double[] openGate(Direction facing, boolean inWall) {
        double drop = inWall ? 3 * P : 0;
        double[] facingNorth = {
            0, 5 * P - drop, 7 * P, 2 * P, 1 - drop, 9 * P, 14 * P, 5 * P - drop, 7 * P, 1, 1 - drop, 9 * P,
            0, 6 * P - drop, 1 * P, 2 * P, 15 * P - drop, 7 * P, 14 * P, 6 * P - drop, 1 * P, 1, 15 * P - drop, 7 * P,
        };
        return rotated(facingNorth, facing);
    }

    /** The board, a block wide and a little thick, for the four square rotations; null for the slanted ones. */
    static double @Nullable [] signBoard(int rotation) {
        if (rotation % 4 != 0) {
            return null;
        }
        double[] alongX = {0, 8 * P, 7 * P, 1, 1, 9 * P};
        return rotation % 8 == 0 ? alongX : swapXZ(alongX);
    }

    private static double[] rotated(double[] facingNorth, Direction facing) {
        return switch (facing) {
            case SOUTH -> mirrorZ(facingNorth);
            case EAST -> mirrorX(swapXZ(facingNorth));
            case WEST -> swapXZ(facingNorth);
            default -> facingNorth;
        };
    }

    private static double[] swapXZ(double[] boxes) {
        double[] out = boxes.clone();
        for (int i = 0; i < boxes.length; i += 6) {
            out[i] = boxes[i + 2];
            out[i + 2] = boxes[i];
            out[i + 3] = boxes[i + 5];
            out[i + 5] = boxes[i + 3];
        }
        return out;
    }

    private static double[] mirrorZ(double[] boxes) {
        double[] out = boxes.clone();
        for (int i = 0; i < boxes.length; i += 6) {
            out[i + 2] = 1 - boxes[i + 5];
            out[i + 5] = 1 - boxes[i + 2];
        }
        return out;
    }

    private static double[] mirrorX(double[] boxes) {
        double[] out = boxes.clone();
        for (int i = 0; i < boxes.length; i += 6) {
            out[i] = 1 - boxes[i + 3];
            out[i + 3] = 1 - boxes[i];
        }
        return out;
    }
}
