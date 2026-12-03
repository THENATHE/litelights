package com.thenathe.litelights.render.feature.lightpost;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.litelights.render.RenderSettings;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

/** The sunbeam march's slice cap and the strength below which the beams aren't drawn (perf-sunbeams-120). */
class LightRaysLimitsTest {
    private static final Path MARCH = Path.of("src/main/resources/assets/litelights/shaders/post/light_rays.fsh");

    @Test
    void marchCapSitsAboveTheMostSlicesAnyQualitySends() throws IOException {
        Matcher cap = Pattern.compile("const int LITE_RAYS_MAX_SLICES = (\\d+);").matcher(Files.readString(MARCH));
        assertTrue(cap.find(), "LITE_RAYS_MAX_SLICES not found");
        int most = Arrays.stream(RenderSettings.SunbeamQuality.values()).mapToInt(RenderSettings.SunbeamQuality::sliceFactor).max().orElseThrow()
            * Math.max(LightRaysPass.AIR_SLICES, LightRaysPass.WATER_SLICES);
        assertTrue(Integer.parseInt(cap.group(1)) >= most * 3 / 2, "cap " + cap.group(1) + " too close to " + most);
    }

    @Test
    void ultraSlicesPairUpForTheInterleavedWalk() {
        // Under a temporal pass Ultra takes one of each pair of slices (sunbeams-ultra-121): an odd
        // count would leave the last slice in half the pixels only.
        int factor = RenderSettings.SunbeamQuality.ULTRA.sliceFactor();
        assertTrue(LightRaysPass.AIR_SLICES * factor % 2 == 0 && LightRaysPass.WATER_SLICES * factor % 2 == 0);
    }

    @Test
    void clearDayBeamsAreFarAboveTheSkip() {
        // Noon, default strength, the default reach of 256 blocks: LightRaysPass.setUp's values.
        float brightest = LightRaysPass.brightestPossible(new Vector4f(13, 1.5f, 1.48f, 243.2f), new Vector4f(0.006f * 0.45f, 0, 0, 0.65f),
            new Vector4f(1, 0, 0, 0.05f), new Vector4f(1, 1, 1, 0), false);
        assertTrue(brightest > 100 * LightRaysPass.LEAST_VISIBLE, "brightest " + brightest);
    }

    @Test
    void beamsDeepIntoAStormAreSkipped() {
        // Two minutes into thunder: the beams' easing (8 s time constant) leaves e^-15 of them.
        float strength = (float) Math.exp(-15.0);
        float brightest = LightRaysPass.brightestPossible(new Vector4f(13, 1.5f, 1.48f, 243.2f), new Vector4f(0.006f * strength, 0, 0, 0.65f),
            new Vector4f(1, 0, 0, 0.05f), new Vector4f(1, 1, 1, 0), false);
        assertTrue(brightest < LightRaysPass.LEAST_VISIBLE, "brightest " + brightest);
    }

    @Test
    void theBoundCoversTheBrightestScatteringTheShaderCanReach() {
        // The phase function of light_rays.fsh, at every angle, never above the bound's.
        float g = 0.65f;
        Vector4f light = new Vector4f(1, 0, 0, g);
        Vector4f medium = new Vector4f(1, 0, 0, 0.05f);
        float bound = LightRaysPass.brightestPossible(new Vector4f(1, 1, 1, 1), light, medium, new Vector4f(1, 1, 1, 0), false) / 1.45f;
        for (int step = 0; step <= 200; step++) {
            float cosine = -1.0f + step / 100.0f;
            float denominator = 1.0f + g * g - 2.0f * g * cosine;
            float phase = (1.0f - g * g) / (12.566f * denominator * (float) Math.sqrt(denominator));
            float scatter = phase + (0.08f - phase) * medium.w;
            assertTrue(scatter <= bound * 1.0001f, "scatter " + scatter + " at " + cosine + " over " + bound);
        }
    }
}
