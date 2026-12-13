package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * The owner's report of 2026-12-12, "far terrain caves still have holes": a cave or the shade under
 * an overhang that runs up to a tile's edge, with rock across the edge, showed the sky through the
 * land, since the tile across knew only this one's tops and drew its rock's face only from them up.
 */
class FarHolesTest {
    private final TestLooks looks = new TestLooks();

    @Test
    void rockBesideAHollowAcrossTheEdgeHasItsFace() {
        TileVoxels tile = TestLooks.flatLand(128, 70);
        TileVoxels east = TestLooks.flatLand(128, 70);
        // A cave in the east neighbour's west column, rows 62 to 65 at z 10 to 12, lit from its own side.
        for (int z = 10; z <= 12; z++) {
            for (int y = 62; y <= 65; y++) {
                int index = TileVoxels.index(0, y, z);
                east.states[index] = TestLooks.AIR;
                east.light[index] = (byte) (9 << 4);
            }
        }
        EdgeTops tops = sameTops(70);
        EdgeHollows across = EdgeHollows.across(null, null, null, new FarMesher().edgeHollows(east, looks, true));
        FarMesh mesh = new FarMesher().mesh(tile, tops, across, looks, true, FarMesher.NO_LIGHT_FLOOR, false);
        boolean[][] face = new boolean[TileVoxels.SIZE][128];
        for (int i = 0; i < mesh.quadCount()[FarQuad.EAST]; i++) {
            int offset = (mesh.firstQuad()[FarQuad.EAST] + i) * FarQuad.INTS;
            int y = FarQuad.y(mesh.quads(), offset);
            if (FarQuad.x(mesh.quads(), offset) != 31 || y > 65) {
                continue;
            }
            assertEquals(9, FarQuad.skyLight(mesh.quads(), offset), "lit as the hollow's air");
            for (int a = 0; a < FarQuad.extentA(mesh.quads(), offset); a++) {
                for (int b = 0; b < FarQuad.extentB(mesh.quads(), offset); b++) {
                    face[FarQuad.z(mesh.quads(), offset) + a][y + b] = true;
                }
            }
        }
        for (int z = 0; z < TileVoxels.SIZE; z++) {
            for (int y = 0; y < 70; y++) {
                boolean hollow = z >= 10 && z <= 12 && y >= 62 && y <= 65;
                assertEquals(hollow, face[z][y], "the rock's face toward the hollow across the edge, and nowhere else under the top (z " + z + ", y " + y + ")");
            }
        }
        FarMesh before = new FarMesher().mesh(tile, tops, looks, true);
        for (int i = 0; i < before.quadCount()[FarQuad.EAST]; i++) {
            int offset = (before.firstQuad()[FarQuad.EAST] + i) * FarQuad.INTS;
            assertTrue(FarQuad.y(before.quads(), offset) >= 70, "knowing only the tops, nothing under them (as up to 1.3.3)");
        }
    }

    @Test
    void aClosedCaveAcrossTheEdgeAddsNoFaces() {
        TileVoxels tile = TestLooks.flatLand(128, 70);
        TileVoxels east = TestLooks.flatLand(128, 70);
        // A dark cave deep under the east neighbour's west edge, with no light anywhere in it: the
        // neighbour walls it off at its own edge, so the rock beside it needs no face.
        for (int z = 10; z <= 20; z++) {
            for (int x = 0; x <= 6; x++) {
                for (int y = 30; y <= 34; y++) {
                    east.states[TileVoxels.index(x, y, z)] = TestLooks.AIR;
                }
            }
        }
        EdgeHollows hollows = new FarMesher().edgeHollows(east, looks, true);
        assertFalse(hollows.any(), "a closed cave is no hollow");
        EdgeTops tops = sameTops(70);
        FarMesh with = new FarMesher().mesh(tile, tops, EdgeHollows.across(null, null, null, hollows), looks, true, FarMesher.NO_LIGHT_FLOOR, false);
        FarMesh without = new FarMesher().mesh(tile, tops, looks, true);
        assertEquals(without.quadCount()[FarQuad.EAST], with.quadCount()[FarQuad.EAST], "no faces toward it");
    }

    @Test
    void aHollowUnderACliffAcrossTileEdgesShowsNoSkyFromOutside() {
        TileVoxels[] tiles = cliffWithHollow();
        Random random = new Random(3);
        List<SeeThrough.Hole> before = new ArrayList<>();
        SeeThrough old = SeeThrough.of(tiles, looks, true, false);
        before.addAll(old.cast(random, 20000, 2, 40));
        before.addAll(fromTheOpenSide(old, random));
        assertFalse(before.isEmpty(), "knowing only the tops across the edges, the hollow shows the sky (as up to 1.3.3)");

        SeeThrough view = SeeThrough.of(tiles, looks, true);
        List<SeeThrough.Hole> after = new ArrayList<>();
        after.addAll(view.cast(random, 20000, 2, 40));
        after.addAll(view.cast(random, 10000, 40, 88));
        after.addAll(fromTheOpenSide(view, random));
        assertEquals(List.of(), after, "no line of sight from outside goes through the land");
    }

    @Test
    void aHollowUnderACliffHasItsFloorCeilingAndBackWall() {
        SeeThrough view = SeeThrough.of(cliffWithHollow(), looks, true);
        // The hollow fills the middle tile's x 32 to 63, z 48 to 63, rows 61 to 75; the rock round it
        // at its back and ends is the neighbours'.
        for (int x = 33; x < 63; x += 5) {
            for (int y = 61; y <= 75; y += 7) {
                assertTrue(view.hasFace(x, 60, 52, FarQuad.UP), "the hollow's floor at x " + x);
                assertTrue(view.hasFace(x, 76, 52, FarQuad.DOWN), "its ceiling at x " + x);
                assertTrue(view.hasFace(x, y, 64, FarQuad.NORTH), "its back, in the tile to the south, at x " + x + ", row " + y);
                assertTrue(view.hasFace(64, y, 50, FarQuad.WEST), "its east end, in the tile to the east");
                assertTrue(view.hasFace(31, y, 50, FarQuad.EAST), "its west end, in the tile to the west");
            }
        }
    }

    /** Lines from the north, low over the ground, at the cliff's face. */
    private static List<SeeThrough.Hole> fromTheOpenSide(SeeThrough view, Random random) {
        List<SeeThrough.Hole> holes = new ArrayList<>();
        for (int i = 0; i < 20000; i++) {
            double yaw = Math.toRadians(30 + random.nextDouble() * 120);
            double pitch = Math.toRadians(random.nextDouble() * 35);
            double dx = Math.cos(yaw) * Math.cos(pitch);
            double dz = Math.sin(yaw) * Math.cos(pitch);
            SeeThrough.Hole hole = view.castOne(32 + random.nextDouble() * 32, 61 + random.nextDouble() * 15, 48 + random.nextDouble() * 16, dx,
                -Math.sin(pitch), dz);
            if (hole != null) {
                holes.add(hole);
            }
        }
        return holes;
    }

    /**
     * Three by three level-0 tiles of grass at row 60, a stone cliff up to row 100 over z 48 and
     * on (in the three tiles' blocks), and cut into its north face a hollow from row 61 to 75 over the
     * middle tile's x 32 to 63 and z 48 to 63: its back and both its ends are the neighbours' rock,
     * across the edges. The sky's light falls a level a block from the mouth, so its back is shade.
     */
    private static TileVoxels[] cliffWithHollow() {
        TileVoxels[] tiles = new TileVoxels[9];
        for (int i = 0; i < 9; i++) {
            TileVoxels tile = TestLooks.flatLand(128, 60);
            int originX = (i % 3) * TileVoxels.SIZE;
            int originZ = (i / 3) * TileVoxels.SIZE;
            for (int z = 0; z < TileVoxels.SIZE; z++) {
                for (int x = 0; x < TileVoxels.SIZE; x++) {
                    int worldX = originX + x;
                    int worldZ = originZ + z;
                    if (worldZ < 48) {
                        continue;
                    }
                    for (int y = 61; y <= 100; y++) {
                        int index = TileVoxels.index(x, y, z);
                        boolean hollow = y <= 75 && worldZ <= 63 && worldX >= 32 && worldX <= 63;
                        tile.states[index] = hollow ? TestLooks.AIR : TestLooks.STONE;
                        tile.light[index] = hollow ? (byte) (Math.max(0, 14 - (worldZ - 48)) << 4) : 0;
                    }
                }
            }
            tiles[i] = tile;
        }
        return tiles;
    }

    private static EdgeTops sameTops(int top) {
        int[][] tops = new int[4][TileVoxels.SIZE];
        for (int[] edge : tops) {
            Arrays.fill(edge, top);
        }
        return new EdgeTops(tops);
    }
}
