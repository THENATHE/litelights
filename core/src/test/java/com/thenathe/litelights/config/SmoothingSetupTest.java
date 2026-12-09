package com.thenathe.litelights.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.litelights.config.FirstSetup.Smoothing;
import com.thenathe.litelights.config.LiteLightsOptions.AntiAliasing;
import com.thenathe.litelights.config.LiteLightsOptions.Upscaling;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The first-time setup's smoothing question (1.3.1): each answer is a combination of the existing
 * Anti-aliasing, Upscaling and Render scale rows, FSR 3 at 67 % is where it starts, and 100 % is
 * offered only with FSR 3, the one of the two that anti-aliases.
 */
class SmoothingSetupTest {
    @TempDir
    static Path configFolder;

    @BeforeAll
    static void loadOptions() {
        if (!LiteLightsConfig.loaded()) {
            LiteLightsConfig.useFile(configFolder.resolve("litelights.json"));
        }
        LiteLightsConfig.init();
    }

    @Test
    void fsr3AtQualityIsRecommended() {
        assertEquals(Smoothing.FSR3, Smoothing.RECOMMENDED);
        assertEquals(67, FirstSetup.RECOMMENDED_SCALE);
        assertTrue(Smoothing.FSR3.scales().contains(FirstSetup.RECOMMENDED_SCALE));
        assertTrue(Smoothing.FSR1.scales().contains(FirstSetup.RECOMMENDED_SCALE));
    }

    @Test
    void scalesAreTheRowsOwnStepsAndOnlyFsr3GoesTo100() {
        assertEquals(List.of(50, 59, 67, 100), Smoothing.FSR3.scales());
        assertEquals(List.of(50, 59, 67), Smoothing.FSR1.scales(), "FSR 1 at 100 % only sharpens");
        for (Smoothing smoothing : Smoothing.values()) {
            for (int percent : smoothing.scales()) {
                assertEquals(percent, (int) LiteLightsOptions.RENDER_SCALE.normalize(percent), percent + " is a step of Render scale");
            }
            assertEquals(smoothing.upscales(), !smoothing.scales().isEmpty());
        }
    }

    @Test
    void eachAnswerSetsTheExistingRows() {
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            registry.resetAll();
            FirstSetup.chooseSmoothing(Smoothing.OFF, 67);
            assertEquals(AntiAliasing.OFF, LiteLightsOptions.ANTI_ALIASING.get());
            assertEquals(Upscaling.OFF, LiteLightsOptions.UPSCALING.get());

            FirstSetup.chooseSmoothing(Smoothing.FXAA, 67);
            assertEquals(AntiAliasing.FXAA, LiteLightsOptions.ANTI_ALIASING.get());
            assertEquals(Upscaling.OFF, LiteLightsOptions.UPSCALING.get());

            FirstSetup.chooseSmoothing(Smoothing.TAA, 67);
            assertEquals(AntiAliasing.TAA, LiteLightsOptions.ANTI_ALIASING.get());
            assertEquals(Upscaling.OFF, LiteLightsOptions.UPSCALING.get());

            FirstSetup.chooseSmoothing(Smoothing.FSR1, 59);
            assertEquals(AntiAliasing.TAA, LiteLightsOptions.ANTI_ALIASING.get(), "FSR 1 upscales what TAA smoothed");
            assertEquals(Upscaling.FSR1, LiteLightsOptions.UPSCALING.get());
            assertEquals(59, LiteLightsOptions.RENDER_SCALE.value());

            LiteLightsOptions.ANTI_ALIASING.set(AntiAliasing.FXAA);
            FirstSetup.chooseSmoothing(Smoothing.FSR3, 100);
            assertEquals(Upscaling.FSR3, LiteLightsOptions.UPSCALING.get());
            assertEquals(100, LiteLightsOptions.RENDER_SCALE.value());
            assertEquals(AntiAliasing.FXAA, LiteLightsOptions.ANTI_ALIASING.get(), "FSR 3 leaves the Anti-aliasing row as it was");

            FirstSetup.chooseSmoothing(Smoothing.TAA, 67);
            assertEquals(Upscaling.OFF, LiteLightsOptions.UPSCALING.get(), "an answer without FSR turns upscaling off");
            assertEquals(100, LiteLightsOptions.RENDER_SCALE.value(), "and keeps the scale for when it is turned on again");
        } finally {
            registry.resetAll();
        }
    }

    @Test
    void aScaleNotOfferedIsRefused() {
        OptionRegistry registry = LiteLightsConfig.registry();
        try {
            assertThrows(IllegalArgumentException.class, () -> FirstSetup.chooseSmoothing(Smoothing.FSR1, 100));
            assertThrows(IllegalArgumentException.class, () -> FirstSetup.chooseSmoothing(Smoothing.FSR3, 75));
            assertEquals(Upscaling.OFF, LiteLightsOptions.UPSCALING.get(), "nothing is set before the scale is checked");
        } finally {
            registry.resetAll();
        }
    }
}
