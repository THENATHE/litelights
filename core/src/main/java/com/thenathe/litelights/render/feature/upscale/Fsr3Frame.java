package com.thenathe.litelights.render.feature.upscale;

import java.nio.ByteBuffer;

/**
 * FSR 3's per-frame bookkeeping, and the push constants every FSR 3 pass reads
 * ({@code include/upscale/fsr3.glsl}, block {@code Fsr3}): the sizes, this frame's and last frame's
 * jitter, the jitter sequence's length, the frames since the history began, and AMD's tuning
 * values at their defaults (FidelityFX SDK 1.1.4, {@code fsr3UpscalerCreate}, MIT).
 *
 * <p>A frame is drawn with the jitter chosen at the end of the one before ({@link #end}), as TAA
 * does, since the projection has to be jittered before the level is drawn. A change of size, or a
 * frame that doesn't follow on from the last (a new level, a jump, new settings), starts the history
 * again; there is no dynamic resolution, so AMD's resizing paths and its one-step-a-frame easing of
 * the sequence length aren't needed.
 */
public final class Fsr3Frame {
    /** Bytes of the {@code Fsr3} push constant block. */
    public static final int BYTES = 80;

    /** AMD's defaults for the tunable values. */
    static final float VELOCITY_FACTOR = 1.0f;
    static final float REACTIVENESS_SCALE = 1.0f;
    static final float SHADING_CHANGE_SCALE = 1.0f;
    static final float ACCUMULATION_ADDED_PER_FRAME = 1.0f / 3.0f;
    static final float MIN_DISOCCLUSION_ACCUMULATION = -1.0f / 3.0f;

    private int renderWidth = 1;
    private int renderHeight = 1;
    private int windowWidth = 1;
    private int windowHeight = 1;
    private int sequenceIndex;
    private float jitterX;
    private float jitterY;
    private float previousJitterX;
    private float previousJitterY;
    private int framesSinceReset;
    private boolean historyValid;
    private float depthTerm;
    private float depthConstant;
    private float previousDepthTerm;
    private float previousDepthConstant;

    /**
     * Starts a frame at these sizes. {@code followsOn} is false when the picture can't carry on from
     * the last one. {@code depthTerm} and {@code depthConstant} are this frame's inverse
     * view-projection's [2][3] and [3][3], which turn a device depth into a view depth; the next
     * frame reads last frame's depths through them.
     *
     * @return whether the history carries on (false: every FSR 3 history texture must be cleared)
     */
    public boolean begin(int renderWidth, int renderHeight, int windowWidth, int windowHeight, boolean followsOn,
                         float depthTerm, float depthConstant) {
        boolean sameSize = renderWidth == this.renderWidth && renderHeight == this.renderHeight
            && windowWidth == this.windowWidth && windowHeight == this.windowHeight;
        this.renderWidth = renderWidth;
        this.renderHeight = renderHeight;
        this.windowWidth = windowWidth;
        this.windowHeight = windowHeight;
        this.depthTerm = depthTerm;
        this.depthConstant = depthConstant;
        historyValid = historyValid && sameSize && followsOn;
        framesSinceReset = historyValid ? framesSinceReset + 1 : 0;
        return historyValid;
    }

    /** Ends the frame: remembers its jitter and depth terms, and picks the jitter for the next frame. */
    public void end() {
        previousJitterX = jitterX;
        previousJitterY = jitterY;
        previousDepthTerm = depthTerm;
        previousDepthConstant = depthConstant;
        historyValid = true;
        sequenceIndex++;
        int phases = phaseCount();
        jitterX = FsrJitter.x(sequenceIndex, phases);
        jitterY = FsrJitter.y(sequenceIndex, phases);
    }

    /** Forgets the history; the next frame starts afresh. */
    public void reset() {
        historyValid = false;
    }

    public int phaseCount() {
        return FsrJitter.phaseCount(renderWidth, windowWidth);
    }

    /** The jitter the next frame's level is to be drawn with, in render pixels. */
    public float jitterX() {
        return jitterX;
    }

    public float jitterY() {
        return jitterY;
    }

    public int framesSinceReset() {
        return framesSinceReset;
    }

    public void write(ByteBuffer buffer) {
        // Sizes
        buffer.putFloat(0, renderWidth).putFloat(4, renderHeight).putFloat(8, windowWidth).putFloat(12, windowHeight);
        // Jitters
        buffer.putFloat(16, jitterX).putFloat(20, jitterY).putFloat(24, previousJitterX).putFloat(28, previousJitterY);
        // Frame
        buffer.putFloat(32, phaseCount()).putFloat(36, framesSinceReset).putFloat(40, framesSinceReset > 0 ? 1.0f : 0.0f).putFloat(44, 0.0f);
        // Tuning
        buffer.putFloat(48, VELOCITY_FACTOR).putFloat(52, REACTIVENESS_SCALE).putFloat(56, SHADING_CHANGE_SCALE)
            .putFloat(60, ACCUMULATION_ADDED_PER_FRAME);
        // Tuning2
        buffer.putFloat(64, MIN_DISOCCLUSION_ACCUMULATION).putFloat(68, previousDepthTerm).putFloat(72, previousDepthConstant)
            .putFloat(76, 0.0f);
    }
}
