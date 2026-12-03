package com.thenathe.litelights.render.feature.upscale;

import com.thenathe.litelights.render.RenderSettings;
import org.jspecify.annotations.Nullable;

/**
 * When FSR 3's history can carry on into the next frame. Unlike TAA, FSR 3 finds changed shading
 * itself (its shading-change pyramid and luma instability), so a new settings snapshot, the
 * time-of-day preview's included, doesn't start it again; only what changes what FSR 3 reads or
 * how it upscales does: the level, a camera jump, and the upscaling settings. A change of render
 * size starts it again in {@link Fsr3Frame} too.
 */
final class Fsr3History {
    /** A camera that moved further than this in one frame was teleported: nothing to follow on from (as TAA). */
    static final double CAMERA_JUMP_BLOCKS = 6.0;

    private Fsr3History() {
    }

    /**
     * @param drewLastFrame whether FSR 3 drew the frame before this one
     * @param sameLevel     whether the level is the one that frame was drawn in
     * @param cameraMoved   how far the camera moved since that frame, in blocks
     * @param before        that frame's general settings, or null if there was none
     */
    static boolean continues(boolean drewLastFrame, boolean sameLevel, double cameraMoved,
                             RenderSettings.@Nullable General before, RenderSettings.General now) {
        return drewLastFrame && sameLevel && cameraMoved < CAMERA_JUMP_BLOCKS && before != null
            && before.upscaling() == now.upscaling() && before.renderScale() == now.renderScale();
    }
}
