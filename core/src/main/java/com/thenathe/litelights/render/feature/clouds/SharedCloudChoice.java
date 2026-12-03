package com.thenathe.litelights.render.feature.clouds;

import com.thenathe.layeredclouds.LayeredLevels;
import com.thenathe.layeredclouds.SharedCloudSettings;
import com.thenathe.litelights.config.LiteLightsConfig;
import com.thenathe.litelights.config.LiteLightsOptions;
import com.thenathe.litelights.config.LiteLightsOptions.Clouds;
import java.util.Arrays;
import java.util.List;

/**
 * LiteLights' cloud choice and Layered levels in the registry it shares with Almanac (Layered Clouds'
 * {@link SharedCloudSettings}). LiteLights registers above Almanac, so with both installed LiteLights draws the clouds
 * and its settings decide: Almanac's screen shows and changes {@code sky.clouds} and {@code sky.cloud_levels} through
 * this holder, and a change on LiteLights' own screen tells Almanac's. Almanac's own saved choice is left alone, for
 * when LiteLights is removed.
 */
public final class SharedCloudChoice implements SharedCloudSettings.Holder {
    /** Above Almanac's 0: LiteLights draws the clouds whenever it is installed. */
    private static final int PRIORITY = 100;
    private static final SharedCloudChoice INSTANCE = new SharedCloudChoice();

    private SharedCloudChoice() {
    }

    /** Registers the holder once the options exist, and passes on changes made on LiteLights' screen. */
    public static void register() {
        SharedCloudSettings.register(INSTANCE, PRIORITY);
        LiteLightsOptions.CLOUDS.addListener((before, after) -> SharedCloudSettings.changed());
        LiteLightsOptions.CLOUD_LEVELS.addListener((before, after) -> SharedCloudSettings.changed());
    }

    /** The shared name of one of LiteLights' choices: the Dynamic clouds are "volumetric" between the mods. */
    static String kindOf(Clouds clouds) {
        return switch (clouds) {
            case OFF -> SharedCloudSettings.OFF;
            case FLAT -> SharedCloudSettings.FLAT;
            case FANCY -> SharedCloudSettings.FANCY;
            case LAYERED -> SharedCloudSettings.LAYERED;
            case DYNAMIC -> SharedCloudSettings.VOLUMETRIC;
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
}
