package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

/**
 * Pictures of the tall clouds and middling bodies of the rounded sky as the field asks for them, from the side and a
 * little above and from below, only when asked for ({@code -Playeredclouds.preview=<folder>}), named alike in every
 * version so one version's can be set beside another's.
 */
class SurfacePictures {
    /** Seen from below: tipped this far up, in radians. */
    private static final double BELOW = -0.35;

    @Test
    void pictures() throws IOException {
        String folder = System.getProperty("layeredclouds.preview", "");
        assumeTrue(!folder.isBlank());
        new File(folder).mkdirs();
        draw(folder, "tall", BodySurfaces.bodies(FairClouds.ONE_FOUR_DEFAULTS, BodySurfaces.Kind.TALL), 6);
        draw(folder, "middling", BodySurfaces.bodies(FairClouds.ONE_FOUR_DEFAULTS, BodySurfaces.Kind.MIDDLING), 4);
    }

    private static void draw(String folder, String name, List<LayeredBodies.Body> bodies, int count) throws IOException {
        for (int i = 0; i < Math.min(count, bodies.size()); i++) {
            LayeredBodyPictures.Boxes boxes = LayeredBodyPictures.boxes(bodies.get(i));
            BufferedImage side = boxes.render();
            BufferedImage below = boxes.render(0.6, BELOW);
            ImageIO.write(LayeredBodyPictures.sideBySide(side, below), "png", new File(folder, "field-" + name + "-" + i + ".png"));
        }
    }
}
