package com.thenathe.litelights.render.feature.farterrain.land;

/**
 * When the progress display shows (FarProgress), and how far along its bar is. It shows only for
 * work that keeps going: a few tiles meshed again while walking come in bursts well under a
 * second, so they never flash it on and off. Times are in nanoseconds, from any steady clock.
 *
 * <ul>
 *   <li>Work has to go on for {@link #SHOW_AFTER_NANOS} before the display appears. A pause in
 *   it shorter than {@link #BRIDGE_NANOS} doesn't count as an end: tiles arrive in bursts.</li>
 *   <li>Once the work stops, the display stays, showing it done, until {@link #HOLD_NANOS}
 *   after the last of it, then goes. Work coming back meanwhile carries on in the same display.</li>
 *   <li>The bar never goes back while the display shows the same work: when the total grows
 *   (more land wanted as the player travels), it waits where it is until the work catches up.
 *   Other work (from predicting to building meshes, say) starts its own bar.</li>
 * </ul>
 */
final class ProgressTiming {
    static final long SHOW_AFTER_NANOS = 1_500_000_000L;
    static final long BRIDGE_NANOS = 1_000_000_000L;
    static final long HOLD_NANOS = 3_000_000_000L;

    private boolean busyStretch;
    private long busySince;
    private long lastBusy;
    private boolean shown;
    private String barFor = "";
    private double bar;

    /** Takes this frame's reading: whether far terrain is working. Returns whether the display shows. */
    boolean step(boolean busy, long now) {
        if (busy) {
            if (!busyStretch || now - lastBusy > BRIDGE_NANOS) {
                busyStretch = true;
                busySince = now;
            }
            lastBusy = now;
            if (!shown && now - busySince >= SHOW_AFTER_NANOS) {
                shown = true;
            }
        } else if (busyStretch && now - lastBusy > (shown ? HOLD_NANOS : BRIDGE_NANOS)) {
            busyStretch = false;
            shown = false;
            barFor = "";
        }
        return shown;
    }

    boolean shown() {
        return shown;
    }

    /** Whether the work has stopped for longer than a pause between bursts, so the display shows it done. */
    boolean stopped(long now) {
        return now - lastBusy > BRIDGE_NANOS;
    }

    /** The bar's share for this work ({@code work} names it): never less than last time for the same work. */
    double bar(String work, double share) {
        double clamped = Math.clamp(share, 0.0, 1.0);
        if (!work.equals(barFor)) {
            barFor = work;
            bar = clamped;
        } else {
            bar = Math.max(bar, clamped);
        }
        return bar;
    }

    /** Lets go of everything: far terrain closed, or the switch turned off. */
    void reset() {
        busyStretch = false;
        shown = false;
        barFor = "";
    }
}
