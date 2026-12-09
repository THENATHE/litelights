package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CoarseDueTest {
    private static final long NOW = 1_000_000L;

    private static List<String> lines(Path folder) throws IOException {
        return Files.readAllLines(folder.resolve(CoarseDue.FILE), StandardCharsets.UTF_8);
    }

    @Test
    void tilesLeftDueAreDueAtOnceWhenTheStoreOpensAgain(@TempDir Path folder) throws IOException {
        CoarseDue due = new CoarseDue(folder);
        long near = TileKey.of(1, -3, 7);
        long far = TileKey.of(5, 12, -40);
        due.put(far, NOW + 2000);
        due.put(near, NOW + 2000);
        due.flush(() -> { });
        assertTrue(due.dueBy(NOW).isEmpty(), "still waiting in this session");

        CoarseDue reopened = new CoarseDue(folder);
        assertEquals(2, reopened.load(NOW + 10));
        assertEquals(List.of(near, far), reopened.dueBy(NOW + 10), "due at once, lowest level first");
    }

    @Test
    void aStoreFromBeforeHasNothingDueAndIsLeftAsItWas(@TempDir Path folder) throws IOException {
        // A 1.2.4 store: tables and regions, no list.
        FarStore store = new FarStore(folder);
        store.open();
        store.write(TileKey.of(0, 2, 2), TestLooks.flatLand(64, 10), new TestLooks());
        store.flush();
        Set<String> before = files(folder);
        CoarseDue due = new CoarseDue(folder);
        assertEquals(0, due.load(NOW));
        assertTrue(due.isEmpty());
        due.flush(() -> { });
        assertEquals(before, files(folder), "nothing written while nothing is due");
        FarStore again = new FarStore(folder);
        again.open();
        assertEquals(1, again.tileCount());
    }

    private static Set<String> files(Path folder) throws IOException {
        try (Stream<Path> walk = Files.walk(folder)) {
            return walk.filter(Files::isRegularFile).map(path -> folder.relativize(path).toString()).collect(Collectors.toSet());
        }
    }

    @Test
    void aTileBuiltStaysListedUntilItsDataIsOnDisk(@TempDir Path folder) throws IOException {
        CoarseDue due = new CoarseDue(folder);
        long built = TileKey.of(2, 1, 1);
        long waiting = TileKey.of(3, 0, 0);
        due.put(built, NOW);
        due.put(waiting, NOW + 2000);
        due.building(built);
        boolean[] checked = {false};
        due.flush(() -> {
            // A crash while the regions are written: the list on disk still has both.
            CoarseDue crashed = new CoarseDue(folder);
            assertEquals(2, crashed.load(NOW));
            checked[0] = true;
        });
        assertTrue(checked[0]);
        CoarseDue after = new CoarseDue(folder);
        assertEquals(1, after.load(NOW));
        assertEquals(List.of(waiting), after.dueBy(NOW));
    }

    @Test
    void aFailedRegionWriteKeepsEverythingListed(@TempDir Path folder) throws IOException {
        CoarseDue due = new CoarseDue(folder);
        long built = TileKey.of(1, 5, 5);
        due.put(built, NOW);
        due.building(built);
        try {
            due.flush(() -> {
                throw new IOException("disk full");
            });
        } catch (IOException expected) {
            // The store reports it; the list stays as it was before the regions.
        }
        assertEquals(1, new CoarseDue(folder).load(NOW));
    }

    @Test
    void theListGoesOnceNothingIsDue(@TempDir Path folder) throws IOException {
        CoarseDue due = new CoarseDue(folder);
        long tile = TileKey.of(4, -1, -1);
        due.put(tile, NOW);
        due.flush(() -> { });
        assertTrue(Files.exists(folder.resolve(CoarseDue.FILE)));
        due.building(tile);
        due.flush(() -> { });
        assertFalse(Files.exists(folder.resolve(CoarseDue.FILE)));
    }

    @Test
    void anotherVersionOrABadLineIsPassedOver(@TempDir Path folder) throws IOException {
        CoarseDue due = new CoarseDue(folder);
        due.put(TileKey.of(1, 0, 0), NOW);
        due.flush(() -> { });
        List<String> written = lines(folder);
        assertEquals("litelights far terrain coarse-due 1", written.get(0));
        assertEquals("1 0 0", written.get(1));

        Files.write(folder.resolve(CoarseDue.FILE), List.of("litelights far terrain coarse-due 2", "1 0 0"), StandardCharsets.UTF_8);
        assertEquals(0, new CoarseDue(folder).load(NOW), "a version this one doesn't know");

        Files.write(folder.resolve(CoarseDue.FILE),
            List.of("litelights far terrain coarse-due 1", "1 0 0", "nonsense", "0 1 1", "9 1 1", "2 x 3", "", "2 -4 9"), StandardCharsets.UTF_8);
        CoarseDue mixed = new CoarseDue(folder);
        assertEquals(2, mixed.load(NOW), "level 0 has no coarse build and level 9 doesn't exist");
        assertEquals(List.of(TileKey.of(1, 0, 0), TileKey.of(2, -4, 9)), mixed.dueBy(NOW));

        Files.write(folder.resolve(CoarseDue.FILE), new byte[0]);
        assertEquals(0, new CoarseDue(folder).load(NOW), "an empty file");
    }
}
