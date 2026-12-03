package com.thenathe.litelights.render.feature.upscale;

import com.thenathe.litelights.render.RenderSettings;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Fsr3HistoryTest {
    private static RenderSettings.General general(RenderSettings.AntiAliasing antiAliasing, RenderSettings.Upscaling upscaling,
                                                  int scale, float sharpness) {
        return new RenderSettings.General(antiAliasing, true, upscaling, scale, sharpness);
    }

    private static final RenderSettings.General FSR3_67 = general(RenderSettings.AntiAliasing.OFF, RenderSettings.Upscaling.FSR3, 67, 0.5f);

    @Test
    void aFrameLikeTheLastCarriesOn() {
        assertTrue(Fsr3History.continues(true, true, 0.2, FSR3_67, FSR3_67));
    }

    @Test
    void otherSettingsDoNotStartItAgain() {
        // A new snapshot with the same upscaling (another option, the time-of-day preview, sharpness).
        RenderSettings.General other = general(RenderSettings.AntiAliasing.TAA, RenderSettings.Upscaling.FSR3, 67, 0.9f);
        assertTrue(Fsr3History.continues(true, true, 0.2, FSR3_67, other));
    }

    @Test
    void theUpscalingSettingsALevelOrAJumpDo() {
        assertFalse(Fsr3History.continues(true, true, 0.2, FSR3_67,
            general(RenderSettings.AntiAliasing.OFF, RenderSettings.Upscaling.FSR3, 59, 0.5f)));
        assertFalse(Fsr3History.continues(true, true, 0.2, FSR3_67,
            general(RenderSettings.AntiAliasing.OFF, RenderSettings.Upscaling.FSR1, 67, 0.5f)));
        assertFalse(Fsr3History.continues(true, false, 0.2, FSR3_67, FSR3_67));
        assertFalse(Fsr3History.continues(true, true, 7.0, FSR3_67, FSR3_67));
        assertFalse(Fsr3History.continues(false, true, 0.2, FSR3_67, FSR3_67));
        assertFalse(Fsr3History.continues(true, true, 0.2, null, FSR3_67));
    }
}
