package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * Pictures of the Layered field, drawn only when asked for ({@code -Playeredclouds.preview=<folder>}):
 * the low grid from above (brighter for taller columns) over 2 km in fair weather and round a
 * thunderstorm, and a side slice through the tallest column of each (heights drawn twice as tall).
 */
class LayeredFieldPictures {
    @Test
    void pictures() throws IOException {
        String folder = System.getProperty("layeredclouds.preview", "");
        assumeTrue(!folder.isBlank());
        new File(folder).mkdirs();
        draw(folder, "layered-fair", LayeredWeather.CLEAR);
        draw(folder, "layered-storm", LayeredFieldTest.storm(0.0, 0.0, 700.0, true));
    }

    private static void draw(String folder, String name, LayeredWeather weather) throws IOException {
        LayeredField field = new LayeredField(LayeredField.skySeed(42L), 4, weather, new LayeredBodies(), 1);
        int chunks = 8;
        int size = chunks * ChunkKey.CELLS;
        int[][] top = new int[size][size];
        long[][] low = new long[size][size];
        long[][] high = new long[size][size];
        for (int cz = 0; cz < chunks; cz++) {
            for (int cx = 0; cx < chunks; cx++) {
                ChunkVoxels voxels = new ChunkVoxels();
                field.sample(new ChunkKey(0, 0, cx - chunks / 2, cz - chunks / 2), voxels);
                for (int z = 0; z < ChunkKey.CELLS; z++) {
                    for (int x = 0; x < ChunkKey.CELLS; x++) {
                        int index = ChunkVoxels.index(x, z);
                        int gx = cx * ChunkKey.CELLS + x;
                        int gz = cz * ChunkKey.CELLS + z;
                        top[gx][gz] = voxels.highest(x, z);
                        low[gx][gz] = voxels.low[index];
                        high[gx][gz] = voxels.high[index];
                    }
                }
            }
        }
        BufferedImage above = new BufferedImage(size * 2, size * 2, BufferedImage.TYPE_INT_RGB);
        int tallestX = 0;
        int tallestZ = 0;
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                int rgb = 0x3060A0;
                if (top[x][z] >= 0) {
                    int shade = 90 + Math.min(165, top[x][z] * 4);
                    rgb = shade << 16 | shade << 8 | shade;
                }
                if (top[x][z] > top[tallestX][tallestZ]) {
                    tallestX = x;
                    tallestZ = z;
                }
                for (int dy = 0; dy < 2; dy++) {
                    for (int dx = 0; dx < 2; dx++) {
                        above.setRGB(x * 2 + dx, z * 2 + dy, rgb);
                    }
                }
            }
        }
        ImageIO.write(above, "png", new File(folder, name + "-above.png"));
        // A slice along x through the tallest column: each box 8 wide, each step 4 tall (doubled).
        int steps = 96;
        BufferedImage side = new BufferedImage(size * 2, steps * 2, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < size; x++) {
            for (int step = 0; step < steps; step++) {
                boolean in = StepBits.has(low[x][tallestZ], high[x][tallestZ], step);
                int rgb = in ? 0xE8E8E8 : 0x3060A0;
                for (int dy = 0; dy < 2; dy++) {
                    for (int dx = 0; dx < 2; dx++) {
                        side.setRGB(x * 2 + dx, (steps - 1 - step) * 2 + dy, rgb);
                    }
                }
            }
        }
        ImageIO.write(side, "png", new File(folder, name + "-side.png"));
    }
}
