package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

/**
 * Letting go of meshes when video memory is full (MeshEviction), as FarLandSession.allocate does
 * it: the keys chosen first, then each removed. In 1.3.2 the map's own entries were copied and
 * walked while removing, which read the wrong meshes or none (the owner's log, 2026-12-12: "Cannot
 * read field wantedAt" six times in eleven minutes, each one closing far terrain).
 */
class MeshEvictionTest {
    /** A mesh as far as eviction cares: when it was last wanted, and which tile it was made for. */
    private record Mesh(long tile, long wantedAt) {
    }

    @Test
    void lettingGoOfTheOldestLeavesEveryOtherMeshWithItsOwnTile() {
        Random random = new Random(133);
        Long2ObjectOpenHashMap<Mesh> meshes = new Long2ObjectOpenHashMap<>();
        Map<Long, Mesh> expected = new HashMap<>();
        for (int i = 0; i < 4000; i++) {
            long tile = TileKey.of(random.nextInt(4), random.nextInt(400) - 200, random.nextInt(400) - 200);
            Mesh mesh = new Mesh(tile, random.nextInt(10_000));
            meshes.put(tile, mesh);
            expected.put(tile, mesh);
        }

        List<Long> oldest = MeshEviction.oldestBefore(meshes, Mesh::wantedAt, 5_000L, 64);
        assertEquals(64, oldest.size());
        long previous = Long.MIN_VALUE;
        for (long key : oldest) {
            Mesh removed = meshes.remove(key);
            assertSame(expected.remove(key), removed, "each key lets go of its own mesh");
            assertTrue(removed.wantedAt() >= previous, "oldest first");
            assertTrue(removed.wantedAt() <= 5_000L, "only meshes not wanted since the cutoff");
            previous = removed.wantedAt();
        }
        assertEquals(expected.size(), meshes.size());
        expected.forEach((tile, mesh) -> assertSame(mesh, meshes.get((long) tile), "a mesh kept still belongs to its tile"));
        for (Mesh kept : meshes.values()) {
            assertTrue(kept.wantedAt() >= previous, "nothing older than what was let go is kept");
        }
    }

    @Test
    void meshesWantedSinceTheCutoffAreNeverLetGo() {
        Long2ObjectOpenHashMap<Mesh> meshes = new Long2ObjectOpenHashMap<>();
        for (int i = 0; i < 100; i++) {
            meshes.put(TileKey.of(0, i, -i), new Mesh(TileKey.of(0, i, -i), 9_000L + i));
        }
        assertTrue(MeshEviction.oldestBefore(meshes, Mesh::wantedAt, 5_000L, 64).isEmpty());
        assertEquals(100, meshes.size());
    }
}
