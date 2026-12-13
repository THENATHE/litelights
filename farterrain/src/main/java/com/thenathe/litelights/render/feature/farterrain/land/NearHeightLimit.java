package com.thenathe.litelights.render.feature.farterrain.land;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Vanilla's renderer draws no section more than the render distance, in sections, above or below
 * the camera's own (SectionOcclusionGraph.getRelativeFrom), even where the chunk is loaded. Its
 * render-distance fog hides everything that far off anyway, so nothing is lost without far terrain.
 * With far land drawn that fog moves out to the far land's end, and from high in the air the
 * ground below the camera, loaded and within the render distance across, came out as far land
 * (the owner's report on 1.3.4). While far land is drawn the limit is lifted, so the game's own
 * chunks are drawn under a camera at any height and far land steps aside there as anywhere else
 * (mixin.farterrain.SectionOcclusionGraphHeightMixin).
 *
 * <p>Sodium has the same limit in its own culling. With Sodium the lift goes through
 * {@link SodiumHeightHook}, whose optional mixins step out of the way when a Sodium version no
 * longer has what they were written for; far land then fills what Sodium leaves out, as before.
 */
public final class NearHeightLimit {
    private static final Logger LOG = LoggerFactory.getLogger("LiteLights/Far terrain");

    /** Read by vanilla's visibility search, which runs off the render thread. */
    private static volatile boolean lifted;
    /** What the log last said about Sodium's limit; null before far land was first drawn with Sodium. */
    private static String sodiumState;

    private NearHeightLimit() {
    }

    /** Whether vanilla's height limit is lifted now. */
    public static boolean lifted() {
        return lifted;
    }

    /**
     * Whether vanilla's renderer draws a section this many sections above or below the camera's:
     * within the render distance, or anywhere with the limit lifted.
     */
    public static boolean vanillaDraws(int cameraSectionY, int sectionY, int radius, boolean lifted) {
        return lifted || Math.abs(sectionY - cameraSectionY) <= radius;
    }

    /**
     * Once a frame on the render thread: lifted while far land is drawn, on vanilla's renderer here
     * and on Sodium's through its hook. A change makes vanilla search its visible sections again,
     * as a move to a new section would.
     */
    static void update(boolean farLandDrawn, boolean sodium, int lowestSection) {
        if (sodium) {
            SodiumHeightHook.request(farLandDrawn, lowestSection);
            if (farLandDrawn) {
                logSodiumState();
            }
        }
        boolean wanted = farLandDrawn && !sodium;
        if (wanted == lifted) {
            return;
        }
        lifted = wanted;
        LevelRenderer renderer = Minecraft.getInstance().levelRenderer;
        if (renderer != null) {
            renderer.sectionOcclusionGraph().invalidate();
        }
    }

    /** One line the first time far land is drawn with Sodium, and one more only if the lift later stops. */
    private static void logSodiumState() {
        String whyNot = SodiumHeightHook.whyUnavailable();
        String state = whyNot == null ? "lifted" : whyNot;
        if (state.equals(sodiumState)) {
            return;
        }
        sodiumState = state;
        if (whyNot == null) {
            LOG.info("Sodium's height limit is lifted while far land is drawn, so the ground under a high camera is Sodium's own chunks");
        } else {
            LOG.info("Sodium's height limit stays as it is ({}); far land fills the ground Sodium leaves out under a high camera", whyNot);
        }
    }
}
