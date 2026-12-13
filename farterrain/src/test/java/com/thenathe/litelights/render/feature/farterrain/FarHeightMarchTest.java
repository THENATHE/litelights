package com.thenathe.litelights.render.feature.farterrain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Advanced far shadows' heightfield march (far_shadow.fsh, lite_far_height_visibility), repeated in
 * Java with float arithmetic: the march as it was up to 1.3.3, reading every texel, against the
 * march that skips a texel whose ray clears its chunk's highest column and stops once clear of the
 * highest land of all. Over many rays across rough land the two must give the same visibility,
 * bit for bit, and the second must read fewer texels.
 */
class FarHeightMarchTest {
    private static final int SIZE = 512;
    private static final int STEPS = 40;
    private static final float MARCH = 384.0f;
    private static final float FLOOR = -64.0f;

    /** A rough land: rolling hills, a few tall spikes, some columns never seen (0). */
    private static int[][] land(long seed) {
        Random random = new Random(seed);
        int[][] heights = new int[SIZE][SIZE];
        double phaseX = random.nextDouble() * 10.0;
        double phaseZ = random.nextDouble() * 10.0;
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                double hills = 40.0 * Math.sin(x / 37.0 + phaseX) * Math.cos(z / 29.0 + phaseZ) + 20.0 * Math.sin((x + z) / 11.0);
                heights[z][x] = (int) (64.0 - FLOOR + hills + random.nextInt(3));
            }
        }
        for (int spike = 0; spike < 30; spike++) {
            int x = random.nextInt(SIZE - 8);
            int z = random.nextInt(SIZE - 8);
            int top = 160 + random.nextInt(120);
            for (int dz = 0; dz < 4; dz++) {
                for (int dx = 0; dx < 4; dx++) {
                    heights[z + dz][x + dx] = top;
                }
            }
        }
        for (int hole = 0; hole < 20; hole++) {
            int x = random.nextInt(SIZE - 32);
            int z = random.nextInt(SIZE - 32);
            for (int dz = 0; dz < 32; dz++) {
                for (int dx = 0; dx < 32; dx++) {
                    heights[z + dz][x + dx] = 0;
                }
            }
        }
        return heights;
    }

    private static int[][] chunkMaxima(int[][] heights) {
        int[][] maxima = new int[SIZE / 16][SIZE / 16];
        for (int z = 0; z < SIZE; z++) {
            for (int x = 0; x < SIZE; x++) {
                maxima[z >> 4][x >> 4] = Math.max(maxima[z >> 4][x >> 4], heights[z][x]);
            }
        }
        return maxima;
    }

    private static int highest(int[][] heights) {
        int most = 0;
        for (int[] row : heights) {
            for (int height : row) {
                most = Math.max(most, height);
            }
        }
        return most;
    }

    private static float smoothstep(float edge0, float edge1, float x) {
        float t = Math.clamp((x - edge0) / (edge1 - edge0), 0.0f, 1.0f);
        return t * t * (3.0f - 2.0f * t);
    }

    private static boolean clearAbove(float top, float startHeight, float rise, float from, float to) {
        float slope = rise - 0.04f;
        return startHeight - top + slope * from >= 0.0f && startHeight - top + slope * to >= 0.0f;
    }

    private record Result(float visibility, int reads) {
    }

    private static Result march(int[][] heights, int[][] maxima, int highest, float worldX, float worldY, float worldZ,
                                float headingX, float headingZ, float rise, boolean skipping) {
        float step = 1.0f;
        float travelled = 1.5f;
        float clearance = 1.0e9f;
        float startHeight = worldY + 0.6f;
        float highestTop = FLOOR + highest;
        int cellX = Integer.MAX_VALUE;
        int cellZ = Integer.MAX_VALUE;
        float cellTop = 0.0f;
        int reads = 0;
        for (int i = 0; i < STEPS && travelled < MARCH; i++) {
            if (skipping && clearAbove(highestTop, startHeight, rise, travelled, MARCH)) {
                break;
            }
            float columnX = worldX + headingX * travelled;
            float columnZ = worldZ + headingZ * travelled;
            int blockX = (int) Math.floor(columnX);
            int blockZ = (int) Math.floor(columnZ);
            if (skipping && (blockX >> 4 != cellX || blockZ >> 4 != cellZ)) {
                cellX = blockX >> 4;
                cellZ = blockZ >> 4;
                cellTop = maxima[cellZ & (SIZE / 16 - 1)][cellX & (SIZE / 16 - 1)];
                reads++;
            }
            boolean clearOfCell = skipping && (cellTop < 0.5f || clearAbove(FLOOR + cellTop, startHeight, rise, travelled, travelled));
            if (!clearOfCell) {
                float stored = heights[blockZ & (SIZE - 1)][blockX & (SIZE - 1)];
                reads++;
                if (stored > 0.5f) {
                    float top = FLOOR + stored;
                    float rayHeight = worldY + 0.6f + rise * travelled;
                    clearance = Math.min(clearance, (rayHeight - top) / travelled);
                }
            }
            step *= 1.1f;
            travelled += step;
        }
        return new Result(smoothstep(-0.01f, 0.03f, clearance), reads);
    }

    @Test
    void skippingGivesTheSameShadowsWithFewerReads() {
        Random random = new Random(1347);
        long readsBefore = 0;
        long readsAfter = 0;
        int shaded = 0;
        int rays = 0;
        for (long seed = 1; seed <= 4; seed++) {
            int[][] heights = land(seed);
            int[][] maxima = chunkMaxima(heights);
            int highest = highest(heights);
            for (int ray = 0; ray < 20_000; ray++) {
                float x = random.nextFloat() * SIZE * 4.0f - SIZE * 2.0f;
                float z = random.nextFloat() * SIZE * 4.0f - SIZE * 2.0f;
                int ground = heights[(int) Math.floor(z) & (SIZE - 1)][(int) Math.floor(x) & (SIZE - 1)];
                float y = FLOOR + ground;
                float angle = random.nextFloat() * 6.2831853f;
                // Suns from a degree above the horizon to high in the sky.
                float elevation = (float) Math.toRadians(1.0 + random.nextFloat() * 70.0);
                float rise = (float) Math.tan(elevation);
                Result before = march(heights, maxima, highest, x, y, z, (float) Math.cos(angle), (float) Math.sin(angle), rise, false);
                Result after = march(heights, maxima, highest, x, y, z, (float) Math.cos(angle), (float) Math.sin(angle), rise, true);
                assertEquals(Float.floatToIntBits(before.visibility()), Float.floatToIntBits(after.visibility()),
                    "visibility at " + x + ", " + y + ", " + z + " toward " + angle + " at rise " + rise);
                readsBefore += before.reads();
                readsAfter += after.reads();
                shaded += before.visibility() < 1.0f ? 1 : 0;
                rays++;
            }
        }
        assertTrue(shaded > rays / 20, "the land shades enough rays to mean something: " + shaded + " of " + rays);
        System.out.println("FarHeightMarchTest: " + rays + " rays, " + shaded + " shaded, texel reads " + readsBefore + " before, " + readsAfter + " after");
        assertTrue(readsAfter < readsBefore * 0.8, "reads " + readsBefore + " before, " + readsAfter + " after");
    }

    @Test
    void theHighestTexelIsNeverBelowAnySlot() {
        FarHeightfield.Highest highest = new FarHeightfield.Highest(16);
        highest.note(3, (char) 200);
        highest.note(5, (char) 120);
        assertEquals(200, highest.get());
        highest.note(3, (char) 50);
        assertEquals(120, highest.get(), "the slot that held the highest came down");
        // Each slot's own value is kept, for writing a slot with its neighbour in the pair.
        assertEquals(50, highest.slot(3));
        assertEquals(0, highest.slot(2));
        highest.note(5, (char) 0);
        highest.note(9, (char) 65535);
        assertEquals(65535, highest.get(), "unsigned: the top of the range is the highest");
        highest.clear();
        assertEquals(0, highest.get());
    }

    @Test
    void aSlotsHighestTexelIsReadUnsigned() {
        ByteBuffer texels = ByteBuffer.allocate(512).order(ByteOrder.LITTLE_ENDIAN);
        texels.putShort(10 * 2, (short) 300);
        texels.putShort(200 * 2, (short) 40000);
        assertEquals(40000, FarHeightfield.slotHighest(texels));
        assertEquals(0, FarHeightfield.slotHighest(ByteBuffer.allocate(512)));
    }
}
