package com.thenathe.litelights.render.feature.farterrain.land;

import com.thenathe.litelights.api.LiteLightsMod;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * One log line each time far land starts or stops being drawn, with the reason and what the game
 * was doing (the screen open, paused or not, the window's focus, the render distance), so a report
 * of far terrain going away can be read from the player's log. Always on: it costs a comparison a
 * frame. At most {@link #LINES_PER_MINUTE} lines a minute; the rest are counted and the count logged.
 */
final class DrawLog {
    private static final int LINES_PER_MINUTE = 20;
    private static final long MINUTE_NANOS = 60_000_000_000L;

    private boolean wasDrawn;
    private @Nullable String lastReason;
    private long changedAt = System.nanoTime();
    private long minuteStart = System.nanoTime();
    private int linesThisMinute;
    private int skipped;

    void frame(boolean drawn, @Nullable String notDrawnBecause) {
        long now = System.nanoTime();
        if (drawn == wasDrawn) {
            if (!drawn) {
                lastReason = notDrawnBecause;
            }
            return;
        }
        double seconds = (now - changedAt) / 1.0e9;
        wasDrawn = drawn;
        changedAt = now;
        if (now - minuteStart > MINUTE_NANOS) {
            if (skipped > 0) {
                LiteLightsMod.LOG.info("LiteLights: far terrain started or stopped drawing {} more times in the last minute", skipped);
            }
            minuteStart = now;
            linesThisMinute = 0;
            skipped = 0;
        }
        if (linesThisMinute >= LINES_PER_MINUTE) {
            skipped++;
            lastReason = notDrawnBecause;
            return;
        }
        linesThisMinute++;
        if (drawn) {
            LiteLightsMod.LOG.info("LiteLights: far terrain drawn again after {} s without it ({}; {})", seconds(seconds),
                lastReason == null ? "no reason recorded" : lastReason, gameState());
        } else {
            LiteLightsMod.LOG.info("LiteLights: far terrain stopped drawing after {} s: {} ({})", seconds(seconds),
                notDrawnBecause == null ? "no reason recorded" : notDrawnBecause, gameState());
        }
        lastReason = notDrawnBecause;
    }

    private static String seconds(double seconds) {
        return String.format(Locale.ROOT, "%.1f", seconds);
    }

    private static String gameState() {
        Minecraft minecraft = Minecraft.getInstance();
        Screen screen = minecraft.gui.screen();
        return "screen " + (screen == null ? "none" : screen.getClass().getSimpleName())
            + ", paused " + minecraft.isPaused()
            + ", window focused " + minecraft.isWindowActive()
            + ", render distance " + minecraft.options.getEffectiveRenderDistance();
    }
}
