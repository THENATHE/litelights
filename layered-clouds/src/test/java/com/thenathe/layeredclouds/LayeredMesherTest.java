package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.ForkJoinPool;
import org.junit.jupiter.api.Test;

/** The Layered clouds' faces: no inside faces, joined runs, changes, and builds that reuse what didn't change. */
class LayeredMesherTest {
    private static final boolean[] CLOSED = {false, false, false, false};
    private static final ChunkKey KEY = new ChunkKey(0, 0, 0, 0);

    @Test
    void aSolidBlockHasOnlyItsOutsideFaces() {
        ChunkVoxels voxels = new ChunkVoxels();
        fill(voxels, 4, 4, 3, 0, 2);
        int[] faces = new LayeredMesher().mesh(KEY, voxels, null, CLOSED);
        // Each of the six sides of a 3 by 3 by 2 block is one face: tops and bottoms 3 by 3, north and
        // south a row of 3 two steps tall, west and east a column of 3 two steps tall.
        int[] faceArea = new int[6];
        int[] faceCount = new int[6];
        for (int face = 0; face < faces.length; face += 2) {
            int side = LayeredFaces.side(faces[face + 1]);
            int rows = (faces[face] >>> 16 & 0xF) + 1;
            faceCount[side]++;
            faceArea[side] += LayeredFaces.run(faces[face + 1]) * rows;
        }
        assertEquals(9, faceArea[LayeredFaces.UP]);
        assertEquals(9, faceArea[LayeredFaces.DOWN]);
        assertEquals(6, faceArea[LayeredFaces.NORTH]);
        assertEquals(6, faceArea[LayeredFaces.WEST]);
        // Tops and bottoms join across rows as well: one face each.
        assertEquals(1, faceCount[LayeredFaces.UP]);
        assertEquals(1, faceCount[LayeredFaces.DOWN]);
        // Walls join up the wall: one face each, two steps tall.
        assertEquals(1, faceCount[LayeredFaces.NORTH]);
        assertEquals(1, faceCount[LayeredFaces.EAST]);
    }

    @Test
    void aChangeFadesBoxesInAndOutWithoutDoubleFaces() {
        ChunkVoxels before = new ChunkVoxels();
        fill(before, 4, 4, 2, 0, 1);
        ChunkVoxels after = new ChunkVoxels();
        fill(after, 5, 4, 2, 0, 1);
        int[] faces = new LayeredMesher().mesh(KEY, after, before, CLOSED);
        int appearing = 0;
        int going = 0;
        for (int face = 0; face < faces.length; face += 2) {
            int description = faces[face + 1];
            int x = faces[face] & 0xFF;
            int change = LayeredFaces.change(description);
            if (change == LayeredFaces.APPEARING) {
                appearing++;
                boolean alongX = LayeredFaces.side(description) < LayeredFaces.WEST;
                assertEquals(6, alongX ? x + LayeredFaces.run(description) - 1 : x, "only the new column appears");
            } else if (change == LayeredFaces.GOING) {
                going++;
                assertEquals(4, x, "only the old column goes");
            }
            // The appearing column (x 6) draws no face toward the steady one (x 5), which keeps its own.
            if (change == LayeredFaces.APPEARING && LayeredFaces.side(description) == LayeredFaces.WEST) {
                assertTrue(x != 6, "an appearing face toward a steady box");
            }
        }
        assertTrue(appearing > 0 && going > 0);
    }

    @Test
    void openSidesDrawBorderFaces() {
        ChunkVoxels voxels = new ChunkVoxels();
        fill(voxels, -1, 0, ChunkKey.CELLS + 2, 0, 1);
        int closed = new LayeredMesher().mesh(KEY, voxels, null, CLOSED).length;
        int open = new LayeredMesher().mesh(KEY, voxels, null, new boolean[] {false, false, true, true}).length;
        assertTrue(open > closed);
    }

    @Test
    void buildsReuseQuietChunksAndPlaceFacesFromTheOrigin() {
        LayeredBuilder builder = new LayeredBuilder(ForkJoinPool.commonPool());
        LayeredBuilder.Request first = new LayeredBuilder.Request(5L, 4, LayeredWeather.CLEAR, 100.0, -60.0, 1_500.0, 1, true, true);
        LayeredBuild built = builder.build(first);
        assertTrue(built.faceCount() > 1_000, "faces: " + built.faceCount());
        assertEquals(0, built.originX() % LayeredBuilder.ORIGIN_STEP);
        LayeredBuild again = builder.build(new LayeredBuilder.Request(5L, 4, LayeredWeather.CLEAR, 100.0, -60.0, 1_500.0, 2, false, true));
        assertTrue(!again.changed(), "a clear sky with the camera still changed");
        assertEquals(built.faceCount(), again.faceCount());
        // Every face lies within its chunk.
        for (LayeredBuild.Chunk chunk : built.chunks()) {
            LayeredLevels.Grid grid = LayeredLevels.grid(chunk.key().grid());
            for (int face = chunk.firstFace(); face < chunk.firstFace() + chunk.faceCount(); face++) {
                int place = built.faces()[face * 2];
                double x = built.originX() + (double) LayeredFaces.x(place) * grid.cell();
                assertTrue(x >= chunk.key().minX() && x < chunk.key().minX() + chunk.key().widthBlocks(), "face out of its chunk");
            }
        }
        assertTrue(built.shadow() != null);
        // Under the camera's own column the queries answer from the near chunks.
        float cover = built.coverAround(100.0, -60.0, 400.0);
        assertTrue(cover > 0.0f && cover < 1.0f, "cover " + cover);
    }

    @Test
    void chunksChangingBoxWidthCrossFade() {
        LayeredBuilder builder = new LayeredBuilder(ForkJoinPool.commonPool());
        builder.build(new LayeredBuilder.Request(5L, 1, LayeredWeather.CLEAR, 0.0, 0.0, 3_000.0, 1, true, false));
        // Far enough that chunks near the old place widen and ones near the new narrow.
        LayeredBuild moved = builder.build(new LayeredBuilder.Request(5L, 1, LayeredWeather.CLEAR, 900.0, 0.0, 3_000.0, 2, false, false));
        int appearing = 0;
        int going = 0;
        for (int face = 0; face < moved.faceCount(); face++) {
            int change = LayeredFaces.change(moved.faces()[face * 2 + 1]);
            appearing += change == LayeredFaces.APPEARING ? 1 : 0;
            going += change == LayeredFaces.GOING ? 1 : 0;
        }
        assertTrue(appearing > 0 && going > 0, "appearing " + appearing + ", going " + going);
        // The build after shows only steady faces again, and the old chunks are gone.
        LayeredBuild settled = builder.build(new LayeredBuilder.Request(5L, 1, LayeredWeather.CLEAR, 900.0, 0.0, 3_000.0, 3, false, false));
        for (int face = 0; face < settled.faceCount(); face++) {
            assertEquals(LayeredFaces.STEADY, LayeredFaces.change(settled.faces()[face * 2 + 1]));
        }
        assertTrue(settled.faceCount() < moved.faceCount());
    }

    @Test
    void depthInsideGrowsTowardTheMiddle() {
        LayeredBuilder builder = new LayeredBuilder(ForkJoinPool.commonPool());
        LayeredWeather storm = LayeredFieldTest.storm(0.0, 0.0, 1_500.0, false);
        LayeredBuild built = builder.build(new LayeredBuilder.Request(5L, 4, storm, 0.0, 0.0, 1_000.0, 1, true, false));
        double edge = built.depthInside(0.0, 0.5, 0.0, 32.0);
        double deeper = built.depthInside(0.0, 6.0, 0.0, 32.0);
        assertTrue(edge > 0.0 && edge < 1.0, "just over the floor: " + edge);
        assertTrue(deeper > edge, "deeper: " + deeper);
        assertEquals(0.0, built.depthInside(0.0, -10.0, 0.0, 32.0));
    }

    private static void fill(ChunkVoxels voxels, int fromX, int fromZ, int size, int bottom, int top) {
        for (int z = fromZ; z < fromZ + size; z++) {
            for (int x = fromX; x < fromX + size; x++) {
                if (x < -1 || z < -1 || x > ChunkKey.CELLS || z > ChunkKey.CELLS) {
                    continue;
                }
                voxels.low[ChunkVoxels.index(x, z)] |= StepBits.lowRange(bottom, top);
            }
        }
    }
}
