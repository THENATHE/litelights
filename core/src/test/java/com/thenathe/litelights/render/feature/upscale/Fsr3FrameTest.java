package com.thenathe.litelights.render.feature.upscale;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Fsr3FrameTest {
    private static final int RENDER_WIDTH = 1706;
    private static final int RENDER_HEIGHT = 960;
    private static final int WINDOW_WIDTH = 2560;
    private static final int WINDOW_HEIGHT = 1440;

    private static boolean begin(Fsr3Frame frame, boolean followsOn) {
        return frame.begin(RENDER_WIDTH, RENDER_HEIGHT, WINDOW_WIDTH, WINDOW_HEIGHT, followsOn, -0.5f, 2.0f);
    }

    private static ByteBuffer written(Fsr3Frame frame) {
        ByteBuffer buffer = ByteBuffer.allocate(Fsr3Frame.BYTES).order(ByteOrder.nativeOrder());
        frame.write(buffer);
        return buffer;
    }

    @Test
    void theFirstFrameStartsTheHistoryAndLaterOnesCarryOn() {
        Fsr3Frame frame = new Fsr3Frame();
        assertFalse(begin(frame, true));
        assertEquals(0, frame.framesSinceReset());
        frame.end();
        assertTrue(begin(frame, true));
        assertEquals(1, frame.framesSinceReset());
        frame.end();
        assertTrue(begin(frame, true));
        assertEquals(2, frame.framesSinceReset());
    }

    @Test
    void aFrameThatDoesNotFollowOnOrANewSizeStartsAgain() {
        Fsr3Frame frame = new Fsr3Frame();
        begin(frame, true);
        frame.end();
        assertFalse(begin(frame, false));
        frame.end();
        assertTrue(begin(frame, true));
        frame.end();
        assertFalse(frame.begin(RENDER_WIDTH - 2, RENDER_HEIGHT, WINDOW_WIDTH, WINDOW_HEIGHT, true, -0.5f, 2.0f));
        frame.end();
        frame.reset();
        assertFalse(frame.begin(RENDER_WIDTH - 2, RENDER_HEIGHT, WINDOW_WIDTH, WINDOW_HEIGHT, true, -0.5f, 2.0f));
    }

    @Test
    void eachFrameIsDrawnWithTheJitterTheOneBeforeItChose() {
        Fsr3Frame frame = new Fsr3Frame();
        begin(frame, true);
        frame.end();
        float chosenX = frame.jitterX();
        float chosenY = frame.jitterY();
        assertEquals(FsrJitter.x(1, 18), chosenX);
        assertEquals(FsrJitter.y(1, 18), chosenY);
        begin(frame, true);
        ByteBuffer constants = written(frame);
        assertEquals(chosenX, constants.getFloat(16));
        assertEquals(chosenY, constants.getFloat(20));
        frame.end();
        ByteBuffer next = written(frame);
        assertEquals(chosenX, next.getFloat(24));
        assertEquals(chosenY, next.getFloat(28));
    }

    @Test
    void theConstantsAreLaidOutAsTheShaderBlockReadsThem() {
        Fsr3Frame frame = new Fsr3Frame();
        begin(frame, true);
        frame.end();
        frame.begin(RENDER_WIDTH, RENDER_HEIGHT, WINDOW_WIDTH, WINDOW_HEIGHT, true, -0.25f, 3.0f);
        ByteBuffer constants = written(frame);
        // Sizes
        assertEquals(RENDER_WIDTH, constants.getFloat(0));
        assertEquals(RENDER_HEIGHT, constants.getFloat(4));
        assertEquals(WINDOW_WIDTH, constants.getFloat(8));
        assertEquals(WINDOW_HEIGHT, constants.getFloat(12));
        // Frame: sequence length, frames since reset, last frame's depth readable
        assertEquals(18.0f, constants.getFloat(32));
        assertEquals(1.0f, constants.getFloat(36));
        assertEquals(1.0f, constants.getFloat(40));
        // Tuning, at AMD's defaults
        assertEquals(1.0f, constants.getFloat(48));
        assertEquals(1.0f, constants.getFloat(52));
        assertEquals(1.0f, constants.getFloat(56));
        assertEquals(1.0f / 3.0f, constants.getFloat(60));
        assertEquals(-1.0f / 3.0f, constants.getFloat(64));
        // Last frame's depth terms, not this frame's
        assertEquals(-0.5f, constants.getFloat(68));
        assertEquals(2.0f, constants.getFloat(72));
    }

    @Test
    void afterAResetLastFramesDepthIsNotRead() {
        Fsr3Frame frame = new Fsr3Frame();
        begin(frame, false);
        assertEquals(0.0f, written(frame).getFloat(40));
        assertEquals(0.0f, written(frame).getFloat(36));
    }
}
