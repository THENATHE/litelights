package com.thenathe.layeredclouds;

/**
 * How a new build of the Layered clouds takes over from the one on screen, for the mods that draw them, so the sky
 * eases from one to the next instead of popping. A build is drawn with a dither: what fades in shows on more of the
 * pixels as its fade goes on, and what fades out on the rest of them, so the two never overlap and the sky never doubles
 * up or dips empty between them.
 *
 * <ul>
 *   <li>{@link Takeover#CHANGE}: a build meshed as a change from the shown one (weather, the sky drifting into reach,
 *   a settings row); its appearing and going boxes cross-fade over {@link #change}.</li>
 *   <li>{@link Takeover#WHOLE}: a build made afresh while another was shown (a jump, another sky in the same level);
 *   the new one fades in over {@link #whole} while the old one, still drawn, fades out over {@link #leavingFrom} on the
 *   other pixels.</li>
 *   <li>{@link Takeover#FIRST}: the first clouds after joining a world or choosing the Layered clouds fade in from an
 *   empty sky.</li>
 * </ul>
 *
 * <p>The shown build stays until the next is ready and its own fade has ended ({@link #mayTakeOver}); only a jump, or
 * an empty sky, takes over as soon as the new build is in. A settings change hurries the running fade to its end
 * ({@link #hurry}) rather than cutting it. Times are seconds on a clock that only goes forward
 * ({@code System.nanoTime}), not the game's, which a server running behind sets back. One thread.
 *
 * @since 1.3.0
 */
public final class LayeredFade {
    /** A change the weather or the camera brought: slow enough to read as the sky changing, not a redraw. */
    public static final double CHANGE_SECONDS = 3.0;
    /** A change made on a settings screen: quicker, so the screen feels like it answers. */
    public static final double SETTINGS_SECONDS = 1.0;
    /** A build made afresh taking over from a shown one. */
    public static final double WHOLE_SECONDS = 1.5;
    /** The first clouds in a world. */
    public static final double FIRST_SECONDS = 2.5;

    /** How a build takes over from the one shown. */
    public enum Takeover {
        FIRST,
        WHOLE,
        CHANGE
    }

    private Takeover takeover = Takeover.CHANGE;
    private double started = Double.NEGATIVE_INFINITY;
    private double seconds = CHANGE_SECONDS;

    /**
     * The ease in and out of a fade: its share of the way, from its share of the time (smoothstep), slow to leave the
     * one look and slow to settle into the other.
     */
    public static float ease(double share) {
        double clamped = Math.clamp(share, 0.0, 1.0);
        return (float) (clamped * clamped * (3.0 - 2.0 * clamped));
    }

    /** A build took over at {@code now}, fading in over {@code seconds}. */
    public void tookOver(Takeover how, double now, double seconds) {
        takeover = how;
        started = now;
        this.seconds = Math.max(seconds, 1.0e-3);
    }

    /**
     * Brings the running fade to its end within {@code within} seconds from where it is now, without a jump: for a change
     * made on a settings screen, which shouldn't wait out a slow weather fade before it can show.
     */
    public void hurry(double now, double within) {
        double share = share(now);
        if (share >= 1.0 || started + seconds - now <= within) {
            return;
        }
        seconds = Math.max(within, 1.0e-3) / (1.0 - share);
        started = now - share * seconds;
    }

    /** Nothing is shown any more: the next build is the first. */
    public void reset() {
        takeover = Takeover.CHANGE;
        started = Double.NEGATIVE_INFINITY;
    }

    /** Whether the last takeover has finished fading. */
    public boolean settled(double now) {
        return share(now) >= 1.0;
    }

    /**
     * Whether a ready build may take over now: only once all of it is uploaded, and, unless nothing is shown or the
     * camera jumped, once the shown build's own fade has ended. Until then the shown build stays.
     */
    public boolean mayTakeOver(boolean uploaded, boolean atOnce, double now) {
        return uploaded && (atOnce || settled(now));
    }

    /** The shown build's change, 0 to 1 eased: its appearing boxes show on dither under it, its going ones at or over. */
    public float change(double now) {
        return takeover == Takeover.CHANGE ? ease(share(now)) : 1.0f;
    }

    /** The shown build shows on pixels whose dither is under this, 0 to 1 eased: 1 once it has faded in. */
    public float whole(double now) {
        return takeover == Takeover.CHANGE ? 1.0f : ease(share(now));
    }

    /** Whether the build a {@link Takeover#WHOLE} took over from is still to be drawn. */
    public boolean leaving(double now) {
        return takeover == Takeover.WHOLE && !settled(now);
    }

    /** The leaving build shows on pixels whose dither is at or over this: the same as {@link #whole}, so they never overlap. */
    public float leavingFrom(double now) {
        return whole(now);
    }

    private double share(double now) {
        return Math.clamp((now - started) / seconds, 0.0, 1.0);
    }
}
