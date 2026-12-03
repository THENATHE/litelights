package com.thenathe.litelights.config;

/**
 * The rules for a typed shadow map size (Detail: Custom): how a typed number is rounded, the
 * largest size allowed, the video memory a size takes and the mob map that goes with it. The
 * renderer reports the device's limit and the size really in use, so the settings row can show them.
 */
public final class ShadowMapSizes {
    /** Custom sizes are whole multiples of this. */
    public static final int STEP = 512;
    public static final int SMALLEST = STEP;
    /**
     * Never larger than this, whatever the device reports: some report 32768 or 65536 for depth
     * textures, and two maps that size would take 8 or 32 GiB. OpenGL drivers often don't refuse a
     * texture they can't really hold, so the size is held to one that a large card can.
     */
    public static final int LARGEST = 16384;
    private static final long BYTES_PER_TEXEL = 4L;

    private static volatile int deviceLimit = LARGEST;
    private static volatile int inUse;

    private ShadowMapSizes() {
    }

    /**
     * A typed size as the map will be made: to the nearest multiple of {@link #STEP}, halves rounding
     * up (5000 becomes 5120, 5376 becomes 5632), then held between {@link #SMALLEST} and {@code largest}.
     */
    public static int round(long typed, int largest) {
        long nearest = Math.floorDiv(typed + STEP / 2, STEP) * STEP;
        return (int) Math.clamp(nearest, SMALLEST, Math.max(SMALLEST, largest));
    }

    /** {@link #round(long, int)} up to the largest size this device allows. */
    public static int round(long typed) {
        return round(typed, largestAllowed());
    }

    /** The largest custom size: {@link #LARGEST}, or the device's limit for depth textures when lower. */
    public static int largestAllowed() {
        return Math.max(SMALLEST, Math.min(LARGEST, deviceLimit) / STEP * STEP);
    }

    /** The sun map's video memory: two depth textures of four bytes a texel. */
    public static long sunMapBytes(int size) {
        return 2L * size * size * BYTES_PER_TEXEL;
    }

    /** The mob map's size for a sun map of this size: 2048 from 4096 up, 1024 below. */
    public static int mobMapSize(int sunMapSize) {
        return sunMapSize >= 4096 ? 2048 : 1024;
    }

    /** From the renderer once the device exists: the largest depth texture it can make. */
    public static void setDeviceLimit(int texels) {
        deviceLimit = texels;
    }

    /** From the renderer: the size of the sun map really made, 0 while there is none. */
    public static void setInUse(int size) {
        inUse = size;
    }

    public static int inUse() {
        return inUse;
    }
}
