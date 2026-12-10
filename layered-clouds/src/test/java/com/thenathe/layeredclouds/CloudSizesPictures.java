package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * Pictures of the rounded sky at the defaults from above, drawn only when asked for ({@code -Playeredclouds.preview=<folder>}),
 * to compare the cloud sizes of one version with another's: the low level alone over 3 km, two blocks a pixel, brighter
 * the thicker each column; and every level over 6 km, four blocks a pixel, each level a tint, the lower drawn over the
 * higher as seen from below.
 */
class CloudSizesPictures {
    private static final int SKY = 0x3060A0;
    private static final int[] TINTS = {0xFFFFFF, 0xE8E0A0, 0xA8E0B0, 0xE8B0C8};

    @Test
    void pictures() throws IOException {
        String folder = System.getProperty("layeredclouds.preview", "");
        assumeTrue(!folder.isBlank());
        new File(folder).mkdirs();
        LayeredField field = new LayeredField(LayeredField.skySeed(1_000L), 4, LayeredWeather.CLEAR, new LayeredBodies(), 1,
            FairClouds.ONE_FOUR_DEFAULTS);
        ImageIO.write(lowLevel(field, 3_072, 2), "png", new File(folder, "sizes-low-level.png"));
        ImageIO.write(everyLevel(field, 6_144, 4), "png", new File(folder, "sizes-every-level.png"));
    }

    private static BufferedImage lowLevel(LayeredField field, int blocks, int perPixel) {
        int size = blocks / perPixel;
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        int[][] thickness = columns(field, 0, blocks);
        int cell = LayeredLevels.grid(0).cell();
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int steps = thickness[y * perPixel / cell][x * perPixel / cell];
                int colour = SKY;
                if (steps > 0) {
                    int shade = Math.min(255, 120 + steps * 12);
                    colour = shade << 16 | shade << 8 | shade;
                }
                image.setRGB(x, y, colour);
            }
        }
        return image;
    }

    private static BufferedImage everyLevel(LayeredField field, int blocks, int perPixel) {
        int size = blocks / perPixel;
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                image.setRGB(x, y, SKY);
            }
        }
        for (int grid = LayeredLevels.MOST_LEVELS - 1; grid >= 0; grid--) {
            int cell = LayeredLevels.grid(grid).cell();
            int[][] thickness = columns(field, grid, blocks);
            for (int y = 0; y < size; y++) {
                for (int x = 0; x < size; x++) {
                    if (thickness[y * perPixel / cell][x * perPixel / cell] > 0) {
                        image.setRGB(x, y, TINTS[grid]);
                    }
                }
            }
        }
        return image;
    }

    /** Each column's thickness in steps over a square from the origin, {@code blocks} on a side. */
    private static int[][] columns(LayeredField field, int grid, int blocks) {
        int cell = LayeredLevels.grid(grid).cell();
        int chunks = (blocks + cell * ChunkKey.CELLS - 1) / (cell * ChunkKey.CELLS);
        int span = chunks * ChunkKey.CELLS;
        int[][] thickness = new int[span][span];
        for (int chunk = 0; chunk < chunks * chunks; chunk++) {
            ChunkVoxels voxels = new ChunkVoxels();
            field.sample(new ChunkKey(grid, 0, chunk % chunks, chunk / chunks), voxels);
            for (int z = 0; z < ChunkKey.CELLS; z++) {
                for (int x = 0; x < ChunkKey.CELLS; x++) {
                    int steps = 0;
                    for (int step = 0; step < StepBits.STEPS; step++) {
                        steps += voxels.solid(x, step, z) ? 1 : 0;
                    }
                    thickness[chunk / chunks * ChunkKey.CELLS + z][chunk % chunks * ChunkKey.CELLS + x] = steps;
                }
            }
        }
        return thickness;
    }
}
