package com.thenathe.litelights.render.feature.upscale;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RenderScaleTest {
    @Test
    void amdsNamedPointsGiveAmdsRenderSizes() {
        // ffxFsr3UpscalerGetRenderResolutionFromQualityMode: display / ratio, rounded down.
        assertEquals(1706, RenderScale.renderSize(2560, RenderScale.QUALITY_PERCENT));
        assertEquals(960, RenderScale.renderSize(1440, RenderScale.QUALITY_PERCENT));
        assertEquals(1505, RenderScale.renderSize(2560, RenderScale.BALANCED_PERCENT));
        assertEquals(847, RenderScale.renderSize(1440, RenderScale.BALANCED_PERCENT));
        assertEquals(1280, RenderScale.renderSize(2560, RenderScale.PERFORMANCE_PERCENT));
        assertEquals(720, RenderScale.renderSize(1440, RenderScale.PERFORMANCE_PERCENT));
        assertEquals(1280, RenderScale.renderSize(1920, RenderScale.QUALITY_PERCENT));
        assertEquals(1129, RenderScale.renderSize(1920, RenderScale.BALANCED_PERCENT));
        assertEquals(635, RenderScale.renderSize(1080, RenderScale.BALANCED_PERCENT));
    }

    @Test
    void otherPointsScaleByTheirPercentage() {
        assertEquals(2560, RenderScale.renderSize(2560, 100));
        assertEquals(1920, RenderScale.renderSize(2560, 75));
        assertEquals(1152, RenderScale.renderSize(1440, 80));
        assertEquals(1.0f, RenderScale.ratio(100));
        assertEquals(100.0f / 75.0f, RenderScale.ratio(75));
    }

    @Test
    void theRowIsHeldToFiftyToAHundredPercent() {
        assertEquals(RenderScale.renderSize(2560, 50), RenderScale.renderSize(2560, 10));
        assertEquals(2560, RenderScale.renderSize(2560, 150));
        assertEquals(50, RenderScale.clampPercent(0));
        assertEquals(100, RenderScale.clampPercent(101));
    }

    @Test
    void aTinyWindowStillHasAPixel() {
        assertEquals(1, RenderScale.renderSize(1, 50));
        assertEquals(1, RenderScale.renderSize(0, 50));
    }

    @Test
    void namedPointsAreLabelledAndTheRestAreNot() {
        assertEquals("Quality", RenderScale.namedPoint(67));
        assertEquals("Balanced", RenderScale.namedPoint(59));
        assertEquals("Performance", RenderScale.namedPoint(50));
        assertEquals("Native", RenderScale.namedPoint(100));
        assertNull(RenderScale.namedPoint(75));
    }

    @Test
    void theMipBiasFollowsAmdsTable() {
        // AMD's FSR 3 table: Quality -1.58, Balanced -1.76, Performance -2.0, Ultra performance -2.58.
        assertEquals(-1.58f, RenderScale.mipBias(1280, 1920, true), 0.01f);
        assertEquals(-1.77f, RenderScale.mipBias(1129, 1920, true), 0.01f);
        assertEquals(-2.0f, RenderScale.mipBias(1280, 2560, true), 1.0e-6f);
        assertEquals(-2.58f, RenderScale.mipBias(640, 1920, true), 0.01f);
        assertEquals(-1.0f, RenderScale.mipBias(1280, 2560, false), 1.0e-6f);
        assertEquals(0.0f, RenderScale.mipBias(2560, 2560, false), 1.0e-6f);
    }
}
