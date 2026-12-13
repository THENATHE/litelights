package com.thenathe.litelights.render.feature.particles;

import com.thenathe.litelights.render.RenderSettings.ParticleDensity;
import java.util.Arrays;

/**
 * New particles asked for during one tick, handed to the simulation with the next step. Spawners
 * call {@link #room} first so the cap holds before anything is queued; {@link #add} refuses once
 * the queue or the cap is full.
 *
 * <p>Part of each category's cap is kept for spawns near the camera ({@link #NEAR_RESERVE_SHARE}
 * within {@link #NEAR_RADIUS} blocks across): a spawn further out is refused once the room left in
 * its category is down to that share, so a full category's last places go to the particles that
 * are seen largest. The idea is from Vectors 1.6.0 (MIT; CREDITS.md), whose particle budget keeps
 * half of its admissions for effects within 16 blocks; the rule here is LiteLights' own. The haze
 * kinds are left out: their puffs are spawned in a ring kept away from the camera on purpose, and
 * weather keeps room of its own for them. Splashes and ripples are made by the simulation from
 * landing drops, not queued, so nothing here touches them.
 */
public final class SpawnQueue {
    /** Dense rain in a thunderstorm asks for about a thousand drops a tick; Fill at a distance asks more. */
    static final int BASE_CAPACITY = 4096;
    /** How far across from the camera a spawn counts as near, in blocks. */
    static final double NEAR_RADIUS = 16.0;
    /** The share of each category's cap that spawns further out than {@link #NEAR_RADIUS} can't take. */
    static final float NEAR_RESERVE_SHARE = 0.25f;

    int count;
    private int capacity;
    double[] x;
    double[] y;
    double[] z;
    float[] velocityX;
    float[] velocityY;
    float[] velocityZ;
    float[] size;
    int[] lifetime;
    int[] color;
    int[] light;
    int[] seed;
    ParticleKind[] kind;
    private final int[] queuedPerCategory = new int[ParticleCategory.values().length];

    private ParticleDensity amount = ParticleDensity.OFF;
    private final float[] capScales = ParticleBudget.unscaled();
    // The caps for this tick, worked out once in begin: room() is asked for every spawn attempt.
    private final int[] categoryCaps = new int[ParticleCategory.values().length];
    private int totalCap;
    private int[] alivePerCategory = new int[ParticleCategory.values().length];
    private int aliveTotal;
    private final int[] nearReserves = new int[ParticleCategory.values().length];
    private double cameraX;
    private double cameraZ;
    private boolean reservingNear = true;
    private int farRefused;

    public SpawnQueue() {
        allocate(BASE_CAPACITY);
    }

    /**
     * Makes room for {@code wanted} spawns a tick (never below the base capacity). Only between
     * ticks: whatever is queued is dropped.
     */
    void ensureCapacity(int wanted) {
        int target = Math.max(BASE_CAPACITY, wanted);
        if (target != capacity) {
            allocate(target);
        }
    }

    int capacity() {
        return capacity;
    }

    private void allocate(int newCapacity) {
        capacity = newCapacity;
        count = 0;
        x = new double[newCapacity];
        y = new double[newCapacity];
        z = new double[newCapacity];
        velocityX = new float[newCapacity];
        velocityY = new float[newCapacity];
        velocityZ = new float[newCapacity];
        size = new float[newCapacity];
        lifetime = new int[newCapacity];
        color = new int[newCapacity];
        light = new int[newCapacity];
        seed = new int[newCapacity];
        kind = new ParticleKind[newCapacity];
    }

    /** Starts a tick's spawning against the live counts of the published state, every category at its base share. */
    void begin(ParticleDensity currentAmount, int[] alivePerCategoryNow, int aliveTotalNow) {
        Arrays.fill(capScales, 1.0f);
        start(currentAmount, alivePerCategoryNow, aliveTotalNow);
    }

    /** As above, with each category's share of the cap multiplied by its scale (by ordinal; see {@link ParticleBudget}). */
    void begin(ParticleDensity currentAmount, float[] currentCapScales, int[] alivePerCategoryNow, int aliveTotalNow) {
        System.arraycopy(currentCapScales, 0, capScales, 0, capScales.length);
        start(currentAmount, alivePerCategoryNow, aliveTotalNow);
    }

    private void start(ParticleDensity currentAmount, int[] alivePerCategoryNow, int aliveTotalNow) {
        count = 0;
        farRefused = 0;
        Arrays.fill(queuedPerCategory, 0);
        amount = currentAmount;
        alivePerCategory = alivePerCategoryNow;
        aliveTotal = aliveTotalNow;
        totalCap = ParticleBudget.totalCap(amount, capScales);
        for (ParticleCategory category : ParticleCategory.values()) {
            int cap = ParticleBudget.categoryCap(amount, category, capScales);
            categoryCaps[category.ordinal()] = cap;
            nearReserves[category.ordinal()] = Math.round(cap * NEAR_RESERVE_SHARE);
        }
    }

    /**
     * Where the camera is this tick, for the near reserve; {@code reserve} false leaves the whole cap
     * open to every spawn, as up to 1.3.3 (the A/B timing switch {@code particles.no_near_reserve}).
     */
    void camera(double x, double z, boolean reserve) {
        cameraX = x;
        cameraZ = z;
        reservingNear = reserve;
    }

    /** Spawns refused this tick because they were outside the near radius while the room left was the near reserve. */
    int farRefused() {
        return farRefused;
    }

    /** Whether a spawn at (x, z) may take the room left in its category: always near the camera, and further out above the near reserve. */
    boolean admits(ParticleKind particleKind, double posX, double posZ) {
        if (!reservingNear || particleKind.haze != ParticleKind.Haze.NONE) {
            return true;
        }
        double offsetX = posX - cameraX;
        double offsetZ = posZ - cameraZ;
        if (offsetX * offsetX + offsetZ * offsetZ <= NEAR_RADIUS * NEAR_RADIUS) {
            return true;
        }
        return roomInCap(particleKind.category) > nearReserves[particleKind.category.ordinal()];
    }

    /** How many more of this category may be queued this tick. */
    public int room(ParticleCategory category) {
        return Math.min(roomInCap(category), capacity - count);
    }

    /**
     * How many more of this category the cap allows, leaving out how full this tick's queue is:
     * for spawners that keep part of the cap free for others.
     */
    public int roomInCap(ParticleCategory category) {
        int ordinal = category.ordinal();
        int categoryRoom = categoryCaps[ordinal] - alivePerCategory[ordinal] - queuedPerCategory[ordinal];
        int totalRoom = totalCap - aliveTotal - count;
        return Math.max(0, Math.min(categoryRoom, totalRoom));
    }

    /** The most this category may hold at the current amount. */
    public int categoryCap(ParticleCategory category) {
        return categoryCaps[category.ordinal()];
    }

    /** Spawn rates are multiplied by this (Full 1, Sparse less, Off 0). */
    public float rateScale() {
        return ParticleBudget.spawnScale(amount);
    }

    /** Fireflies' spawn rates are multiplied by this: they follow the amount less steeply. */
    public float fireflyRateScale() {
        return ParticleBudget.fireflySpawnScale(amount);
    }

    public boolean add(ParticleKind particleKind, double posX, double posY, double posZ,
                       float speedX, float speedY, float speedZ, float particleSize, int particleLifetime,
                       int particleColor, int particleLight, int particleSeed) {
        if (room(particleKind.category) <= 0) {
            return false;
        }
        if (!admits(particleKind, posX, posZ)) {
            farRefused++;
            return false;
        }
        int index = count++;
        kind[index] = particleKind;
        x[index] = posX;
        y[index] = posY;
        z[index] = posZ;
        velocityX[index] = speedX;
        velocityY[index] = speedY;
        velocityZ[index] = speedZ;
        size[index] = particleSize;
        lifetime[index] = particleLifetime;
        color[index] = particleColor;
        light[index] = particleLight;
        seed[index] = particleSeed;
        queuedPerCategory[particleKind.category.ordinal()]++;
        return true;
    }
}
