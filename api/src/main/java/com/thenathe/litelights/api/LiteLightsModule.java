package com.thenathe.litelights.api;

/**
 * A module's entrypoint, listed under {@value #ENTRYPOINT} in fabric.mod.json. Core starts every
 * module once, during client start-up: after the API is installed, as the game's graphics device is
 * created, and only when LiteLights runs on that backend ({@link VulkanOnly}). That is before the
 * first resource load and the first frame (docs/ARCHITECTURE.md, "Modules").
 */
public interface LiteLightsModule {
    String ENTRYPOINT = "litelights:module";

    void initialize();
}
