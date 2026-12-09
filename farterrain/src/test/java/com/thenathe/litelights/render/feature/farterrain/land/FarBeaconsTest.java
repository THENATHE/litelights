package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FarBeaconsTest {
    private static final FarBeacons.Beacon WHITE = new FarBeacons.Beacon(10, 64, 20, List.of(new FarBeacons.Section(0xF9FFFE, 300)));
    private static final FarBeacons.Beacon RED = new FarBeacons.Beacon(-40, 70, -3,
        List.of(new FarBeacons.Section(0xF9FFFE, 1), new FarBeacons.Section(0xB02E26, 250)));
    private static final FarBeacons.Beacon UNLIT_AT_WHITE = new FarBeacons.Beacon(10, 64, 20, List.of());

    @TempDir
    Path folder;

    @Test
    void aLineReadsBackAsItWasWritten() {
        assertEquals("-40 70 -3 f9fffe:1 b02e26:250", FarBeacons.format(RED));
        assertEquals(RED, FarBeacons.parse(FarBeacons.format(RED)));
    }

    @Test
    void linesThatArentBeaconsAreNotRead() {
        assertNull(FarBeacons.parse("1 2 3"), "no beam");
        assertNull(FarBeacons.parse("1 2 x ffffff:4"));
        assertNull(FarBeacons.parse("1 2 3 fffff:4"), "colour not six digits");
        assertNull(FarBeacons.parse("1 2 3 ffffff:0"), "no height");
        assertNull(FarBeacons.parse("1 2 3 ffffff"));
    }

    @Test
    void aStoreWithoutTheFileHasNoBeacons() {
        FarBeacons beacons = new FarBeacons(folder);
        assertEquals(0, beacons.load());
        assertEquals(0, beacons.size());
    }

    @Test
    void beaconsLastTheWorldBeingClosedAndOpened() throws IOException {
        FarBeacons first = new FarBeacons(folder);
        first.chunkSeen(0, 1, List.of(WHITE), true);
        first.chunkSeen(-3, -1, List.of(RED), true);
        first.flush();
        FarBeacons again = new FarBeacons(folder);
        assertEquals(2, again.load());
        assertEquals(2, again.size());
        assertTrue(again.all().contains(RED));
    }

    @Test
    void anotherVersionOrABadLineIsPassedOver() throws IOException {
        Files.writeString(folder.resolve(FarBeacons.FILE), "litelights far terrain beacons 2\n10 64 20 ffffff:3\n", StandardCharsets.UTF_8);
        assertEquals(0, new FarBeacons(folder).load());
        Files.writeString(folder.resolve(FarBeacons.FILE), "litelights far terrain beacons 1\nnonsense\n10 64 20 ffffff:3\n", StandardCharsets.UTF_8);
        FarBeacons beacons = new FarBeacons(folder);
        assertEquals(1, beacons.load());
        assertEquals(1, beacons.size());
    }

    @Test
    void aChunkSeenThisSessionKeepsWhatItSaysOverTheFile() throws IOException {
        FarBeacons first = new FarBeacons(folder);
        first.chunkSeen(0, 1, List.of(WHITE), true);
        first.flush();
        FarBeacons again = new FarBeacons(folder);
        again.chunkSeen(0, 1, List.of(), true);
        again.load();
        assertEquals(0, again.size(), "the beacon was broken before the store was read");
    }

    @Test
    void aBeaconNotYetCheckedKeepsItsBeamUntilTheChunkHasSettled() {
        FarBeacons beacons = new FarBeacons(folder);
        beacons.chunkSeen(0, 1, List.of(WHITE), true);
        int generation = beacons.generation();
        beacons.chunkSeen(0, 1, List.of(UNLIT_AT_WHITE), false);
        assertEquals(1, beacons.size());
        assertEquals(generation, beacons.generation(), "nothing changed");
        beacons.chunkSeen(0, 1, List.of(UNLIT_AT_WHITE), true);
        assertEquals(0, beacons.size());
        assertFalse(beacons.generation() == generation);
    }

    @Test
    void noBeaconsLeftDeletesTheFile() throws IOException {
        FarBeacons beacons = new FarBeacons(folder);
        beacons.chunkSeen(0, 1, List.of(WHITE), true);
        beacons.flush();
        assertTrue(Files.exists(folder.resolve(FarBeacons.FILE)));
        beacons.chunkSeen(0, 1, List.of(), true);
        beacons.flush();
        assertFalse(Files.exists(folder.resolve(FarBeacons.FILE)));
    }
}
