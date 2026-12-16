package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Snow at its height on the two finest far levels (FarMesher, FarQuad's snow): the top a column's
 * snow was seen with, the steps where it changes, deeper snow, ice beside it, and a layer on shaped
 * blocks among it. The vertex shader's rule (far_land.vsh) is mirrored in {@link #raise}: the season's
 * snow takes the place of what was seen wherever far snow knows the column, never added to it.
 */
class FarSnowHeightTest {
    private static final int GROUND = 70;
    private final TestLooks looks = new TestLooks();
    private final FarMesher mesher = new FarMesher();

    /** far_land.vsh: how far a top rises, from the snow seen and the season's depth (negative where far snow doesn't know). */
    private static double raise(double seen, double season) {
        return season >= 0.0 ? season : seen;
    }

    private static EdgeTops neighboursAt(int top) {
        int[][] tops = new int[4][TileVoxels.SIZE];
        for (int[] edge : tops) {
            Arrays.fill(edge, top);
        }
        return new EdgeTops(tops);
    }

    /** A level-0 field with a thin cover of snow folded onto every column's grass, as the store keeps it. */
    private static TileVoxels snowyField(int cover) {
        TileVoxels tile = TestLooks.flatLand(128, GROUND);
        for (int z = 0; z < TileVoxels.SIZE; z++) {
            for (int x = 0; x < TileVoxels.SIZE; x++) {
                tile.states[TileVoxels.index(x, GROUND, z)] = cover;
            }
        }
        return tile;
    }

    /** The whole (not detail) quads facing {@code face} that cover column (x, z) of the tile, as offsets. */
    private static int[] wholeQuadsAt(FarMesh mesh, int face, int x, int z) {
        int[] found = new int[0];
        for (int i = 0; i < mesh.quadCount()[face]; i++) {
            int offset = (mesh.firstQuad()[face] + i) * FarQuad.INTS;
            int[] quads = mesh.quads();
            if (FarQuad.detail(quads, offset)) {
                continue;
            }
            int qx = FarQuad.x(quads, offset);
            int qz = FarQuad.z(quads, offset);
            int alongA = face == FarQuad.WEST || face == FarQuad.EAST ? z - qz : x - qx;
            boolean inside;
            if (face == FarQuad.UP || face == FarQuad.DOWN) {
                inside = x >= qx && x < qx + FarQuad.extentA(quads, offset) && z >= qz && z < qz + FarQuad.extentB(quads, offset);
            } else if (face == FarQuad.NORTH || face == FarQuad.SOUTH) {
                inside = qz == z && alongA >= 0 && alongA < FarQuad.extentA(quads, offset);
            } else {
                inside = qx == x && alongA >= 0 && alongA < FarQuad.extentA(quads, offset);
            }
            if (inside) {
                found = Arrays.copyOf(found, found.length + 1);
                found[found.length - 1] = offset;
            }
        }
        return found;
    }

    /** The world height a top quad is drawn at without far snow: its voxel's top, less its inset, plus the snow seen. */
    private static double topHeight(TileVoxels tile, int[] quads, int offset) {
        int size = 1 << tile.level;
        return tile.minY + (FarQuad.y(quads, offset) + 1) * size - FarQuad.inset(quads, offset) + FarQuad.snow(quads, offset) / 8.0;
    }

    private double topAt(TileVoxels tile, FarMesh mesh, int x, int z) {
        int[] tops = wholeQuadsAt(mesh, FarQuad.UP, x, z);
        assertEquals(1, tops.length, "one top over column " + x + ", " + z);
        return topHeight(tile, mesh.quads(), tops[0]);
    }

    private static int detailQuads(FarMesh mesh, int face) {
        int count = 0;
        for (int i = 0; i < mesh.quadCount()[face]; i++) {
            if (FarQuad.detail(mesh.quads(), (mesh.firstQuad()[face] + i) * FarQuad.INTS)) {
                count++;
            }
        }
        return count;
    }

    @Test
    void aSnowyFieldIsOneRaisedTopWithNoMoreFaces() {
        FarMesh bare = mesher.mesh(TestLooks.flatLand(128, GROUND), neighboursAt(GROUND), looks, true);
        TileVoxels tile = snowyField(TestLooks.SNOW_1);
        FarMesh snowy = mesher.mesh(tile, neighboursAt(GROUND), looks, true);
        assertEquals(bare.totalQuads(), snowy.totalQuads(), "the snow's height costs no faces on even snow");
        int up = snowy.firstQuad()[FarQuad.UP] * FarQuad.INTS;
        assertEquals(1, FarQuad.snow(snowy.quads(), up), "one layer, an eighth of a block");
        assertEquals(-64 + GROUND + 1 + 1.0 / 8.0, topAt(tile, snowy, 5, 5), 1e-9);
        for (int face = FarQuad.NORTH; face <= FarQuad.EAST; face++) {
            int skirt = snowy.firstQuad()[face] * FarQuad.INTS;
            assertEquals(1, FarQuad.snow(snowy.quads(), skirt), "the border skirt's top edge rises with the top");
        }
    }

    @Test
    void theSeamMatchesTheNearSnowAtEveryDepth() {
        // Near, a column of n layers on grass whose top is at GROUND + 1 has its snow's top n eighths over it.
        for (int layers = 1; layers <= 4; layers++) {
            TileVoxels tile = TestLooks.flatLand(128, GROUND);
            int state = switch (layers) {
                case 1 -> TestLooks.SNOW_1;
                case 2 -> TestLooks.SNOW_2;
                case 3 -> TestLooks.SNOW_3;
                default -> TestLooks.SNOW_4;
            };
            for (int z = 0; z < TileVoxels.SIZE; z++) {
                for (int x = 0; x < TileVoxels.SIZE; x++) {
                    // Thin covers are folded onto the grass by the store; deeper snow stands over it.
                    tile.states[TileVoxels.index(x, layers <= 2 ? GROUND : GROUND + 1, z)] = state;
                }
            }
            FarMesh mesh = mesher.mesh(tile, neighboursAt(GROUND), looks, true);
            double near = -64 + GROUND + 1 + layers / 8.0;
            assertEquals(near, topAt(tile, mesh, 9, 9), 1e-9, layers + " layers, without far snow");
            assertEquals(0, detailQuads(mesh, FarQuad.UP), layers + " layers: no box of its own on top of the raised ground");
            int up = wholeQuadsAt(mesh, FarQuad.UP, 9, 9)[0];
            double ground = topHeight(tile, mesh.quads(), up) - FarQuad.snow(mesh.quads(), up) / 8.0;
            assertEquals(-64 + GROUND + 1, ground, 1e-9, layers + " layers lie on the grass");
            // With far snow the season's depth takes the snow's place: the same height where it agrees, never twice.
            double season = layers / 8.0;
            assertEquals(near, ground + raise(FarQuad.snow(mesh.quads(), up) / 8.0, season), 1e-9);
            assertEquals(near, ground + raise(FarQuad.snow(mesh.quads(), up) / 8.0, -1.0), 1e-9, "where far snow doesn't know, the snow seen");
        }
    }

    @Test
    void deepSnowTakesTheSnowsLookOnItsGround() {
        TileVoxels tile = TestLooks.flatLand(128, GROUND);
        tile.states[TileVoxels.index(4, GROUND + 1, 4)] = TestLooks.SNOW_4;
        FarMesh mesh = mesher.mesh(tile, neighboursAt(GROUND), looks, true);
        int up = wholeQuadsAt(mesh, FarQuad.UP, 4, 4)[0];
        assertEquals(GROUND, FarQuad.y(mesh.quads(), up), "drawn as the grass block's top");
        assertEquals(4, FarQuad.snow(mesh.quads(), up));
        assertEquals(looks.appearance(TestLooks.SNOW_4, FarQuad.UP), FarQuad.appearance(mesh.quads(), up), "with the snow's look");
        for (int face = FarQuad.NORTH; face <= FarQuad.EAST; face++) {
            int[] sides = wholeQuadsAt(mesh, face, 4, 4);
            boolean found = false;
            for (int side : sides) {
                if (FarQuad.y(mesh.quads(), side) == GROUND && FarQuad.snow(mesh.quads(), side) == 4) {
                    found = true;
                }
            }
            assertTrue(found, "the snow's step stands on side " + face);
        }
    }

    @Test
    void aThinCoverOverAirLiesAtItsOwnHeight() {
        TileVoxels tile = TestLooks.flatLand(128, GROUND);
        tile.states[TileVoxels.index(6, 90, 6)] = TestLooks.SNOW_2;
        FarMesh mesh = mesher.mesh(tile, neighboursAt(GROUND), looks, true);
        int[] tops = wholeQuadsAt(mesh, FarQuad.UP, 6, 6);
        double highest = Double.NEGATIVE_INFINITY;
        for (int top : tops) {
            highest = Math.max(highest, topHeight(tile, mesh.quads(), top));
        }
        assertEquals(-64 + 90 + 2.0 / 8.0, highest, 1e-9, "two layers over its own row's bottom, not a block over it");
    }

    @Test
    void lessSnowBesideShowsTheStepFromTheDeeperSide() {
        TileVoxels tile = snowyField(TestLooks.SNOW_1);
        tile.states[TileVoxels.index(10, GROUND, 10)] = TestLooks.SNOW_2;
        tile.states[TileVoxels.index(20, GROUND, 20)] = TestLooks.GRASS;
        FarMesh mesh = mesher.mesh(tile, neighboursAt(GROUND), looks, true);
        // The deeper column's four sides stand over the field; the field's sides toward it don't.
        assertStep(mesh, FarQuad.EAST, 10, 10, 2);
        assertStep(mesh, FarQuad.WEST, 10, 10, 2);
        assertStep(mesh, FarQuad.NORTH, 10, 10, 2);
        assertStep(mesh, FarQuad.SOUTH, 10, 10, 2);
        assertEquals(0, wholeQuadsAt(mesh, FarQuad.WEST, 11, 10).length, "the shallower side draws nothing toward the deeper");
        // Round the bare column the field's snowy columns each draw their step toward it.
        assertStep(mesh, FarQuad.EAST, 19, 20, 1);
        assertStep(mesh, FarQuad.WEST, 21, 20, 1);
        assertStep(mesh, FarQuad.SOUTH, 20, 19, 1);
        assertStep(mesh, FarQuad.NORTH, 20, 21, 1);
    }

    private static void assertStep(FarMesh mesh, int face, int x, int z, int snow) {
        int[] sides = wholeQuadsAt(mesh, face, x, z);
        assertEquals(1, sides.length, "a step on side " + face + " of " + x + ", " + z);
        assertEquals(GROUND, FarQuad.y(mesh.quads(), sides[0]), "down to the row's bottom, behind the neighbour");
        assertEquals(1, FarQuad.extentB(mesh.quads(), sides[0]));
        assertEquals(snow, FarQuad.snow(mesh.quads(), sides[0]));
    }

    @Test
    void aTopBesideIceShowsItsSideForFarSnowToRaise() {
        TileVoxels tile = TestLooks.flatLand(128, GROUND);
        for (int z = 0; z < TileVoxels.SIZE; z++) {
            for (int x = 16; x < TileVoxels.SIZE; x++) {
                tile.states[TileVoxels.index(x, GROUND, z)] = TestLooks.ICE;
            }
        }
        FarMesh mesh = mesher.mesh(tile, neighboursAt(GROUND), looks, true);
        int[] sides = wholeQuadsAt(mesh, FarQuad.EAST, 15, 5);
        assertEquals(1, sides.length, "the grass's side toward the ice, in case far snow raises the grass");
        assertEquals(0, FarQuad.snow(mesh.quads(), sides[0]));
        assertEquals(0, wholeQuadsAt(mesh, FarQuad.WEST, 16, 5).length, "never the ice's");

        TileVoxels coarse = new TileVoxels(2, -64, 32);
        for (int z = 0; z < TileVoxels.SIZE; z++) {
            for (int x = 0; x < TileVoxels.SIZE; x++) {
                coarse.setKnown(x, z);
                for (int y = 0; y < 32; y++) {
                    int index = TileVoxels.index(x, y, z);
                    if (y <= 10) {
                        coarse.states[index] = y == 10 && x >= 16 ? TestLooks.ICE : TestLooks.STONE;
                    } else {
                        coarse.light[index] = (byte) 0xF0;
                    }
                }
            }
        }
        FarMesh far = mesher.mesh(coarse, neighboursAt(10), looks, true);
        assertEquals(0, wholeQuadsAt(far, FarQuad.EAST, 15, 5).length, "from level 2 snow is a look, so no side is needed");
    }

    @Test
    void levelOneKeepsTheSnowAndPutsDeepSnowOnItsGround() {
        for (int ground : new int[] {GROUND, GROUND + 1}) {
            for (int layers : new int[] {1, 4}) {
                TileVoxels[] children = new TileVoxels[4];
                for (int quadrant = 0; quadrant < 4; quadrant++) {
                    TileVoxels child = TestLooks.flatLand(128, ground);
                    for (int z = 0; z < TileVoxels.SIZE; z++) {
                        for (int x = 0; x < TileVoxels.SIZE; x++) {
                            if (layers == 1) {
                                child.states[TileVoxels.index(x, ground, z)] = TestLooks.SNOW_1;
                            } else {
                                child.states[TileVoxels.index(x, ground + 1, z)] = TestLooks.SNOW_4;
                            }
                        }
                    }
                    children[quadrant] = child;
                }
                TileVoxels tile = LevelBuilder.build(children, 1, -64, 128, looks);
                FarMesh mesh = mesher.mesh(tile, neighboursAt(tile.top(0, 0, looks)), looks, true);
                double near = -64 + ground + 1 + layers / 8.0;
                assertEquals(near, topAt(tile, mesh, 7, 7), 1e-9, layers + " layers on ground at row " + ground + ", level 1");
            }
        }
    }

    @Test
    void fromLevelTwoTheSnowIsALook() {
        TileVoxels[] children = new TileVoxels[4];
        for (int quadrant = 0; quadrant < 4; quadrant++) {
            children[quadrant] = snowyField(TestLooks.SNOW_2);
        }
        TileVoxels one = LevelBuilder.build(children, 1, -64, 128, looks);
        TileVoxels two = LevelBuilder.build(new TileVoxels[] {one, one, one, one}, 2, -64, 128, looks);
        FarMesh mesh = mesher.mesh(two, neighboursAt(two.top(0, 0, looks)), looks, true);
        for (int i = 0; i < mesh.totalQuads(); i++) {
            assertEquals(0, FarQuad.snow(mesh.quads(), i * FarQuad.INTS), "no snow height at level 2");
        }
    }

    @Test
    void shapedBlocksAmongSnowTakeALayer() {
        TileVoxels tile = snowyField(TestLooks.SNOW_1);
        // A slab standing on the snowy field, one under a roof of stone, and one on bare land far from any snow.
        tile.states[TileVoxels.index(5, GROUND + 1, 5)] = TestLooks.SLAB;
        tile.states[TileVoxels.index(8, GROUND + 1, 8)] = TestLooks.SLAB;
        tile.states[TileVoxels.index(8, GROUND + 2, 8)] = TestLooks.STONE;
        for (int z = 20; z < TileVoxels.SIZE; z++) {
            for (int x = 20; x < TileVoxels.SIZE; x++) {
                tile.states[TileVoxels.index(x, GROUND, z)] = TestLooks.GRASS;
            }
        }
        tile.states[TileVoxels.index(27, GROUND + 1, 27)] = TestLooks.SLAB;
        FarMesh mesh = mesher.mesh(tile, neighboursAt(GROUND), looks, true);
        assertTrue(snowedDetail(mesh, FarQuad.UP, 5, GROUND + 1, 5), "the slab in the snow is snowed on top");
        assertTrue(snowedDetail(mesh, FarQuad.EAST, 5, GROUND + 1, 5), "and its sides rise with it");
        assertFalse(snowedDetail(mesh, FarQuad.DOWN, 5, GROUND + 1, 5));
        assertFalse(snowedDetail(mesh, FarQuad.UP, 8, GROUND + 1, 8), "not under a roof");
        assertFalse(snowedDetail(mesh, FarQuad.UP, 27, GROUND + 1, 27), "not where no snow was seen");
    }

    private static boolean snowedDetail(FarMesh mesh, int face, int x, int y, int z) {
        for (int i = 0; i < mesh.quadCount()[face]; i++) {
            int offset = (mesh.firstQuad()[face] + i) * FarQuad.INTS;
            int[] quads = mesh.quads();
            if (FarQuad.detail(quads, offset) && FarQuad.x(quads, offset) == x && FarQuad.y(quads, offset) == y && FarQuad.z(quads, offset) == z) {
                return FarQuad.snowed(quads, offset);
            }
        }
        return false;
    }

    @Test
    void theLayoutKeepsTheSnowApartFromTheRest() {
        int[] quad = new int[FarQuad.INTS];
        FarQuad.write(quad, 0, 31, 1023, 17, FarQuad.UP, 32, 1024, 0xA7, 65535, 0x123456, 255, 15, FarQuad.MAX_SNOW);
        assertEquals(32, FarQuad.extentA(quad, 0));
        assertEquals(1024, FarQuad.extentB(quad, 0));
        assertEquals(255, FarQuad.inset(quad, 0));
        assertEquals(FarQuad.MAX_SNOW, FarQuad.snow(quad, 0));
        FarQuad.writeDetail(quad, 0, 1, 2, 3, FarQuad.UP, 32, 32, 0xF0, 7, 0xFFFFFF, FarQuad.detailPart(0, 16, 0, 16, 15), true);
        assertTrue(FarQuad.snowed(quad, 0));
        assertEquals(FarQuad.detailPart(0, 16, 0, 16, 15), FarQuad.part(quad, 0), "the flag leaves the part as it was");
        assertEquals(0, FarQuad.snow(quad, 0));
    }

    /**
     * The cost, as counts: faces for a level-0 field of snow (one layer everywhere, as vanilla
     * leaves it; one layer with bare columns round stand-in trees; one to four layers at random
     * per column, Almanac's deep snow at its most uneven) against the same land bare. Quads stay
     * 16 bytes. Printed for the report and held to loose bounds.
     */
    @Test
    void theStepsCostLittleOnVanillaSnowAndBoundedOnUnevenSnow() {
        FarMesh bare = mesher.mesh(TestLooks.flatLand(128, GROUND), neighboursAt(GROUND), looks, true);
        FarMesh even = mesher.mesh(snowyField(TestLooks.SNOW_1), neighboursAt(GROUND), looks, true);

        TileVoxels trees = snowyField(TestLooks.SNOW_1);
        TileVoxels bareTrees = TestLooks.flatLand(128, GROUND);
        Random random = new Random(7);
        for (int tree = 0; tree < 12; tree++) {
            int x = 1 + random.nextInt(30);
            int z = 1 + random.nextInt(30);
            for (TileVoxels tile : new TileVoxels[] {trees, bareTrees}) {
                tile.states[TileVoxels.index(x, GROUND, z)] = TestLooks.GRASS;
                for (int y = GROUND + 1; y <= GROUND + 5; y++) {
                    tile.states[TileVoxels.index(x, y, z)] = TestLooks.DIRT;
                    tile.light[TileVoxels.index(x, y, z)] = 0;
                }
            }
        }
        FarMesh treesBare = mesher.mesh(bareTrees, neighboursAt(GROUND), looks, true);
        FarMesh treesSnowy = mesher.mesh(trees, neighboursAt(GROUND), looks, true);

        TileVoxels uneven = TestLooks.flatLand(128, GROUND);
        int[] states = {TestLooks.SNOW_1, TestLooks.SNOW_2, TestLooks.SNOW_3, TestLooks.SNOW_4};
        for (int z = 0; z < TileVoxels.SIZE; z++) {
            for (int x = 0; x < TileVoxels.SIZE; x++) {
                int layers = 1 + random.nextInt(4);
                uneven.states[TileVoxels.index(x, layers <= 2 ? GROUND : GROUND + 1, z)] = states[layers - 1];
            }
        }
        FarMesh unevenMesh = mesher.mesh(uneven, neighboursAt(GROUND), looks, true);
        System.out.printf("far snow height faces: bare %d, even snow %d; trees bare %d, trees in snow %d; uneven 1-4 layers %d (16 bytes a quad)%n",
            bare.totalQuads(), even.totalQuads(), treesBare.totalQuads(), treesSnowy.totalQuads(), unevenMesh.totalQuads());
        assertEquals(bare.totalQuads(), even.totalQuads());
        assertTrue(treesSnowy.totalQuads() <= treesBare.totalQuads() + 12 * 4, "at most a step on each side of each trunk");
        // Every column its own top and up to four steps: the most uneven snow can be.
        assertTrue(unevenMesh.totalQuads() <= TileVoxels.COLUMNS * 5 + bare.totalQuads());
    }
}
