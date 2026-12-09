package com.thenathe.litelights.api;

import org.jspecify.annotations.Nullable;

/**
 * Whether LiteLights runs this session. On Minecraft 26.4 LiteLights draws on the Vulkan backend
 * only (the owner's decision): on any other backend, OpenGL today, it switches itself off as the
 * game's graphics device is created, and the game draws its own picture. Every hook, listener and
 * module start of LiteLights asks {@link #switchedOff()} before doing anything
 * (docs/ARCHITECTURE.md, "Vulkan only").
 *
 * <p>Until the device exists nothing is decided, and undecided counts as running: what happens
 * earlier (the client entrypoint, pipelines built as their classes load) goes on as it always did,
 * and on OpenGL none of it is used afterwards.
 */
public final class VulkanOnly {
    /** The backend LiteLights draws on, as the game's device info names it. */
    public static final String VULKAN = "Vulkan";

    private static volatile boolean switchedOff;
    private static volatile @Nullable String backend;

    private VulkanOnly() {
    }

    /** Whether LiteLights is switched off for this session: the game draws on another backend than Vulkan. */
    public static boolean switchedOff() {
        return switchedOff;
    }

    /** The graphics backend the game draws on, as its device info names it, or null before the device exists. */
    public static @Nullable String backend() {
        return backend;
    }

    /**
     * Called once by core as the game's graphics device is created, before the window and the
     * first resource load. Returns whether LiteLights runs this session.
     */
    public static boolean decide(String backendName) {
        if (backend != null) {
            throw new IllegalStateException("The graphics backend was already decided: " + backend);
        }
        switchedOff = !runsOn(backendName);
        backend = backendName;
        return !switchedOff;
    }

    /** Whether LiteLights draws on this backend. */
    static boolean runsOn(@Nullable String backendName) {
        return VULKAN.equalsIgnoreCase(backendName);
    }

    /** For tests: back to undecided. */
    static void forget() {
        switchedOff = false;
        backend = null;
    }
}
