package com.thenathe.litelights.render.shadow;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;

/**
 * Packs caster quads into the {@link CasterMesh} vertex layout and hashes them as it goes.
 * Not thread-safe; each worker thread uses its own.
 *
 * <p>A vertex is written as one long (x, y, z, flags) and one int (u, v), little-endian, which is
 * the same twelve bytes as six shorts. The hash takes those two words, each mixed in with a multiply
 * and a rotation, so every bit of the geometry reaches the whole hash.
 */
final class CasterMeshWriter {
    private static final long HASH_START = 0xcbf29ce484222325L;
    private static final long HASH_MULTIPLIER = 0x9E3779B97F4A7C15L;
    private static final VarHandle LONGS = MethodHandles.byteArrayViewVarHandle(long[].class, ByteOrder.LITTLE_ENDIAN);
    private static final VarHandle INTS = MethodHandles.byteArrayViewVarHandle(int[].class, ByteOrder.LITTLE_ENDIAN);

    private final CasterArrayPool arrays;
    private byte[] data = new byte[CasterMesh.QUAD_SIZE * 256];
    private int size;
    private int quadCount;
    private long hash = HASH_START;

    CasterMeshWriter(CasterArrayPool arrays) {
        this.arrays = arrays;
    }

    void reset() {
        size = 0;
        quadCount = 0;
        hash = HASH_START;
    }

    /** Adds one vertex: section-local position in blocks, atlas texture coordinates, flags. */
    void vertex(float x, float y, float z, float u, float v, int flags) {
        ensureCapacity(CasterMesh.VERTEX_SIZE);
        long position = encodePosition(x) | (long) encodePosition(y) << 16 | (long) encodePosition(z) << 32 | (long) (flags & 0xFFFF) << 48;
        int texture = encodeUnit(u) | encodeUnit(v) << 16;
        LONGS.set(data, size, position);
        INTS.set(data, size + 8, texture);
        size += CasterMesh.VERTEX_SIZE;
        hash = Long.rotateLeft((hash ^ position) * HASH_MULTIPLIER, 29);
        hash = Long.rotateLeft((hash ^ (texture & 0xFFFFFFFFL)) * HASH_MULTIPLIER, 29);
    }

    void endQuad() {
        quadCount++;
    }

    CasterMesh finish(long sectionKey) {
        if (quadCount == 0) {
            return CasterMesh.empty(sectionKey);
        }
        if (size != quadCount * CasterMesh.QUAD_SIZE) {
            throw new IllegalStateException(size + " bytes written for " + quadCount + " quads");
        }
        byte[] vertices = arrays.take(size);
        System.arraycopy(data, 0, vertices, 0, size);
        return new CasterMesh(sectionKey, vertices, quadCount, hash ^ quadCount);
    }

    static int encodePosition(float blocks) {
        int value = Math.round((blocks + CasterMesh.POSITION_OFFSET) * CasterMesh.POSITION_SCALE);
        return Math.clamp(value, 0, 0xFFFF);
    }

    static int encodeUnit(float value) {
        return Math.clamp(Math.round(value * 65535.0f), 0, 0xFFFF);
    }

    private void ensureCapacity(int extra) {
        if (size + extra > data.length) {
            data = Arrays.copyOf(data, Math.max(data.length * 2, size + extra));
        }
    }
}
