package com.thenathe.litelights.render.feature.water;

import org.joml.Vector4fc;

/**
 * Which cells of an 8 by 8 grid over the block atlas hold part of a fluid or ice sprite, as 64 bits
 * (bit {@code y * 8 + x}). The water hook tests a fragment's cell before the dozen sprite rectangles
 * (shaders/include/water/uniforms.glsl, {@code lite_maybe_fluid_sprite}): most of the atlas holds
 * none of them, so most terrain is told "not water, lava or ice" in one bit test. A cell is marked
 * when a rectangle reaches into it at all, so the test never says no to a texel a rectangle holds.
 */
final class FluidSpriteCells {
    static final int GRID = 8;

    private FluidSpriteCells() {
    }

    /** The cells the rectangles (u0, v0, u1, v1 in atlas coordinates) reach; one off the atlas (2, 2, 2, 2) reaches none. */
    static long of(Vector4fc... rects) {
        long cells = 0L;
        for (Vector4fc rect : rects) {
            float u0 = Math.min(rect.x(), rect.z());
            float v0 = Math.min(rect.y(), rect.w());
            float u1 = Math.max(rect.x(), rect.z());
            float v1 = Math.max(rect.y(), rect.w());
            if (u0 >= 1.0f || v0 >= 1.0f || u1 < 0.0f || v1 < 0.0f) {
                continue;
            }
            for (int y = cell(v0); y <= cell(v1); y++) {
                for (int x = cell(u0); x <= cell(u1); x++) {
                    cells |= 1L << (y * GRID + x);
                }
            }
        }
        return cells;
    }

    private static int cell(float coordinate) {
        return Math.clamp((int) Math.floor(coordinate * GRID), 0, GRID - 1);
    }
}
