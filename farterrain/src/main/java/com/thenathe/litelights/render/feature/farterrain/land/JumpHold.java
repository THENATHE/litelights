package com.thenathe.litelights.render.feature.farterrain.land;

/**
 * Holds far land back for a moment after the camera jumps (a teleport, or a session opening: a
 * world joined, a dimension entered). Until the land round the new place is meshed at its own
 * level, the tiles there would be stand-ins: coarse boxes of rock and lava a few blocks from the
 * camera. So nothing of far land is drawn and the fog stays the game's own, as with Wait for
 * detail, until a walk of the tiles started after the jump finds nothing near the camera waiting
 * ({@link FarSelection#nearPending}), or {@link #MAX_MILLIS} has passed; then far land fades in.
 */
final class JumpHold {
    /**
     * The longest a jump holds far land back, in milliseconds. 4 seconds (the first try) let go of
     * it on a busy machine with a coarse box still round the camera (far-ideas-130).
     */
    static final long MAX_MILLIS = 8000L;
    /** How far past the render distance the land must be at its level before far land shows, in blocks. */
    static final int REACH_PAST_NEAR = 256;

    private long jumpedAt = -1L;
    private boolean holding;
    private long lastHeldMillis = -1L;
    private boolean lastTimedOut;

    /** The camera jumped at this time. */
    void jumped(long nowMillis) {
        jumpedAt = nowMillis;
        holding = true;
    }

    /** A walk of the tiles that started at {@code startedAt} found this many tiles near the camera not yet at their level. */
    void choiceMade(long startedAt, int nearPending, long nowMillis) {
        if (holding && startedAt >= jumpedAt && nearPending == 0) {
            letGo(nowMillis, false);
        }
    }

    /** Whether far land is held back now. */
    boolean holds(long nowMillis) {
        if (holding && nowMillis - jumpedAt >= MAX_MILLIS) {
            letGo(nowMillis, true);
        }
        return holding;
    }

    private void letGo(long nowMillis, boolean timedOut) {
        holding = false;
        lastHeldMillis = nowMillis - jumpedAt;
        lastTimedOut = timedOut;
    }

    /** How long the last hold lasted, in milliseconds; -1 before one has ended. */
    long lastHeldMillis() {
        return lastHeldMillis;
    }

    /** Whether the last hold ran out of time rather than finding the land ready. */
    boolean lastTimedOut() {
        return lastTimedOut;
    }
}
