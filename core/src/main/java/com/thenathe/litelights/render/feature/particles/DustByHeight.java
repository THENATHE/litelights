package com.thenathe.litelights.render.feature.particles;

import com.thenathe.litelights.render.LiteMath;

/**
 * How many dust specks float at a place, between the Below ground and Above ground amounts
 * (water-124). A place is below ground by its depth or by its shelter from the sky, whichever says
 * more:
 * <ul>
 *   <li>depth: wholly below ground under y 32, easing to wholly above ground at y 64, the owner's
 *   "based on y level, topping out at 64 blocks"; so a quarry or ravine open to the sky deep down
 *   is as dusty as a cave at its depth;</li>
 *   <li>shelter: air the sky lights at 8 or more counts as open, darker air is below ground in
 *   step with its sky light, all of it with none; so a cave in a mountain high over y 64 is as
 *   dusty as one lower down a few blocks in from its mouth, and so is a room shut off from the sky.</li>
 * </ul>
 */
final class DustByHeight {
    static final float FULLY_BELOW_Y = 32.0f;
    static final float FULLY_ABOVE_Y = 64.0f;
    static final int OPEN_SKY_LIGHT = 8;

    private DustByHeight() {
    }

    /** 1 wholly below ground, 0 wholly above it. */
    static float belowGround(double y, int skyLight) {
        float depth = 1.0f - LiteMath.smoothstep(FULLY_BELOW_Y, FULLY_ABOVE_Y, (float) y);
        float shelter = Math.clamp(1.0f - skyLight / (float) OPEN_SKY_LIGHT, 0.0f, 1.0f);
        return Math.max(depth, shelter);
    }

    /** The share of the specks of before 1.2.4 that float here, from the two rows' shares. */
    static float share(float aboveGround, float belowGround, double y, int skyLight) {
        if (aboveGround == belowGround) {
            return aboveGround;
        }
        return LiteMath.lerp(aboveGround, belowGround, belowGround(y, skyLight));
    }
}
