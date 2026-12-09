package com.thenathe.litelights.render.feature.skyfog;

import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * Top-down pictures of the Flat and Fancy layers' cells, a pixel a cell, drawn only when asked for
 * ({@code -Plitelights.cloudPictures=<folder>}): each even layer from fair weather to a storm, and
 * the second grouped layer over Almanac's shade rising towards a storm. Cloud is white, greyed by
 * its shade as the shader darkens it; open sky blue.
 */
class CloudShapesPictures {
    private static final String FOLDER = System.getProperty("litelights.cloudPictures", "");
    private static final int SIZE = 256;
    private static final int SKY = 0x4678C8;
    private static final int GAP = 4;
    /** Almanac 1.2.3's shade at the outline of a middling rain storm: 0.5 dark, at the edge of its heart. */
    private static final float MODERATE_STORM_SHADE = 0.3f;

    @Test
    void draw() throws IOException {
        assumeFalse(FOLDER.isBlank());
        Path folder = Path.of(FOLDER);
        Files.createDirectories(folder);
        writeSteps(CloudShapes.cumulus(SIZE), 0.0f, LiteClouds.lowerShade(1.0f, 1.0f), folder.resolve("even-lower-steps.png"));
        writeSteps(CloudShapes.altocumulus(SIZE), 0.0f, LiteClouds.upperShade(1.0f, 1.0f), folder.resolve("even-upper-steps.png"));
        writeGroupedUpper(folder.resolve("grouped-upper-ramp.png"));
    }

    /** Five steps side by side, fair weather on the left and a thunderstorm on the right. */
    private static void writeSteps(CloudShapes.CoverMap map, float fairShade, float stormShade, Path file) throws IOException {
        int pictures = 5;
        BufferedImage image = new BufferedImage(pictures * SIZE + (pictures - 1) * GAP, SIZE, BufferedImage.TYPE_INT_RGB);
        for (int picture = 0; picture < pictures; picture++) {
            float storminess = picture / (pictures - 1.0f);
            byte[] cells = map.cells(CloudShapes.CoverMap.step(storminess));
            float shade = fairShade + (stormShade - fairShade) * storminess;
            for (int z = 0; z < SIZE; z++) {
                for (int x = 0; x < SIZE; x++) {
                    boolean cloud = (cells[x + z * SIZE] & CloudShapes.FILLED) != 0;
                    image.setRGB(picture * (SIZE + GAP) + x, z, cloud ? grey(shade) : SKY);
                }
            }
        }
        ImageIO.write(image, "png", file.toFile());
    }

    /**
     * The second layer laid out over an answer whose shade rises as round a moderate storm, from
     * fair weather (left) to the storm's outline (right).
     */
    private static void writeGroupedUpper(Path file) throws IOException {
        int radius = 200;
        int side = 2 * radius + 1;
        byte[] kinds = new byte[side * side];
        float[] shades = new float[side * side];
        Arrays.fill(kinds, AlmanacCells.Answer.EDGE);
        for (int j = 0; j < side; j++) {
            for (int i = 0; i < side; i++) {
                float storminess = Math.clamp((i - side / 4.0f) / (side / 2.0f), 0.0f, 1.0f);
                shades[i + j * side] = storminess * storminess * (3.0f - 2.0f * storminess) * MODERATE_STORM_SHADE;
            }
        }
        AlmanacCells.Answer answer = new AlmanacCells.Answer(12.0, 0.0, 0.0, -radius, -radius, side, side, kinds, shades, 0.0);
        GroupedClouds.Grid grid = GroupedClouds.layOut(answer, null, radius, 0.0, 0.0,
            CloudShapes.altocumulus(GroupedClouds.UPPER_MAP_SIZE));
        BufferedImage image = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
        for (int z = -radius; z <= radius; z++) {
            for (int x = -radius; x <= radius; x++) {
                boolean cloud = grid.flags(grid.upper(), x, z) != 0;
                image.setRGB(x + radius, z + radius, cloud ? grey(grid.shade(grid.upper(), x, z)) : SKY);
            }
        }
        ImageIO.write(image, "png", file.toFile());
    }

    /** White cloud darkened as clouds.vsh darkens a shade. */
    private static int grey(float shade) {
        int grey = Math.round(255 * (1.0f - 0.6f * shade));
        return grey << 16 | grey << 8 | grey;
    }
}
