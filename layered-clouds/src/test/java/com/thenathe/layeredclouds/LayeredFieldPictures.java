package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * Pictures of the Layered field, drawn only when asked for ({@code -Playeredclouds.preview=<folder>}):
 * the low grid from above (brighter for taller columns) over 2 km in fair weather and round a
 * thunderstorm, and a side slice through the tallest column of each (heights drawn twice as tall);
 * then, for 1.0.0's sky, the defaults and a few fair-weather settings, every level from above over
 * 4 km (each level a colour, the low level's height as brightness) and a slice through the tallest
 * column, with each level's cover printed; then 1.3.0's defaults and Clear patches over 16 km, to see
 * the clearings, with the share of the sky open through every level printed.
 */
class LayeredFieldPictures {
    private static final int SIDE_STEPS = 128;

    @Test
    void pictures() throws IOException {
        String folder = System.getProperty("layeredclouds.preview", "");
        assumeTrue(!folder.isBlank());
        new File(folder).mkdirs();
        draw(folder, "layered-fair", LayeredWeather.CLEAR);
        draw(folder, "layered-storm", LayeredFieldTest.storm(0.0, 0.0, 700.0, true));
        draw(folder, "layered-rain", LayeredFieldTest.storm(0.0, 0.0, 700.0, false));

        Map<String, FairClouds> settings = new LinkedHashMap<>();
        settings.put("one-zero", FairClouds.AS_ONE_ZERO);
        settings.put("defaults", FairClouds.DEFAULTS);
        settings.put("density-200-shared", FairClouds.DEFAULTS.withDensity(200));
        settings.put("density-50-unshared", FairClouds.DEFAULTS.withShareDensity(false).withDensity(50));
        settings.put("variation-0", FairClouds.DEFAULTS.withVariation(0));
        settings.put("variation-100", FairClouds.DEFAULTS.withVariation(100));
        settings.put("largest-100", FairClouds.DEFAULTS.withLargest(100));
        settings.put("largest-300", FairClouds.DEFAULTS.withLargest(300));
        settings.put("tall-0", FairClouds.DEFAULTS.withTall(0));
        settings.put("tall-80", FairClouds.DEFAULTS.withTall(80));
        for (Map.Entry<String, FairClouds> entry : settings.entrySet()) {
            drawLevels(folder, "fair-" + entry.getKey(), entry.getValue(), 4);
        }
        drawLevels(folder, "fair-defaults-1-level", FairClouds.DEFAULTS, 1);

        Map<String, FairClouds> oneThree = new LinkedHashMap<>();
        oneThree.put("one-three-no-patches", FairClouds.ONE_THREE_DEFAULTS.withClearPatches(0));
        oneThree.put("one-three-defaults", FairClouds.ONE_THREE_DEFAULTS);
        oneThree.put("one-three-largest-300", FairClouds.ONE_THREE_DEFAULTS.withLargest(300));
        oneThree.put("one-three-tall-80", FairClouds.ONE_THREE_DEFAULTS.withTall(80));
        for (Map.Entry<String, FairClouds> entry : oneThree.entrySet()) {
            drawLevels(folder, "fair-" + entry.getKey(), entry.getValue(), 4);
        }
        drawWide(folder, "wide-1-2-defaults", FairClouds.DEFAULTS);
        for (int clear : new int[] {0, 30, 60, 100}) {
            drawWide(folder, "wide-clear-" + clear, FairClouds.ONE_THREE_DEFAULTS.withClearPatches(clear));
        }
    }

    /**
     * Every level from above over 16 km at 16 blocks a pixel, each sampled in boxes about a pixel wide, coloured as in
     * {@link #drawLevels}; prints the share of the picture with no cloud on any level.
     */
    private static void drawWide(String folder, String name, FairClouds fair) throws IOException {
        LayeredField field = new LayeredField(LayeredField.skySeed(42L), 4, LayeredWeather.CLEAR, new LayeredBodies(), 1, fair);
        int blocks = 16_384;
        int pixel = 16;
        int size = blocks / pixel;
        int[] tints = {0, 0xE8E0A0, 0xA8E0B0, 0xE8B0C8};
        BufferedImage above = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        fill(above, 0, 0, size, 0x3060A0);
        boolean[][] clouded = new boolean[size][size];
        for (int grid = LayeredLevels.MOST_LEVELS - 1; grid >= 0; grid--) {
            int cell = LayeredLevels.grid(grid).cell();
            int shift = 0;
            while (cell << (shift + 1) <= pixel) {
                shift++;
            }
            int box = cell << shift;
            int chunks = (int) Math.ceil(blocks / (double) (ChunkKey.CELLS * box));
            for (int cz = 0; cz < chunks; cz++) {
                for (int cx = 0; cx < chunks; cx++) {
                    ChunkKey key = new ChunkKey(grid, shift, cx - chunks / 2, cz - chunks / 2);
                    ChunkVoxels voxels = new ChunkVoxels();
                    field.sample(key, voxels);
                    for (int z = 0; z < ChunkKey.CELLS; z++) {
                        for (int x = 0; x < ChunkKey.CELLS; x++) {
                            if (!voxels.anyIn(x, z)) {
                                continue;
                            }
                            int rgb = tints[grid];
                            if (grid == 0) {
                                int shade = 110 + Math.min(145, voxels.highest(x, z) * 3);
                                rgb = shade << 16 | shade << 8 | shade;
                            }
                            int fromX = (int) Math.floor((key.minX() + x * box + blocks / 2.0) / pixel);
                            int fromZ = (int) Math.floor((key.minZ() + z * box + blocks / 2.0) / pixel);
                            int width = Math.max(1, box / pixel);
                            fill(above, fromX, fromZ, width, rgb);
                            for (int dz = 0; dz < width; dz++) {
                                for (int dx = 0; dx < width; dx++) {
                                    if (fromX + dx >= 0 && fromZ + dz >= 0 && fromX + dx < size && fromZ + dz < size) {
                                        clouded[fromX + dx][fromZ + dz] = true;
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        int open = 0;
        for (boolean[] column : clouded) {
            for (boolean cloud : column) {
                open += cloud ? 0 : 1;
            }
        }
        System.out.printf(Locale.ROOT, "%s: %.3f of the sky open through every level%n", name, open / (double) (size * size));
        ImageIO.write(above, "png", new File(folder, name + "-above.png"));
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
        ImageIO.write(slice(low, high, tallestZ, size), "png", new File(folder, name + "-side.png"));
    }

    /**
     * Every level shown from above over 4 km at 4 blocks a pixel: the low level grey to white by height, the middle
     * level pale yellow, the high level pale green, the top level pale pink, each drawn over the ones above it.
     */
    private static void drawLevels(String folder, String name, FairClouds fair, int levels) throws IOException {
        LayeredField field = new LayeredField(LayeredField.skySeed(42L), levels, LayeredWeather.CLEAR, new LayeredBodies(), 1, fair);
        int blocks = 4_096;
        int pixel = 4;
        int size = blocks / pixel;
        int[] tints = {0, 0xE8E0A0, 0xA8E0B0, 0xE8B0C8};
        BufferedImage above = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < size; x++) {
            for (int z = 0; z < size; z++) {
                above.setRGB(x, z, 0x3060A0);
            }
        }
        StringBuilder covers = new StringBuilder();
        int lowCells = blocks / LayeredLevels.grid(0).cell();
        long[][] low = new long[lowCells][lowCells];
        long[][] high = new long[lowCells][lowCells];
        int tallestX = 0;
        int tallestZ = 0;
        int tallest = -1;
        for (int grid = levels - 1; grid >= 0; grid--) {
            int cell = LayeredLevels.grid(grid).cell();
            int cells = blocks / cell;
            int chunks = cells / ChunkKey.CELLS;
            int clouded = 0;
            for (int cz = 0; cz < chunks; cz++) {
                for (int cx = 0; cx < chunks; cx++) {
                    ChunkVoxels voxels = new ChunkVoxels();
                    field.sample(new ChunkKey(grid, 0, cx - chunks / 2, cz - chunks / 2), voxels);
                    for (int z = 0; z < ChunkKey.CELLS; z++) {
                        for (int x = 0; x < ChunkKey.CELLS; x++) {
                            if (!voxels.anyIn(x, z)) {
                                continue;
                            }
                            clouded++;
                            int cellX = cx * ChunkKey.CELLS + x;
                            int cellZ = cz * ChunkKey.CELLS + z;
                            int rgb = tints[grid];
                            if (grid == 0) {
                                int top = voxels.highest(x, z);
                                int shade = 110 + Math.min(145, top * 3);
                                rgb = shade << 16 | shade << 8 | shade;
                                int index = ChunkVoxels.index(x, z);
                                low[cellX][cellZ] = voxels.low[index];
                                high[cellX][cellZ] = voxels.high[index];
                                if (top > tallest) {
                                    tallest = top;
                                    tallestX = cellX;
                                    tallestZ = cellZ;
                                }
                            }
                            fill(above, cellX * cell / pixel, cellZ * cell / pixel, Math.max(1, cell / pixel), rgb);
                        }
                    }
                }
            }
            covers.insert(0, String.format(Locale.ROOT, " level %d %.3f", grid + 1, clouded / (double) (cells * cells)));
        }
        System.out.println(name + ":" + covers + ", tallest step " + tallest + " at " + tallestX + "," + tallestZ);
        ImageIO.write(above, "png", new File(folder, name + "-above.png"));
        ImageIO.write(slice(low, high, tallestZ, lowCells), "png", new File(folder, name + "-side.png"));
    }

    private static void fill(BufferedImage image, int fromX, int fromZ, int width, int rgb) {
        for (int z = fromZ; z < Math.min(image.getHeight(), fromZ + width); z++) {
            for (int x = fromX; x < Math.min(image.getWidth(), fromX + width); x++) {
                image.setRGB(x, z, rgb);
            }
        }
    }

    /** A slice along x through one row of the low grid: each box 8 wide, each step 4 tall (drawn doubled). */
    private static BufferedImage slice(long[][] low, long[][] high, int row, int size) {
        BufferedImage side = new BufferedImage(size * 2, SIDE_STEPS * 2, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < size; x++) {
            for (int step = 0; step < SIDE_STEPS; step++) {
                boolean in = StepBits.has(low[x][row], high[x][row], step);
                int rgb = in ? 0xE8E8E8 : 0x3060A0;
                for (int dy = 0; dy < 2; dy++) {
                    for (int dx = 0; dx < 2; dx++) {
                        side.setRGB(x * 2 + dx, (SIDE_STEPS - 1 - step) * 2 + dy, rgb);
                    }
                }
            }
        }
        return side;
    }
}
