package com.thenathe.litelights.render.feature.skyfog;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupedCloudsTest {
    private static final byte NONE = AlmanacCells.Answer.NONE;
    private static final byte FAIR = AlmanacCells.Answer.FAIR;
    private static final byte DECK = AlmanacCells.Answer.DECK;
    private static final byte EDGE = AlmanacCells.Answer.EDGE;
    private static final CloudShapes.CoverMap UPPER = CloudShapes.altocumulus(GroupedClouds.UPPER_MAP_SIZE);
    private static final float SHADE_STEP = 1.0f / CloudLayer.MOST_SHADE;
    private static final Path CLOUD_SHADER = Path.of("src/main/resources/assets/litelights/shaders/core/clouds.vsh");

    /** A square answer of one kind and shade, {@code radius} cells round a centre cell. */
    private static AlmanacCells.Answer answer(int centreX, int centreZ, int radius, byte kind, float shade) {
        int side = 2 * radius + 1;
        byte[] kinds = new byte[side * side];
        float[] shades = new float[side * side];
        Arrays.fill(kinds, kind);
        Arrays.fill(shades, shade);
        return new AlmanacCells.Answer(12.0, 30.0, -6.0, centreX - radius, centreZ - radius, side, side, kinds, shades, 500.0);
    }

    @Test
    void nearAnswerWinsAndTheFarOneFillsTheRest() {
        AlmanacCells.Answer near = answer(10, 20, 2, DECK, 0.8f);
        AlmanacCells.Answer far = answer(10, 20, 8, FAIR, 0.1f);
        GroupedClouds.Grid grid = GroupedClouds.layOut(near, far, 6, 0.5, 0.0, UPPER);

        assertEquals(10, grid.centreX());
        assertEquals(20, grid.centreZ());
        assertTrue((grid.flags(grid.lower(), 11, 21) & CloudShapes.FILLED) != 0);
        assertEquals(0.8f, grid.shade(grid.lower(), 11, 21), SHADE_STEP, "each cell is as dark as Almanac's shade");
        assertTrue((grid.flags(grid.lower(), 15, 25) & CloudShapes.FILLED) != 0, "the far answer fills beyond the near one");
        assertEquals(0.1f, grid.shade(grid.lower(), 15, 25), SHADE_STEP);
        assertEquals(0, grid.flags(grid.lower(), 17, 20), "nothing outside the grid");
    }

    @Test
    void openSidesFollowTheKinds() {
        AlmanacCells.Answer near = answer(0, 0, 3, NONE, 0.0f);
        int middle = 3 + 3 * near.width();
        near.kinds()[middle] = FAIR;
        near.kinds()[middle + 1] = FAIR;
        GroupedClouds.Grid grid = GroupedClouds.layOut(near, null, 3, 0.0, 0.0, UPPER);

        int west = grid.flags(grid.lower(), 0, 0);
        assertEquals(0, west & CloudShapes.EAST_OPEN, "the neighbour to the east has cloud");
        assertTrue((west & CloudShapes.WEST_OPEN) != 0);
        assertTrue((west & CloudShapes.NORTH_OPEN) != 0);
        assertTrue((west & CloudShapes.SOUTH_OPEN) != 0);
    }

    @Test
    void inFairWeatherTheSecondLayerIsItsOwnFairMap() {
        GroupedClouds.Grid grid = GroupedClouds.layOut(answer(-300, 40, 40, FAIR, 0.0f), null, 40, 0.0, 0.0, UPPER);
        int cloudy = 0;
        for (int z = 0; z <= 80; z++) {
            for (int x = -340; x <= -260; x++) {
                boolean filled = grid.flags(grid.upper(), x, z) != 0;
                assertEquals(UPPER.filled(0, x, z), filled, "the map on Almanac's grid at " + x + ", " + z);
                cloudy += filled ? 1 : 0;
                assertEquals(0.0f, grid.shade(grid.upper(), x, z));
            }
        }
        assertEquals(CloudShapes.ALTOCUMULUS_FAIR, cloudy / (81.0 * 81.0), 0.08);
    }

    @Test
    void overAStormTheSecondLayerClosesInAndIsDarkerThanTheDeck() {
        GroupedClouds.Grid grid = GroupedClouds.layOut(answer(0, 0, 60, DECK, 0.5f), null, 60, 0.0, 0.0, UPPER);
        int cloudy = 0;
        for (int z = -60; z <= 60; z++) {
            for (int x = -60; x <= 60; x++) {
                assertTrue(grid.flags(grid.lower(), x, z) != 0, "the deck is whole");
                if (grid.flags(grid.upper(), x, z) != 0) {
                    cloudy++;
                    assertEquals(0.5f + GroupedClouds.UPPER_DARKER, grid.shade(grid.upper(), x, z), SHADE_STEP);
                }
            }
        }
        assertEquals(CloudShapes.ALTOCUMULUS_STORM, cloudy / (121.0 * 121.0), 0.04);
    }

    @Test
    void theSecondLayerThickensTowardsAStorm() {
        // Almanac's shade rising from nothing to a storm's across the answer, as round a storm since 1.2.3.
        int radius = 90;
        AlmanacCells.Answer answer = answer(0, 0, radius, EDGE, 0.0f);
        for (int j = 0; j < answer.depth(); j++) {
            for (int i = 0; i < answer.width(); i++) {
                answer.shades()[i + j * answer.width()] = GroupedClouds.UPPER_STORM_SHADE * i / (answer.width() - 1.0f);
            }
        }
        GroupedClouds.Grid grid = GroupedClouds.layOut(answer, null, radius, 0.0, 0.0, UPPER);
        double previous = 0.0;
        for (int band = 0; band < 3; band++) {
            int cloudy = 0;
            int all = 0;
            for (int z = -radius; z <= radius; z++) {
                for (int x = -radius + band * 60; x < -radius + band * 60 + 60; x++) {
                    all++;
                    cloudy += grid.flags(grid.upper(), x, z) != 0 ? 1 : 0;
                }
            }
            double cover = cloudy / (double) all;
            assertTrue(cover > previous + 0.1, "band " + band + " covers " + cover + " after " + previous);
            previous = cover;
        }
    }

    @Test
    void theSecondLayerBridgesAnOlderAlmanacsUnshadedGaps() {
        // Almanac 1.2.2 shades only its storm cloud; a gap in the deck has no shade of its own.
        AlmanacCells.Answer deck = answer(0, 0, 8, DECK, 0.9f);
        int middle = 8 + 8 * deck.width();
        deck.kinds()[middle] = NONE;
        deck.shades()[middle] = 0.0f;
        GroupedClouds.Grid grid = GroupedClouds.layOut(deck, null, 8, 0.0, 0.0, UPPER);
        assertEquals(UPPER.filled(CloudShapes.COVER_STEPS, 0, 0), grid.flags(grid.upper(), 0, 0) != 0, "a storm's cover over the gap");
        assertEquals(0, grid.flags(grid.lower(), 0, 0));
    }

    @Test
    void unchangedCellsKeepTheirArraysSoNothingIsBuiltAgain() {
        GroupedClouds.Grid first = GroupedClouds.layOut(answer(0, 0, 4, DECK, 0.9f), null, 4, 0.0, 0.0, UPPER);
        GroupedClouds.Grid again = GroupedClouds.sameCellsAs(GroupedClouds.layOut(answer(0, 0, 4, DECK, 0.9f), null, 4, 0.0, 0.0, UPPER), first);
        assertSame(first.lower(), again.lower());
        assertSame(first.upper(), again.upper());

        GroupedClouds.Grid fair = GroupedClouds.sameCellsAs(GroupedClouds.layOut(answer(0, 0, 4, FAIR, 0.1f), null, 4, 0.0, 0.0, UPPER), first);
        assertNotSame(first.lower(), fair.lower());
        GroupedClouds.Grid moved = GroupedClouds.sameCellsAs(GroupedClouds.layOut(answer(1, 0, 4, DECK, 0.9f), null, 4, 0.0, 0.0, UPPER), first);
        assertNotSame(first.lower(), moved.lower());
    }

    @Test
    void theOriginMovesWithTheWind() {
        GroupedClouds.Grid grid = GroupedClouds.layOut(answer(0, 0, 1, FAIR, 0.0f), null, 1, 0.25, -0.5, UPPER);
        assertEquals(30.0 + 0.25 * 40, grid.originX(540.0), 1.0e-9);
        assertEquals(-6.0 - 0.5 * 40, grid.originZ(540.0), 1.0e-9);
    }

    @Test
    void facesWrittenAheadCarryTheShadeAndStopAtTheReach() {
        GroupedClouds.Grid grid = GroupedClouds.layOut(answer(0, 0, 12, DECK, 0.9f), null, 10, 0.0, 0.0, UPPER);
        int radius = 10;
        ByteBuffer scratch = ByteBuffer.allocate(CloudLayer.largestFaceBytes(radius));
        CloudLayer.Faces flat = CloudLayer.facesFor(grid, grid.lower(), CloudLayer.CameraSide.BELOW, 0, 0, false, radius, scratch);

        int cellsInReach = 0;
        for (int z = -radius; z <= radius; z++) {
            for (int x = -radius; x <= radius; x++) {
                cellsInReach += x * x + z * z <= radius * radius ? 1 : 0;
            }
        }
        // Flat: one face a cell, each carrying the deck's shade in its fourth byte.
        assertEquals(cellsInReach * CloudLayer.FACE_BYTES, flat.data().length);
        for (int face = 0; face < flat.data().length; face += CloudLayer.FACE_BYTES) {
            assertEquals(CloudLayer.shadeByte(0.9f), flat.data()[face + 3]);
            assertEquals(0, flat.data()[face + 2] & 8, "the bit vanilla leaves free stays clear");
        }
        assertTrue(flat.fits(grid.lower(), 0, 0, CloudLayer.CameraSide.BELOW, false, radius));
        assertTrue(!flat.fits(grid.lower(), 1, 0, CloudLayer.CameraSide.BELOW, false, radius), "another camera cell writes its own");
    }

    @Test
    void shadesFitTheirByte() {
        assertEquals(0, CloudLayer.shadeByte(-0.5f));
        assertEquals(CloudLayer.MOST_SHADE, CloudLayer.shadeByte(1.0f));
        assertEquals(CloudLayer.MOST_SHADE, CloudLayer.shadeByte(1.7f));
        assertTrue(CloudLayer.MOST_SHADE <= Byte.MAX_VALUE, "the shader reads the byte signed");
    }

    @Test
    void theShaderReadsFourBytesAFaceWhenTheCellWidthIsNegative() throws IOException {
        String shader = Files.readString(CLOUD_SHADER);
        assertTrue(shader.contains("bool liteFaces = CellSize.x < 0.0;"));
        assertTrue(shader.contains("(liteFaces ? " + CloudLayer.FACE_BYTES + " : 3)"));
        assertTrue(shader.contains("const float MOST_SHADE = " + CloudLayer.MOST_SHADE + ".0;"));
    }

    @Test
    void theEvenLayersDarkenWithTheWeatherAndTheSecondMost() {
        assertEquals(0.0f, LiteClouds.lowerShade(0.0f, 0.0f));
        assertEquals(0.0f, LiteClouds.upperShade(0.0f, 0.0f));
        assertTrue(LiteClouds.lowerShade(1.0f, 0.0f) > 0.0f);
        assertTrue(LiteClouds.lowerShade(1.0f, 1.0f) > LiteClouds.lowerShade(1.0f, 0.0f), "thunder darkens more than rain");
        assertTrue(LiteClouds.upperShade(1.0f, 0.0f) > LiteClouds.lowerShade(1.0f, 0.0f), "the second layer is darker");
        assertTrue(LiteClouds.upperShade(1.0f, 1.0f) > LiteClouds.lowerShade(1.0f, 1.0f));
        assertTrue(LiteClouds.upperShade(1.0f, 1.0f) <= 1.0f);
    }
}
