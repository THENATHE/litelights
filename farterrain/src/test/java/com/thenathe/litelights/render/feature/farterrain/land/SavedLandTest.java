package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SavedLandTest {
    @TempDir
    Path folder;

    @Test
    void theChunksARegionHoldsComeFromItsHeader() throws IOException {
        ByteBuffer header = ByteBuffer.allocate(8192);
        // Entry index = x + z * 32: chunks (0, 0), (5, 1) and (31, 31) stored.
        header.putInt(0, 0x00000201);
        header.putInt((5 + 32) * 4, 0x00000301);
        header.putInt(1023 * 4, 0x00000401);
        Path file = folder.resolve("r.-1.2.mca");
        Files.write(file, header.array());
        List<ChunkPos> held = SavedLand.heldChunks(file, -1, 2);
        assertEquals(List.of(new ChunkPos(-32, 64), new ChunkPos(-27, 65), new ChunkPos(-1, 95)), held);
    }

    @Test
    void aShortOrMissingFileHoldsNothing() throws IOException {
        Path file = folder.resolve("r.0.0.mca");
        Files.write(file, new byte[10]);
        assertEquals(List.of(), SavedLand.heldChunks(file, 0, 0));
        assertEquals(List.of(), SavedLand.heldChunks(folder.resolve("r.9.9.mca"), 9, 9));
    }
}
