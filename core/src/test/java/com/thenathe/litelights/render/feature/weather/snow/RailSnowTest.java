package com.thenathe.litelights.render.feature.weather.snow;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/**
 * Snow on rails (snow137): it lies on the parts of the rail's face the texture leaves clear, read
 * from the texture's own pixels, and on the face where the model puts it, flat, turned or sloped;
 * level with the snow round the rail, with a wedge under a slope (railsnow137).
 */
class RailSnowTest {
    /** The game's plain rail, as its texture's drawn pixels lie: two rails and four pairs of sleepers. */
    private static final String[] RAIL = {
        "..##........##..",
        ".##############.",
        ".##############.",
        "..##........##..",
        "..##........##..",
        ".##############.",
        ".##############.",
        "..##........##..",
        "..##........##..",
        ".##############.",
        ".##############.",
        "..##........##..",
        "..##........##..",
        ".##############.",
        ".##############.",
        "..##........##..",
    };

    private static final float SIXTEENTH = 1.0f / 16;

    /** The game's rail up a slope, rising a block from south to north, its face from a sixteenth up to a block and a sixteenth. */
    private static RailSnow.Decal slope(float x) {
        float y = SIXTEENTH;
        return RailSnow.Decal.through(new float[][] {{x, 1 + y, 0}, {x, y, 1}, {x + 1, y, 1}},
            new float[] {0, 0, 1}, new float[] {0, 1, 1}, SnowSurfaces.NONE);
    }

    private static int clearCount(SnowSurfaces clear) {
        int count = 0;
        for (int z = 0; z < SnowSurfaces.GRID; z++) {
            for (int x = 0; x < SnowSurfaces.GRID; x++) {
                count += clear.heightAt(x, z);
            }
        }
        return count;
    }

    @Test
    void snowLiesWhereTheTextureIsClear() {
        SnowSurfaces clear = RailSnow.clearCells(16, 16, (x, y) -> RAIL[y].charAt(x) == '.');
        assertEquals(1, clear.heightAt(0, 0), "beside the rails");
        assertEquals(1, clear.heightAt(7, 3), "between the sleepers");
        assertEquals(0, clear.heightAt(2, 0), "not on the rail");
        assertEquals(0, clear.heightAt(7, 1), "not on a sleeper");
        int drawn = 0;
        for (String row : RAIL) {
            drawn += (int) row.chars().filter(pixel -> pixel == '#').count();
        }
        assertEquals(256 - drawn, clearCount(clear));
    }

    @Test
    void aFinerTextureKeepsTheSnowOffAnySixteenthWithAPixelDrawn() {
        // The same rail at 32 pixels, its rails a pixel narrower on the inside.
        SnowSurfaces clear = RailSnow.clearCells(32, 32, (x, y) -> {
            if (x == 7 || x == 24) {
                return false;
            }
            return RAIL[y / 2].charAt(x / 2) == '.';
        });
        assertEquals(0, clear.heightAt(3, 0), "a sixteenth with one drawn pixel is the rail's");
        assertEquals(1, clear.heightAt(4, 0));
        SnowSurfaces coarse = RailSnow.clearCells(8, 8, (x, y) -> x != 1);
        assertEquals(0, coarse.heightAt(2, 5));
        assertEquals(0, coarse.heightAt(3, 5), "each pixel of a coarse texture spans two sixteenths");
        assertEquals(1, coarse.heightAt(4, 5));
    }

    @Test
    void theFaceIsFoundFlatTurnedAndSloped() {
        SnowSurfaces clear = SnowSurfaces.NONE;
        float y = 1.0f / 16;
        RailSnow.Decal flat = RailSnow.Decal.through(new float[][] {{0, y, 0}, {0, y, 1}, {1, y, 1}},
            new float[] {0, 0, 1}, new float[] {0, 1, 1}, clear);
        assertNotNull(flat);
        float[] point = new float[3];
        flat.at(0.25f, 0.75f, point);
        assertArrayEquals(new float[] {0.25f, y, 0.75f}, point, 1.0e-5f);

        // Turned a quarter about the middle, as a blockstate turns an east-west rail.
        RailSnow.Decal turned = RailSnow.Decal.through(new float[][] {{1, y, 0}, {0, y, 0}, {0, y, 1}},
            new float[] {0, 0, 1}, new float[] {0, 1, 1}, clear);
        assertNotNull(turned);
        turned.at(0.0f, 0.0f, point);
        assertArrayEquals(new float[] {1, y, 0}, point, 1.0e-5f);
        turned.at(1.0f, 0.0f, point);
        assertArrayEquals(new float[] {1, y, 1}, point, 1.0e-5f);

        // Rising a block from south to north, as an ascending rail.
        RailSnow.Decal sloped = RailSnow.Decal.through(new float[][] {{0, 1 + y, 0}, {0, y, 1}, {1, y, 1}},
            new float[] {0, 0, 1}, new float[] {0, 1, 1}, clear);
        assertNotNull(sloped);
        sloped.at(0.5f, 0.5f, point);
        assertArrayEquals(new float[] {0.5f, 0.5f + y, 0.5f}, point, 1.0e-5f);
    }

    @Test
    void theSnowRisesLevelWithTheSnowRoundTheRail() {
        float face = SIXTEENTH;
        assertEquals(SIXTEENTH, RailSnow.lift(face, 1), 1.0e-6f, "one layer: a sixteenth over the face, as thin as before");
        assertEquals(SIXTEENTH, RailSnow.lift(face, 0), 1.0e-6f);
        assertEquals(5 * SIXTEENTH, RailSnow.lift(face, 3), 1.0e-6f, "three layers: the top at six sixteenths, as the snow beside");
        assertEquals(1.0f, face + RailSnow.lift(face, 8), 1.0e-6f, "a full block of snow round it");
        // Up a slope it runs parallel to the face, level with the snow at its foot and, a block up, at its top.
        RailSnow.Decal slope = slope(0);
        assertNotNull(slope);
        assertEquals(face, slope.lowest(), 1.0e-6f);
        float lift = RailSnow.lift(slope.lowest(), 4);
        assertEquals(8 * SIXTEENTH, face + lift, 1.0e-6f, "at the foot");
        assertEquals(1 + 8 * SIXTEENTH, 1 + face + lift, 1.0e-6f, "at the top");
    }

    @Test
    void theCutOutsWallsRunUnbrokenAlongEachLine() {
        SnowSurfaces clear = RailSnow.clearCells(16, 16, (x, y) -> RAIL[y].charAt(x) == '.');
        List<RailSnow.Wall> walls = RailSnow.walls(clear);
        // The column outside the west rail is clear all the way down, cut into many parts by the sleepers' ends.
        assertTrue(walls.contains(new RailSnow.Wall(Direction.WEST, 0, 0, 16)), "the texture's west end, one wall");
        assertTrue(walls.contains(new RailSnow.Wall(Direction.EAST, 2, 0, 1)), "beside the rail's metal");
        assertTrue(walls.contains(new RailSnow.Wall(Direction.EAST, 1, 1, 3)), "beside a sleeper's end");
        assertTrue(walls.contains(new RailSnow.Wall(Direction.NORTH, 3, 4, 12)), "a gap between the rails against the sleeper north of it");
        for (RailSnow.Wall wall : walls) {
            for (int along = wall.from(); along < wall.to(); along++) {
                boolean alongS = wall.side().getAxis() == Direction.Axis.Z;
                int inside = wall.side().getAxisDirection() == Direction.AxisDirection.POSITIVE ? wall.plane() - 1 : wall.plane();
                int s = alongS ? along : inside;
                int t = alongS ? inside : along;
                assertEquals(1, clear.heightAt(s, t), "a wall stands on a clear sixteenth: " + wall);
                assertEquals(0, clear.heightAt(s + wall.side().getStepX(), t + wall.side().getStepZ()), "and faces a drawn one: " + wall);
            }
        }
        assertEquals(60, walls.size(), "merged runs, where the parts' own rims made 64");
        assertTrue(RailSnow.walls(SnowSurfaces.NONE).isEmpty());
    }

    @Test
    void aSlopesWedgeHasASideUnderEachEdgeOfTheFace() {
        RailSnow.Decal slope = slope(0);
        assertNotNull(slope);
        assertTrue(slope.sloped());
        List<RailSnow.Edge> edges = slope.edges();
        assertEquals(4, edges.size());
        float north = Float.NaN;
        float south = Float.NaN;
        int sides = 0;
        for (RailSnow.Edge edge : edges) {
            assertNotNull(edge.blockSide(), "every edge lies on a side of the block");
            sides |= 1 << edge.blockSide().ordinal();
            if (edge.blockSide() == Direction.NORTH) {
                north = edge.start()[1];
                assertEquals(north, edge.end()[1], 1.0e-6f);
            } else if (edge.blockSide() == Direction.SOUTH) {
                south = edge.start()[1];
            } else {
                assertEquals(1.0f, Math.abs(edge.end()[1] - edge.start()[1]), 1.0e-5f, "a triangle's slanted top on each side");
            }
        }
        assertEquals(0b111100, sides, "north, south, west and east");
        assertEquals(1 + SIXTEENTH, north, 1.0e-5f, "the tall end");
        assertEquals(SIXTEENTH, south, 1.0e-5f, "the low end");

        RailSnow.Decal flat = RailSnow.Decal.through(new float[][] {{0, SIXTEENTH, 0}, {0, SIXTEENTH, 1}, {1, SIXTEENTH, 1}},
            new float[] {0, 0, 1}, new float[] {0, 1, 1}, SnowSurfaces.NONE);
        assertNotNull(flat);
        assertFalse(flat.sloped(), "a flat rail has no wedge");
    }

    @Test
    void wedgesSideBySideMeetAndSoDrawNoSideBetweenThem() {
        RailSnow.Decal slope = slope(0);
        assertNotNull(slope);
        RailSnow.Edge east = null;
        RailSnow.Edge south = null;
        for (RailSnow.Edge edge : slope.edges()) {
            if (edge.blockSide() == Direction.EAST) {
                east = edge;
            } else if (edge.blockSide() == Direction.SOUTH) {
                south = edge;
            }
        }
        assertNotNull(east);
        assertNotNull(south);
        assertTrue(slope.meets(east, Direction.EAST), "the same slope on the next track");
        assertFalse(slope.meets(south, Direction.SOUTH), "the low end meets the next slope's tall end, which is a block higher");
        // A slope rising the other way beside it: the two sides cross, so both are drawn.
        RailSnow.Decal other = RailSnow.Decal.through(new float[][] {{0, SIXTEENTH, 0}, {0, 1 + SIXTEENTH, 1}, {1, 1 + SIXTEENTH, 1}},
            new float[] {0, 0, 1}, new float[] {0, 1, 1}, SnowSurfaces.NONE);
        assertNotNull(other);
        assertFalse(other.meets(east, Direction.EAST));
        assertNull(RailSnow.blockSide(new float[] {0.5f, 0, 0.5f}, new float[] {0.5f, 0, 1.0f}), "inside the block");
    }
}
