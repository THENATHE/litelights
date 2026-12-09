package com.thenathe.litelights.render.feature.clouds;

import com.thenathe.layeredclouds.FairClouds;
import com.thenathe.layeredclouds.LayeredChunks;
import com.thenathe.layeredclouds.LayeredLevels;
import com.thenathe.layeredclouds.SharedCloudSettings;
import com.thenathe.litelights.config.FloatOption;
import com.thenathe.litelights.config.LiteLightsConfig;
import com.thenathe.litelights.config.LiteLightsOptions;
import com.thenathe.litelights.config.LiteLightsOptions.Clouds;
import java.util.Arrays;
import java.util.List;

/**
 * LiteLights' cloud choice, Layered levels and Layered fair-weather settings in the registry it shares with Almanac
 * (Layered Clouds' {@link SharedCloudSettings}). LiteLights registers above Almanac, so with both installed LiteLights
 * draws the clouds and its settings decide: Almanac's screen shows and changes {@code sky.clouds},
 * {@code sky.cloud_levels}, the density and size rows and {@code sky.cloud_detail} through this holder, and a change on LiteLights' own screen tells Almanac's. Almanac's own saved choice is left alone, for
 * when LiteLights is removed.
 */
public final class SharedCloudChoice implements SharedCloudSettings.Holder {
    /** Above Almanac's 0: LiteLights draws the clouds whenever it is installed. */
    private static final int PRIORITY = 100;
    private static final SharedCloudChoice INSTANCE = new SharedCloudChoice();
    /** The name the mods shared for the Dynamic clouds, which another mod may still set. */
    private static final String FORMER_DYNAMIC_KIND = "volumetric";

    private SharedCloudChoice() {
    }

    /** Registers the holder once the options exist, and passes on changes made on LiteLights' screen. */
    public static void register() {
        SharedCloudSettings.register(INSTANCE, PRIORITY);
        LiteLightsOptions.CLOUDS.addListener((before, after) -> SharedCloudSettings.changed());
        LiteLightsOptions.CLOUD_LEVELS.addListener((before, after) -> SharedCloudSettings.changed());
        LiteLightsOptions.CLOUD_DENSITY_SHARED.addListener((before, after) -> SharedCloudSettings.changed());
        for (FloatOption option : List.of(LiteLightsOptions.CLOUD_DENSITY, LiteLightsOptions.CLOUD_LARGEST,
                LiteLightsOptions.CLOUD_SIZE_VARIATION, LiteLightsOptions.CLOUD_TALL, LiteLightsOptions.CLOUD_CLEAR_PATCHES,
                LiteLightsOptions.CLOUD_DETAIL)) {
            option.addListener((before, after) -> SharedCloudSettings.changed());
        }
    }

    /**
     * The Layered clouds' fair-weather settings as the Sky page's rows have them, in whole percent, with Layered Clouds
     * 1.4.0's meaning: 1.3.0's sizes drawn with rounded shapes.
     */
    public static FairClouds fairCloudsNow() {
        return new FairClouds(percent(LiteLightsOptions.CLOUD_DENSITY), LiteLightsOptions.CLOUD_DENSITY_SHARED.get(),
            percent(LiteLightsOptions.CLOUD_LARGEST), percent(LiteLightsOptions.CLOUD_SIZE_VARIATION), percent(LiteLightsOptions.CLOUD_TALL),
            percent(LiteLightsOptions.CLOUD_CLEAR_PATCHES)).withShapes(FairClouds.Shapes.ONE_FOUR);
    }

    /** The Layered clouds' detail as the Sky page's row has it, in whole percent. */
    public static int detailNow() {
        return percent(LiteLightsOptions.CLOUD_DETAIL);
    }

    /** Sets the Sky page's rows to fair-weather settings, without saving; Clear patches only from settings that keep one. */
    public static void applyFairClouds(FairClouds fair) {
        LiteLightsOptions.CLOUD_DENSITY.set(fair.density() / 100.0f);
        LiteLightsOptions.CLOUD_DENSITY_SHARED.set(fair.shareDensity());
        LiteLightsOptions.CLOUD_LARGEST.set(fair.largest() / 100.0f);
        LiteLightsOptions.CLOUD_SIZE_VARIATION.set(fair.variation() / 100.0f);
        LiteLightsOptions.CLOUD_TALL.set(fair.tall() / 100.0f);
        if (fair.keepsClearPatches()) {
            LiteLightsOptions.CLOUD_CLEAR_PATCHES.set(fair.clearPatches() / 100.0f);
        }
    }

    private static int percent(FloatOption option) {
        return Math.round(option.value() * 100.0f);
    }

    /** The shared name of one of LiteLights' choices. */
    static String kindOf(Clouds clouds) {
        return switch (clouds) {
            case OFF -> SharedCloudSettings.OFF;
            case FLAT -> SharedCloudSettings.FLAT;
            case FANCY -> SharedCloudSettings.FANCY;
            case LAYERED -> SharedCloudSettings.LAYERED;
        };
    }

    @Override
    public String owner() {
        return "litelights";
    }

    @Override
    public List<String> kinds() {
        return Arrays.stream(Clouds.values()).map(SharedCloudChoice::kindOf).toList();
    }

    @Override
    public String kind() {
        return kindOf(LiteLightsOptions.CLOUDS.get());
    }

    @Override
    public void setKind(String kind) {
        // The Dynamic clouds went with 26.4; the Layered clouds take their place. The name is spelled
        // out here, as the library's constant for it is on its way out.
        if (FORMER_DYNAMIC_KIND.equals(kind)) {
            kind = SharedCloudSettings.LAYERED;
        }
        for (Clouds clouds : Clouds.values()) {
            if (kindOf(clouds).equals(kind)) {
                LiteLightsOptions.CLOUDS.set(clouds);
                LiteLightsConfig.saveIfChanged();
                return;
            }
        }
    }

    @Override
    public int levels() {
        return LiteLightsOptions.CLOUD_LEVELS.get();
    }

    @Override
    public void setLevels(int levels) {
        LiteLightsOptions.CLOUD_LEVELS.set(Math.clamp(levels, 1, LayeredLevels.MOST_LEVELS));
        LiteLightsConfig.saveIfChanged();
    }

    @Override
    public FairClouds fairClouds() {
        return fairCloudsNow();
    }

    @Override
    public void setFairClouds(FairClouds fairClouds) {
        applyFairClouds(fairClouds);
        LiteLightsConfig.saveIfChanged();
    }

    @Override
    public boolean keepsDetail() {
        return true;
    }

    @Override
    public int detail() {
        return detailNow();
    }

    @Override
    public void setDetail(int detail) {
        LiteLightsOptions.CLOUD_DETAIL.set(Math.clamp(detail, LayeredChunks.LEAST_DETAIL, LayeredChunks.MOST_DETAIL) / 100.0f);
        LiteLightsConfig.saveIfChanged();
    }
}
