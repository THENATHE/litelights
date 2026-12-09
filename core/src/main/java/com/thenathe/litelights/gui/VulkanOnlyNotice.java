package com.thenathe.litelights.gui;

import com.thenathe.litelights.LiteLightsClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;

/**
 * The one notice that LiteLights is switched off this session (VulkanOnly): a line in the log as the
 * graphics device is created, and a toast over the first title screen once the game has loaded.
 * The settings screen explains the rest ({@link VulkanOnlyScreen}).
 */
public final class VulkanOnlyNotice {
    /** Long enough to read its three or four lines. */
    private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId(15000L);

    private static boolean toastShown;

    private VulkanOnlyNotice() {
    }

    /** The log line, as LiteLights switches itself off. */
    public static void logSwitchedOff(String backend) {
        LiteLightsClient.LOG.info("LiteLights needs Vulkan on this Minecraft version and the game is running on {}, so LiteLights "
            + "is switched off for this session. To turn it on, set Video Settings > Graphics API to Prefer Vulkan and restart.", backend);
    }

    /** Shows the toast the first time it is asked for this session; afterwards does nothing. */
    static void showToastOnce(Minecraft minecraft, String backend) {
        if (toastShown) {
            return;
        }
        toastShown = true;
        SystemToast.add(minecraft.gui.toastManager(), TOAST, Component.translatable("litelights.vulkan_only.toast.title", backend),
            Component.translatable("litelights.vulkan_only.toast.message", optionName(), screenName(), vulkanChoice()));
    }

    /** For QA: whether the toast has been shown this session. */
    public static boolean toastShown() {
        return toastShown;
    }

    /** The game's own names for where the setting is, so they read as the player's game shows them. */
    static Component optionName() {
        return Component.translatable("options.graphicsApi");
    }

    static Component screenName() {
        return Component.translatable("options.videoTitle");
    }

    static Component vulkanChoice() {
        return Component.translatable("options.graphicsApi.vulkanNonExperimental");
    }
}
