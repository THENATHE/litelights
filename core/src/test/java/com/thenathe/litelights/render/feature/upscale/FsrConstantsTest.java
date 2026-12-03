package com.thenathe.litelights.render.feature.upscale;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class FsrConstantsTest {
    @Test
    void easuMapsAnOutputPixelCentreOntoTheInputGrid() {
        ByteBuffer buffer = ByteBuffer.allocate(FsrConstants.EASU_BYTES).order(ByteOrder.nativeOrder());
        FsrConstants.writeEasu(buffer, 1280, 720, 2560, 1440);
        assertEquals(0.5f, buffer.getFloat(0));
        assertEquals(0.5f, buffer.getFloat(4));
        assertEquals(-0.25f, buffer.getFloat(8));
        assertEquals(-0.25f, buffer.getFloat(12));
        // Output pixel 0's centre (0.5) sits at input 0.25, a quarter pixel right of input pixel 0's
        // centre: position = 0 * 0.5 - 0.25 is that, measured from the centre.
        float position = 0 * buffer.getFloat(0) + buffer.getFloat(8);
        assertEquals(0.25f - 0.5f, position);
    }

    @Test
    void rcasTakesAmdsStopsOfSharpness() {
        assertEquals(1.0f, FsrConstants.rcasSharpness(1.0f));
        assertEquals(0.25f, FsrConstants.rcasSharpness(0.0f));
        assertEquals(0.5f, FsrConstants.rcasSharpness(0.5f));
        assertEquals(0.25f, FsrConstants.rcasSharpness(-3.0f));
        assertEquals(1.0f, FsrConstants.rcasSharpness(7.0f));
    }

    @Test
    void rcasWritesItsWeightFirst() {
        ByteBuffer buffer = ByteBuffer.allocate(FsrConstants.RCAS_BYTES).order(ByteOrder.nativeOrder());
        FsrConstants.writeRcas(buffer, 0.5f);
        assertEquals(0.5f, buffer.getFloat(0));
        assertEquals(0.0f, buffer.getFloat(4));
    }
}
