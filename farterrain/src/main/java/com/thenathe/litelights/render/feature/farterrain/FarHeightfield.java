package com.thenathe.litelights.render.feature.farterrain;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

/**
 * The top surface of every loaded block column around the camera, for Advanced far shadows: one
 * R16 texel per column, holding how far the column's top surface is above the level's floor (0 =
 * nothing known, or nothing there).
 *
 * <p>The texture wraps: column (x, z) lives at (x mod 2048, z mod 2048), so the camera can move
 * without anything being copied, and 128 x 128 chunk slots cover far more than the largest render
 * distance (32 chunks either way). Each slot remembers which chunk it holds. A chunk is written when
 * it loads, when a block in it changes and when the texture is first made; it is cleared when it
 * unloads. Never rebuilt from scratch per frame: at most {@link #CHUNKS_PER_FRAME} chunks are
 * written a frame. 8 MiB of video memory while Advanced is chosen, none otherwise.
 *
 * <p>Heights come from the client chunks' own WORLD_SURFACE heightmaps, which the server sends and
 * the client keeps up to date as blocks change: the highest block that isn't air, leaves included.
 *
 * <p>Beside it, for the march to skip empty space: a 128 x 128 texture with each chunk slot's highest
 * texel, written with the slot (32 KiB), and the highest texel of all ({@link #highest}). Both only
 * ever hold the maximum of what the full texture holds, so a ray that clears them clears every
 * column under them.
 */
final class FarHeightfield implements AutoCloseable {
    static final int SIZE = 2048;
    private static final int SLOTS = SIZE / 16;
    private static final int CHUNKS_PER_FRAME = 32;
    private static final long EMPTY = Long.MIN_VALUE;

    private final long[] slotChunk = new long[SLOTS * SLOTS];
    private final Highest highest = new Highest(SLOTS * SLOTS);
    private final LongLinkedOpenHashSet pending = new LongLinkedOpenHashSet();
    private @Nullable GpuTexture texture;
    private @Nullable GpuTextureView view;
    private @Nullable GpuTexture maxima;
    private @Nullable GpuTextureView maximaView;
    private @Nullable ByteBuffer slotTexel;
    private @Nullable ClientLevel level;
    private @Nullable ByteBuffer chunkTexels;
    private int minY;

    FarHeightfield() {
        Arrays.fill(slotChunk, EMPTY);
    }

    /**
     * Makes the texture if needed and writes up to a frame's share of pending chunks. When the
     * texture is new (or the level changed), every loaded chunk within reach is queued.
     */
    void update(ClientLevel currentLevel, int cameraChunkX, int cameraChunkZ, int renderDistance) {
        if (texture == null || currentLevel != level) {
            create(currentLevel);
            queueLoaded(currentLevel, cameraChunkX, cameraChunkZ, renderDistance);
        }
        int written = 0;
        while (!pending.isEmpty() && written < CHUNKS_PER_FRAME) {
            long key = pending.removeFirstLong();
            write(currentLevel, ChunkPos.getX(key), ChunkPos.getZ(key));
            written++;
        }
    }

    void chunkChanged(int chunkX, int chunkZ) {
        if (texture != null) {
            pending.add(ChunkPos.pack(chunkX, chunkZ));
        }
    }

    /** The level's floor: a texel's value is its column's top surface above this. */
    float minY() {
        return minY;
    }

    /** How far from the camera the texture holds the land, in blocks. */
    float reach() {
        return (SIZE / 2) - 16;
    }

    @Nullable GpuTextureView view() {
        return view;
    }

    /** Each chunk slot's highest texel, one texel per slot. */
    @Nullable GpuTextureView maximaView() {
        return maximaView;
    }

    /**
     * The highest texel the texture holds anywhere (a column's top above the floor, 0 for none). Never
     * lower than any texel: a slot that drops below it has it worked out again here.
     */
    int highest() {
        return highest.get();
    }

    /**
     * Each slot's highest texel and the highest of them all, kept as slots are written. The overall
     * highest is worked out again only when the slot that held it comes down, so it is always at
     * least every slot's value.
     */
    static final class Highest {
        private final char[] slots;
        private int highest;
        private boolean stale;

        Highest(int slotCount) {
            slots = new char[slotCount];
        }

        void note(int slot, char value) {
            char before = slots[slot];
            slots[slot] = value;
            if (value >= highest) {
                highest = value;
            } else if (before == highest) {
                // The slot that held the highest texel came down: the rest may all be lower.
                stale = true;
            }
        }

        char slot(int index) {
            return slots[index];
        }

        int get() {
            if (stale) {
                int most = 0;
                for (char slot : slots) {
                    most = Math.max(most, slot);
                }
                highest = most;
                stale = false;
            }
            return highest;
        }

        void clear() {
            Arrays.fill(slots, (char) 0);
            highest = 0;
            stale = false;
        }
    }

    private void create(ClientLevel currentLevel) {
        if (texture == null) {
            var device = RenderSystem.getDevice();
            texture = device.createTexture("LiteLights far heightfield", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                GpuFormat.R16_UNORM, SIZE, SIZE, 1, 1);
            view = device.createTextureView(texture);
            maxima = device.createTexture("LiteLights far heightfield maxima", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                GpuFormat.R16_UNORM, SLOTS, SLOTS, 1, 1);
            maximaView = device.createTextureView(maxima);
            chunkTexels = MemoryUtil.memAlloc(16 * 16 * 2).order(ByteOrder.LITTLE_ENDIAN);
            slotTexel = MemoryUtil.memAlloc(4).order(ByteOrder.LITTLE_ENDIAN);
        }
        level = currentLevel;
        minY = currentLevel.getMinY();
        Arrays.fill(slotChunk, EMPTY);
        highest.clear();
        pending.clear();
        clearTexture();
    }

    private void queueLoaded(ClientLevel currentLevel, int cameraChunkX, int cameraChunkZ, int renderDistance) {
        int radius = Math.min(renderDistance + 1, SLOTS / 2 - 1);
        for (int ring = 0; ring <= radius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) == ring
                        && currentLevel.getChunkSource().getChunk(cameraChunkX + dx, cameraChunkZ + dz, ChunkStatus.FULL, false) != null) {
                        pending.add(ChunkPos.pack(cameraChunkX + dx, cameraChunkZ + dz));
                    }
                }
            }
        }
    }

    /** Writes a chunk's 16 x 16 heights into its slot, or clears the slot if the chunk isn't loaded. */
    private void write(ClientLevel currentLevel, int chunkX, int chunkZ) {
        ByteBuffer texels = chunkTexels;
        if (texture == null || texels == null || maxima == null || slotTexel == null) {
            return;
        }
        int slot = (chunkZ & (SLOTS - 1)) * SLOTS + (chunkX & (SLOTS - 1));
        long key = ChunkPos.pack(chunkX, chunkZ);
        LevelChunk chunk = currentLevel.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        if (chunk == null) {
            if (slotChunk[slot] != key) {
                return;
            }
            slotChunk[slot] = EMPTY;
            MemoryUtil.memSet(texels, 0);
        } else {
            slotChunk[slot] = key;
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    // The first free height above the column: its top surface. An empty column gives the floor, 0.
                    int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                    texels.putShort((z * 16 + x) * 2, encode(top, minY));
                }
            }
        }
        highest.note(slot, slotHighest(texels));
        // The slot is written with its neighbour in the pair, from the values kept here: a write of
        // two bytes put the uploads after it out of four-byte step, which lost the GPU device.
        int pairStart = slot & ~1;
        slotTexel.putShort(0, (short) highest.slot(pairStart));
        slotTexel.putShort(2, (short) highest.slot(pairStart + 1));
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.writeToTexture(texture, texels, 0, 0, (chunkX & (SLOTS - 1)) * 16, (chunkZ & (SLOTS - 1)) * 16, 16, 16);
        encoder.writeToTexture(maxima, slotTexel, 0, 0, (chunkX & (SLOTS - 1)) & ~1, chunkZ & (SLOTS - 1), 2, 1);
    }

    /** The highest of a chunk's 256 texels (unsigned). */
    static char slotHighest(ByteBuffer texels) {
        char most = 0;
        for (int i = 0; i < 256; i++) {
            char texel = (char) texels.getShort(i * 2);
            if (texel > most) {
                most = texel;
            }
        }
        return most;
    }


    /** A column's texel: its top surface above the floor, 0 for an empty column, clamped to 16 bits. */
    static short encode(int topSurface, int floor) {
        return (short) Math.clamp(topSurface - floor, 0, 65535);
    }

    /** The texel a block column lives in, on one axis: the texture wraps every SIZE blocks. */
    static int texel(int blockCoordinate) {
        return blockCoordinate & (SIZE - 1);
    }

    private void clearTexture() {
        ByteBuffer row = MemoryUtil.memCalloc(SIZE * 16 * 2);
        try {
            var encoder = RenderSystem.getDevice().createCommandEncoder();
            for (int y = 0; y < SIZE; y += 16) {
                encoder.writeToTexture(texture, row, 0, 0, 0, y, SIZE, 16);
            }
            // SLOTS x SLOTS texels of two bytes fit in the zeros of one band of rows.
            encoder.writeToTexture(maxima, row.slice(0, SLOTS * SLOTS * 2), 0, 0, 0, 0, SLOTS, SLOTS);
        } finally {
            MemoryUtil.memFree(row);
        }
    }

    @Override
    public void close() {
        if (texture == null) {
            // Nothing was made, or it is closed already: the slots and the queue only fill while the
            // texture exists. Far shadows call this every frame unless Advanced is chosen.
            return;
        }
        if (view != null) {
            view.close();
            view = null;
        }
        if (texture != null) {
            texture.close();
            texture = null;
        }
        if (maximaView != null) {
            maximaView.close();
            maximaView = null;
        }
        if (maxima != null) {
            maxima.close();
            maxima = null;
        }
        if (chunkTexels != null) {
            MemoryUtil.memFree(chunkTexels);
            chunkTexels = null;
        }
        if (slotTexel != null) {
            MemoryUtil.memFree(slotTexel);
            slotTexel = null;
        }
        level = null;
        pending.clear();
        Arrays.fill(slotChunk, EMPTY);
        highest.clear();
    }
}
