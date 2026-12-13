package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * Pictures of single fair-weather bodies and of a patch of every level, drawn as shaded boxes from the side and a
 * little above, only when asked for ({@code -Playeredclouds.preview=<folder>}): each with 1.3.0's shapes on the left
 * and 1.4.0's rounded ones on the right, so the two can be judged side by side.
 */
class LayeredBodyPictures {
    private static final long SEED = LayeredField.skySeed(42L);
    /** The view: turned this far round the vertical and tipped this far down, in radians. */
    private static final double YAW = 0.6;
    private static final double PITCH = 0.3;
    private static final int SKY = 0x5B8BC8;

    @Test
    void pictures() throws IOException {
        String folder = System.getProperty("layeredclouds.preview", "");
        assumeTrue(!folder.isBlank());
        new File(folder).mkdirs();
        FairClouds before = FairClouds.ONE_THREE_DEFAULTS;
        FairClouds after = FairClouds.ONE_FOUR_DEFAULTS;
        // The tallest few of many bodies, and a few heaps and clumps, by their rank.
        List<Integer> tall = tallest(before, 6);
        for (int i = 0; i < tall.size(); i++) {
            pair(folder, "body-tall-" + i, tall.get(i), before, after);
        }
        int heaps = 0;
        int clumps = 0;
        for (int i = 0; i < 400 && (heaps < 4 || clumps < 4); i++) {
            long hash = LayeredNoise.hash(SEED, i);
            double kind = firstDraw(hash);
            if (kind >= LayeredBodies.CLUMPS_BELOW && kind < LayeredBodies.TALL_FROM && heaps < 4) {
                pair(folder, "body-heap-" + heaps++, i, before, after);
            } else if (kind < LayeredBodies.CLUMPS_BELOW && kind > 0.4 && clumps < 4) {
                pair(folder, "body-clump-" + clumps++, i, before, after);
            }
        }
        // Since 1.5.0: a storm's domes, a rain core's beside a mature thunderstorm's, the wind blowing toward +x.
        for (int i = 0; i < 4; i++) {
            long hash = LayeredNoise.hash(SEED, 900 + i);
            LayeredBodies.Body rain = LayeredBodies.makeDome(hash, 0.0, 0.0, 0.5f, 0.5f, 4, 0.3 + i * 0.2, 0.0);
            LayeredBodies.Body thunder = LayeredBodies.makeDome(hash, 0.0, 0.0, 1.0f, 1.0f, 4, 0.6 + i * 0.12, 0.0);
            ImageIO.write(sideBySide(render(rain), render(thunder)), "png", new File(folder, "storm-" + i + ".png"));
            ImageIO.write(sideBySide(boxes(rain).above(), boxes(thunder).above()), "png", new File(folder, "storm-" + i + "-above.png"));
        }
        ImageIO.write(sideBySide(level(before, 0).render(), level(after, 0).render()), "png", new File(folder, "level-1.png"));
        for (int grid = 1; grid < LayeredLevels.MOST_LEVELS; grid++) {
            ImageIO.write(sideBySide(level(before, grid).render(), level(after, grid).render()), "png",
                new File(folder, "level-" + (grid + 1) + ".png"));
            ImageIO.write(sideBySide(level(before, grid).above(), level(after, grid).above()), "png",
                new File(folder, "level-" + (grid + 1) + "-above.png"));
        }
    }

    private static void pair(String folder, String name, int index, FairClouds before, FairClouds after) throws IOException {
        BufferedImage left = render(body(index, before));
        BufferedImage right = render(body(index, after));
        ImageIO.write(sideBySide(left, right), "png", new File(folder, name + ".png"));
    }

    private static LayeredBodies.Body body(int index, FairClouds fair) {
        return LayeredBodies.make(LayeredNoise.hash(SEED, index), false, 0.0, 0.0, 0.0f, 0.0f, 4, fair);
    }

    private static double firstDraw(long hash) {
        return LayeredNoise.unit(LayeredNoise.mix(hash + 0x9E3779B97F4A7C15L));
    }

    /** The indices of the {@code count} tallest of 600 bodies. */
    private static List<Integer> tallest(FairClouds fair, int count) {
        Integer[] indices = new Integer[600];
        int[] heights = new int[600];
        for (int i = 0; i < indices.length; i++) {
            indices[i] = i;
            LayeredBodies.Body body = body(i, fair);
            for (int column = 0; column < body.low().length; column++) {
                heights[i] = Math.max(heights[i], StepBits.highest(body.low()[column], body.high()[column]));
            }
        }
        Arrays.sort(indices, (a, b) -> Integer.compare(heights[b], heights[a]));
        return Arrays.asList(indices).subList(0, count);
    }

    private static BufferedImage render(LayeredBodies.Body body) {
        return boxes(body).render();
    }

    static Boxes boxes(LayeredBodies.Body body) {
        Boxes boxes = new Boxes(body.width(), body.depth(), LayeredLevels.grid(0).cell(), LayeredLevels.STEP);
        for (int z = 0; z < body.depth(); z++) {
            for (int x = 0; x < body.width(); x++) {
                int index = x + z * body.width();
                for (int step = 0; step < StepBits.STEPS; step++) {
                    if (StepBits.has(body.low()[index], body.high()[index], step)) {
                        boxes.set(x, step, z);
                    }
                }
            }
        }
        return boxes;
    }

    /** A patch of one level's flat clouds, {@link #LEVEL_CHUNKS} chunks square. */
    private static Boxes level(FairClouds fair, int grid) {
        LayeredField field = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1, fair);
        LayeredLevels.Grid level = LayeredLevels.grid(grid);
        Boxes boxes = new Boxes(ChunkKey.CELLS * LEVEL_CHUNKS, ChunkKey.CELLS * LEVEL_CHUNKS, level.cell(), LayeredLevels.STEP);
        for (int chunk = 0; chunk < LEVEL_CHUNKS * LEVEL_CHUNKS; chunk++) {
            int chunkX = chunk % LEVEL_CHUNKS;
            int chunkZ = chunk / LEVEL_CHUNKS;
            ChunkVoxels voxels = new ChunkVoxels();
            field.sample(new ChunkKey(grid, 0, chunkX, chunkZ), voxels);
            for (int z = 0; z < ChunkKey.CELLS; z++) {
                for (int x = 0; x < ChunkKey.CELLS; x++) {
                    for (int step = 0; step < level.steps(); step++) {
                        if (voxels.solid(x, step, z)) {
                            boxes.set(x + chunkX * ChunkKey.CELLS, step, z + chunkZ * ChunkKey.CELLS);
                        }
                    }
                }
            }
        }
        return boxes;
    }

    private static final int LEVEL_CHUNKS = 3;

    static BufferedImage sideBySide(BufferedImage left, BufferedImage right) {
        int width = left.getWidth() + right.getWidth() + 8;
        int height = Math.max(left.getHeight(), right.getHeight());
        BufferedImage both = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                both.setRGB(x, y, 0x202020);
            }
        }
        both.getGraphics().drawImage(left, 0, height - left.getHeight(), null);
        both.getGraphics().drawImage(right, left.getWidth() + 8, height - right.getHeight(), null);
        return both;
    }

    /** Boxes on a grid, drawn with a depth buffer as flat-shaded faces, one block a pixel. */
    static final class Boxes {
        private final int width;
        private final int depth;
        private final int cell;
        private final int step;
        private final boolean[] solid;

        Boxes(int width, int depth, int cell, int step) {
            this.width = width;
            this.depth = depth;
            this.cell = cell;
            this.step = step;
            solid = new boolean[width * depth * StepBits.STEPS];
        }

        void set(int x, int y, int z) {
            solid[x + width * (z + depth * y)] = true;
        }

        boolean at(int x, int y, int z) {
            return x >= 0 && z >= 0 && y >= 0 && x < width && z < depth && y < StepBits.STEPS && solid[x + width * (z + depth * y)];
        }

        /** From straight above, three pixels a box, brighter for thicker columns. */
        BufferedImage above() {
            BufferedImage image = new BufferedImage(width * 3, depth * 3, BufferedImage.TYPE_INT_RGB);
            for (int z = 0; z < depth; z++) {
                for (int x = 0; x < width; x++) {
                    int count = 0;
                    for (int y = 0; y < StepBits.STEPS; y++) {
                        count += at(x, y, z) ? 1 : 0;
                    }
                    int shade = count == 0 ? -1 : Math.min(255, 170 + count * 40);
                    int rgb = shade < 0 ? SKY : shade << 16 | shade << 8 | shade;
                    for (int dz = 0; dz < 3; dz++) {
                        for (int dx = 0; dx < 3; dx++) {
                            image.setRGB(x * 3 + dx, z * 3 + dz, rgb);
                        }
                    }
                }
            }
            return image;
        }

        BufferedImage render() {
            return render(YAW, PITCH);
        }

        /** From the side, turned {@code yaw} round the vertical and tipped {@code pitch} down (negative: seen from below). */
        BufferedImage render(double yaw, double pitch) {
            double cosYaw = Math.cos(yaw);
            double sinYaw = Math.sin(yaw);
            double cosPitch = Math.cos(pitch);
            double sinPitch = Math.sin(pitch);
            double spanX = width * cell;
            double spanZ = depth * cell;
            double reach = Math.hypot(spanX, spanZ);
            int imageWidth = (int) Math.ceil(reach) + 4;
            int imageHeight = (int) Math.ceil(reach * Math.abs(sinPitch) + StepBits.STEPS * step * cosPitch) + 4;
            double[] depthBuffer = new double[imageWidth * imageHeight];
            Arrays.fill(depthBuffer, Double.MAX_VALUE);
            int[] colour = new int[imageWidth * imageHeight];
            Arrays.fill(colour, SKY);
            int lowest = imageHeight;
            // Faces: {normal x, y, z, brightness}.
            double[][] faces = {{0, 1, 0, 1.0}, {0, -1, 0, 0.62}, {1, 0, 0, 0.84}, {-1, 0, 0, 0.74}, {0, 0, 1, 0.9}, {0, 0, -1, 0.78}};
            for (int y = 0; y < StepBits.STEPS; y++) {
                for (int z = 0; z < depth; z++) {
                    for (int x = 0; x < width; x++) {
                        if (!at(x, y, z)) {
                            continue;
                        }
                        for (double[] face : faces) {
                            int nx = (int) face[0];
                            int ny = (int) face[1];
                            int nz = (int) face[2];
                            if (at(x + nx, y + ny, z + nz)) {
                                continue;
                            }
                            // Fill the face by sampling it a pixel apart.
                            double[] origin = {x * cell, y * step, z * cell};
                            double[] axisA;
                            double[] axisB;
                            if (ny != 0) {
                                origin[1] += ny > 0 ? step : 0;
                                axisA = new double[] {cell, 0, 0};
                                axisB = new double[] {0, 0, cell};
                            } else if (nx != 0) {
                                origin[0] += nx > 0 ? cell : 0;
                                axisA = new double[] {0, step, 0};
                                axisB = new double[] {0, 0, cell};
                            } else {
                                origin[2] += nz > 0 ? cell : 0;
                                axisA = new double[] {cell, 0, 0};
                                axisB = new double[] {0, step, 0};
                            }
                            int samplesA = (int) Math.ceil(Math.hypot(Math.hypot(axisA[0], axisA[1]), axisA[2]) * 1.5) + 1;
                            int samplesB = (int) Math.ceil(Math.hypot(Math.hypot(axisB[0], axisB[1]), axisB[2]) * 1.5) + 1;
                            int shade = (int) Math.round(235 * face[3]);
                            int rgb = shade << 16 | shade << 8 | Math.min(255, shade + 8);
                            for (int a = 0; a <= samplesA; a++) {
                                for (int b = 0; b <= samplesB; b++) {
                                    double px = origin[0] + axisA[0] * a / samplesA + axisB[0] * b / samplesB - spanX / 2.0;
                                    double py = origin[1] + axisA[1] * a / samplesA + axisB[1] * b / samplesB;
                                    double pz = origin[2] + axisA[2] * a / samplesA + axisB[2] * b / samplesB - spanZ / 2.0;
                                    double turnedX = px * cosYaw - pz * sinYaw;
                                    double turnedZ = px * sinYaw + pz * cosYaw;
                                    double screenX = turnedX + imageWidth / 2.0;
                                    double screenY = imageHeight - 2 - (py * cosPitch + (turnedZ + reach / 2.0) * sinPitch)
                                        - (sinPitch < 0.0 ? reach * -sinPitch : 0.0);
                                    double distance = turnedZ * cosPitch - py * sinPitch;
                                    // Back faces are hidden by the box's front ones.
                                    double facing = -(nx * sinYaw * cosPitch) - nz * cosYaw * cosPitch + ny * sinPitch;
                                    if (facing <= 0.0) {
                                        continue;
                                    }
                                    int sx = (int) screenX;
                                    int sy = (int) screenY;
                                    if (sx < 0 || sy < 0 || sx >= imageWidth || sy >= imageHeight) {
                                        continue;
                                    }
                                    int pixel = sx + sy * imageWidth;
                                    if (distance < depthBuffer[pixel] - 0.01) {
                                        depthBuffer[pixel] = distance;
                                        colour[pixel] = rgb;
                                        lowest = Math.min(lowest, sy);
                                    }
                                }
                            }
                        }
                    }
                }
            }
            int top = Math.max(0, lowest - 8);
            BufferedImage image = new BufferedImage(imageWidth, imageHeight - top, BufferedImage.TYPE_INT_RGB);
            image.setRGB(0, 0, imageWidth, imageHeight - top, colour, top * imageWidth, imageWidth);
            return image;
        }
    }
}
