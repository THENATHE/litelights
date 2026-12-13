package com.thenathe.litelights.render.feature.farterrain.land;

import com.thenathe.litelights.api.LiteLightsMod;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Closes and deletes predictions' stores one after another, on a thread of its own: off the
 * render thread, and off the workers, whose running tasks a close waits for. A store opens only
 * once everything handed in before it is done ({@link #done}), so no two stores ever work on one
 * folder at once. In 1.3.2 a prediction started again (seed generation off and on, a new seed)
 * could open while the last one still wrote its regions, read their old layout and later write
 * its own over them, losing tiles.
 */
final class StoreCloser {
    private final ExecutorService thread = Executors.newSingleThreadExecutor(runnable -> {
        Thread closer = new Thread(runnable, "LiteLights far terrain closer");
        closer.setDaemon(true);
        return closer;
    });
    /** The last work handed in, done when nothing is being closed or deleted. */
    private volatile CompletableFuture<Void> last = CompletableFuture.completedFuture(null);

    /** Hands in work, to run after everything handed in before. */
    void then(Runnable work) {
        last = CompletableFuture.runAsync(() -> {
            try {
                work.run();
            } catch (RuntimeException failure) {
                LiteLightsMod.LOG.error("Couldn't close or delete far terrain's predicted land", failure);
            }
        }, thread);
    }

    /** Done once everything handed in so far is. */
    CompletableFuture<Void> done() {
        return last;
    }

    boolean busy() {
        return !last.isDone();
    }

    /** Runs what was handed in, waiting up to {@code seconds} for it; nothing more is taken. */
    boolean finish(long seconds) throws InterruptedException {
        thread.shutdown();
        return thread.awaitTermination(seconds, TimeUnit.SECONDS);
    }
}
