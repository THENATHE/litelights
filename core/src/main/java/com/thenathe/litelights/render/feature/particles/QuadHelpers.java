package com.thenathe.litelights.render.feature.particles;

import com.thenathe.litelights.LiteLightsClient;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.LockSupport;
import java.util.function.IntConsumer;

/**
 * A few helper threads that build a frame's particle quads beside the render thread. The render
 * thread starts a frame's slices as soon as the frame's camera is known ({@link #start}), long
 * before particles are drawn, and the helpers build them while it draws the sky and terrain; when it
 * reaches the particles ({@link #finish}) it builds whatever slices are left itself and waits only
 * for slices a helper is in the middle of.
 *
 * <p>Few threads, so they don't crowd out Minecraft's chunk builders: two on eight cores or more,
 * one on six or seven, none on smaller CPUs (the render thread then builds every slice, still only
 * over the worker's cull list). Daemon threads, started on the first frame that needs them and
 * ended when the world is left or the game closes.
 *
 * <p>Claims are one atomic counter holding the frame's slice count and the next slice, so a helper
 * that wakes late can't take a slice of a frame that has finished: what it reads either belongs to
 * the frame in progress or is past that frame's last slice. Every claimed slice is counted as done
 * even if it throws, so {@link #finish} can't wait forever; the error is passed on to the caller.
 */
final class QuadHelpers {
    /** Spins before {@link #finish} parks between checks for a helper's last slice. */
    private static final int SPINS = 2000;
    private static final long PARK_NANOS = 20_000L;
    private static final long JOIN_MILLIS = 1000L;

    private final IntConsumer buildSlice;
    private final int helperCount;
    private final Semaphore wake = new Semaphore(0);
    /** The frame's slice count in the high 32 bits, the next unclaimed slice in the low 32. */
    private final AtomicLong claims = new AtomicLong();
    private final AtomicInteger done = new AtomicInteger();
    /** Which set of threads may run: a helper whose set has been stopped ends, even if it woke late. */
    private volatile int generation;
    private volatile Throwable failure;
    private Thread[] threads;
    private int sliceCount;
    private boolean pending;

    // QA: where the render thread's wait in finish() comes from. Off unless a QA mode turns it on.
    private static volatile boolean measuring;
    private volatile long startedAt;
    private volatile long arrivedAt;
    private long measuredFrames;
    private long framesWithSlices;
    private long framesWaited;
    private long leadNanos;
    private long waitNanos;
    private long renderBuildNanos;
    private long slicesByRenderThread;
    private final LongAdder slicesByHelpers = new LongAdder();
    private final LongAdder helperDelayNanos = new LongAdder();
    private final LongAdder helperBuildNanos = new LongAdder();
    private final LongAdder helperSlicesAfterArrival = new LongAdder();

    QuadHelpers(IntConsumer buildSlice, int helperCount) {
        this.buildSlice = buildSlice;
        this.helperCount = helperCount;
    }

    /** How many helpers suit a CPU with this many cores (hardware threads, as Java counts them). */
    static int helpersFor(int cores) {
        if (cores >= 8) {
            return 2;
        }
        return cores >= 6 ? 1 : 0;
    }

    /** Starts a frame's slices; render thread, after the frame's inputs are in place. */
    void start(int slices) {
        finish();
        if (slices == 0) {
            return;
        }
        sliceCount = slices;
        pending = true;
        done.set(0);
        if (measuring) {
            arrivedAt = Long.MAX_VALUE;
            startedAt = System.nanoTime();
        }
        // Publishes the frame's inputs to the helpers: they read them only after claiming a slice.
        claims.set((long) slices << 32);
        if (helperCount == 0) {
            return;
        }
        ensureStarted();
        // At most one wake-up waiting per helper, however many frames a helper sleeps through.
        int toWake = Math.min(threads.length, slices) - wake.availablePermits();
        if (toWake > 0) {
            wake.release(toWake);
        }
    }

    /**
     * Finishes the frame started last, if any: builds the slices nobody has claimed and waits for
     * the rest. Render thread. Rethrows what a slice threw.
     */
    void finish() {
        if (!pending) {
            return;
        }
        pending = false;
        boolean measure = measuring;
        long arrived = 0L;
        if (measure) {
            arrived = System.nanoTime();
            arrivedAt = arrived;
            leadNanos += arrived - startedAt;
            measuredFrames++;
        }
        int builtHere = buildClaimed(false);
        long waitFrom = measure ? System.nanoTime() : 0L;
        boolean waited = false;
        int spins = 0;
        while (done.get() < sliceCount) {
            waited = true;
            if (spins < SPINS) {
                spins++;
                Thread.onSpinWait();
            } else {
                LockSupport.parkNanos(PARK_NANOS);
            }
        }
        if (measure) {
            slicesByRenderThread += builtHere;
            renderBuildNanos += waitFrom - arrived;
            if (sliceCount > 0) {
                framesWithSlices++;
            }
            if (waited) {
                framesWaited++;
                waitNanos += System.nanoTime() - waitFrom;
            }
        }
        Throwable error = failure;
        failure = null;
        if (error instanceof RuntimeException runtime) {
            throw runtime;
        }
        if (error != null) {
            throw new IllegalStateException("A particle quad slice failed", error);
        }
    }

    /** Finishes any frame, then ends the threads (a world left, the game closing). Render thread. */
    void stop() {
        try {
            finish();
        } finally {
            Thread[] stopping = threads;
            threads = null;
            if (stopping != null) {
                generation++;
                wake.release(stopping.length);
                for (Thread thread : stopping) {
                    try {
                        thread.join(JOIN_MILLIS);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        break;
                    }
                }
                wake.drainPermits();
                LiteLightsClient.LOG.debug("Particle quad helpers stopped");
            }
        }
    }

    /** Helper threads running now (QA). */
    int threadCount() {
        return threads == null ? 0 : threads.length;
    }

    private void ensureStarted() {
        if (threads != null) {
            return;
        }
        int mine = generation;
        threads = new Thread[helperCount];
        for (int i = 0; i < helperCount; i++) {
            Thread thread = new Thread(() -> loop(mine), "LiteLights particle quads " + (i + 1));
            thread.setDaemon(true);
            thread.start();
            threads[i] = thread;
        }
    }

    private void loop(int mine) {
        while (generation == mine) {
            wake.acquireUninterruptibly();
            if (generation != mine) {
                break;
            }
            buildClaimed(true);
        }
    }

    /** Claims and builds slices until none is left; any thread. Returns how many it built. */
    private int buildClaimed(boolean helper) {
        int built = 0;
        while (true) {
            long claim = claims.getAndIncrement();
            int slice = (int) claim;
            if (slice < 0 || slice >= (int) (claim >>> 32)) {
                return built;
            }
            long claimedAt = helper && measuring ? System.nanoTime() : 0L;
            try {
                buildSlice.accept(slice);
            } catch (Throwable error) {
                failure = error;
            } finally {
                if (claimedAt != 0L) {
                    noteHelperSlice(claimedAt);
                }
                built++;
                done.incrementAndGet();
            }
        }
    }

    private void noteHelperSlice(long claimedAt) {
        slicesByHelpers.increment();
        helperDelayNanos.add(claimedAt - startedAt);
        helperBuildNanos.add(System.nanoTime() - claimedAt);
        if (claimedAt > arrivedAt) {
            helperSlicesAfterArrival.increment();
        }
    }

    /** QA: start or stop measuring the hand-off; starting clears the totals. Render thread. */
    void measureForQa(boolean on) {
        finish();
        measuredFrames = 0L;
        framesWithSlices = 0L;
        framesWaited = 0L;
        leadNanos = 0L;
        waitNanos = 0L;
        renderBuildNanos = 0L;
        slicesByRenderThread = 0L;
        slicesByHelpers.reset();
        helperDelayNanos.reset();
        helperBuildNanos.reset();
        helperSlicesAfterArrival.reset();
        measuring = on;
    }

    /**
     * QA: per frame with slices, the time from the slices' start to the render thread reaching
     * them, how long it then waited for helpers, who built the slices, and for the helpers' slices
     * how long after the start they were claimed and how long they took.
     */
    Map<String, Object> handOffForQa() {
        Map<String, Object> result = new LinkedHashMap<>();
        long helperSlices = slicesByHelpers.sum();
        result.put("framesWithSlices", framesWithSlices);
        result.put("framesWaited", framesWaited);
        result.put("leadMs", perFrame(leadNanos, measuredFrames));
        result.put("waitMsPerFrame", perFrame(waitNanos, framesWithSlices));
        result.put("waitMsWhenWaiting", perFrame(waitNanos, framesWaited));
        result.put("slicesByRenderThread", slicesByRenderThread);
        result.put("renderThreadSliceMs", perFrame(renderBuildNanos, slicesByRenderThread));
        result.put("slicesByHelpers", helperSlices);
        result.put("helperClaimAfterStartMs", perFrame(helperDelayNanos.sum(), helperSlices));
        result.put("helperSliceMs", perFrame(helperBuildNanos.sum(), helperSlices));
        result.put("helperSlicesClaimedAfterRenderArrived", helperSlicesAfterArrival.sum());
        return result;
    }

    private static double perFrame(long nanos, long count) {
        return count == 0 ? 0.0 : nanos / 1.0e6 / count;
    }
}
