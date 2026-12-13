package com.thenathe.litelights.render.feature.farterrain.land;

/**
 * What far terrain does with its open session each frame. Only the switch, the world and failures
 * decide it: an open screen, a paused game or a window without focus are not inputs at all, so
 * none of them can close the session or have its land meshed again.
 *
 * <p>A failure no longer closes the session (1.3.2 closed it on every failure, and the retry then
 * opened a new one that read and meshed everything again, which took minutes at 4 km). Far land
 * only stops drawing for the retry delay and carries on with what it holds. Only failures that
 * keep coming without a frame drawn between them close it, as the session itself may be what is
 * broken.
 *
 * <p>Switched off, far land stops drawing at once, but the session and its meshes are kept for
 * {@link #KEEP_AFTER_SWITCHED_OFF_MILLIS}, so switching it back on soon after shows the land at
 * once instead of building every mesh again.
 */
final class SessionRule {
    /** Failures in a row, with no frame drawn between, after which the session is opened afresh. */
    static final int FAILURES_BEFORE_REOPENING = 3;
    /** How long a session outlives far terrain being switched off. */
    static final long KEEP_AFTER_SWITCHED_OFF_MILLIS = 60_000L;

    enum Step {
        /** Open the session if needed and run its frame. */
        RUN,
        /** Keep the session as it is but leave it alone this frame: nothing is drawn. */
        WAIT,
        /** Close the session: everything is written to disk and the video memory let go. */
        CLOSE
    }

    private SessionRule() {
    }

    /** {@code switchedOffMillis}: how long far terrain has been switched off (read only while it is). */
    static Step step(boolean switchedOn, long switchedOffMillis, boolean inWorld, boolean mayRun, int failuresInARow) {
        if (!inWorld || failuresInARow >= FAILURES_BEFORE_REOPENING) {
            return Step.CLOSE;
        }
        if (!switchedOn) {
            return switchedOffMillis < KEEP_AFTER_SWITCHED_OFF_MILLIS ? Step.WAIT : Step.CLOSE;
        }
        return mayRun ? Step.RUN : Step.WAIT;
    }
}
