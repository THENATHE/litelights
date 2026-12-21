package com.thenathe.litelights.render.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.loader.api.Version;
import net.fabricmc.loader.api.VersionParsingException;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * The optional Joinery integration without Joinery's code: which versions are asked at all, a
 * failed call that switches the asking off for good, and the update to the same block that still
 * rebuilds a section's casters.
 */
class SharedSpacesTest {
    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    private static boolean supported(String version) throws VersionParsingException {
        return JoineryVersion.atLeast(Optional.of(Version.parse(version)), JoineryVersion.MINIMUM);
    }

    @Test
    void joinery020AndLaterAreAsked() throws VersionParsingException {
        assertEquals("0.2.0", JoineryVersion.MINIMUM);
        assertTrue(supported("0.2.0+26.4"));
        assertTrue(supported("0.2.1+26.4"));
        assertTrue(supported("0.3.0+26.4"));
        assertTrue(supported("1.0.0+26.5"));
    }

    @Test
    void olderOrNoJoineryIsNotAsked() throws VersionParsingException {
        assertFalse(supported("0.1.0+26.4"), "the last before the API");
        assertFalse(supported("0.2.0-beta.1+26.4"));
        assertFalse(JoineryVersion.atLeast(Optional.empty(), JoineryVersion.MINIMUM));
    }

    @Test
    void withoutJoineryNothingIsAskedOrRebuilt() {
        SharedSpaces spaces = new SharedSpaces(null);
        List<BlockState> seen = new ArrayList<>();
        assertFalse(spaces.active());
        assertEquals(0, spaces.forEachPiece(null, BlockPos.ZERO, Blocks.LANTERN.defaultBlockState(), (state, x, y, z) -> seen.add(state)));
        assertTrue(seen.isEmpty());
        assertFalse(spaces.rebuildsUnchangedBlock(Blocks.LANTERN.defaultBlockState()));
    }

    @Test
    void piecesArePassedOnWithTheirPlaces() {
        BlockState slab = Blocks.OAK_SLAB.defaultBlockState();
        BlockState lantern = Blocks.LANTERN.defaultBlockState();
        SharedSpaces spaces = new SharedSpaces((level, pos, host, visitor) -> {
            visitor.piece(host, 0, 0, 0);
            visitor.piece(lantern, 0, 0.5f, 0);
            return 2;
        });
        List<String> seen = new ArrayList<>();
        int count = spaces.forEachPiece(null, BlockPos.ZERO, slab, (state, x, y, z) -> seen.add(state.getBlock() + " " + y));
        assertEquals(2, count);
        assertEquals(List.of(slab.getBlock() + " 0.0", lantern.getBlock() + " 0.5"), seen);
    }

    @Test
    void aFailedCallIsMadeOnceAndThenNeverAgain() {
        int[] calls = {0};
        SharedSpaces spaces = new SharedSpaces((level, pos, host, visitor) -> {
            calls[0]++;
            throw new IllegalStateException("Joinery changed");
        });
        BlockState lantern = Blocks.LANTERN.defaultBlockState();
        assertTrue(spaces.active());
        assertTrue(spaces.rebuildsUnchangedBlock(lantern));
        assertEquals(0, spaces.forEachPiece(null, BlockPos.ZERO, lantern, (state, x, y, z) -> { }));
        assertFalse(spaces.active());
        assertEquals(0, spaces.forEachPiece(null, BlockPos.ZERO, lantern, (state, x, y, z) -> { }));
        assertEquals(1, calls[0]);
        assertFalse(spaces.rebuildsUnchangedBlock(lantern), "after a failure, as without Joinery");
    }

    @Test
    void aMissingJoineryClassSwitchesItOffToo() {
        SharedSpaces spaces = new SharedSpaces((level, pos, host, visitor) -> {
            throw new NoSuchMethodError("piecesAt");
        });
        assertEquals(0, spaces.forEachPiece(null, BlockPos.ZERO, Blocks.LANTERN.defaultBlockState(), (state, x, y, z) -> { }));
        assertFalse(spaces.active());
    }

    @Test
    void sameBlockUpdatesRebuildOnlyBlocksWithoutBlockEntities() {
        SharedSpaces spaces = new SharedSpaces((level, pos, host, visitor) -> 0);
        assertTrue(spaces.rebuildsUnchangedBlock(Blocks.LANTERN.defaultBlockState()));
        assertTrue(spaces.rebuildsUnchangedBlock(Blocks.OAK_FENCE.defaultBlockState()));
        assertTrue(spaces.rebuildsUnchangedBlock(Blocks.STONE_SLAB.defaultBlockState()));
        // Signs and chests send most of the other updates to the same block; they are never a host.
        assertFalse(spaces.rebuildsUnchangedBlock(Blocks.OAK_SIGN.defaultBlockState()));
        assertFalse(spaces.rebuildsUnchangedBlock(Blocks.CHEST.defaultBlockState()));
    }
}
