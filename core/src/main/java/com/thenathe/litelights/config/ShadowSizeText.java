package com.thenathe.litelights.config;

import net.minecraft.network.chat.Component;

/** The line under the custom shadow size: the video memory it takes, and the size in use when the card couldn't make it. */
final class ShadowSizeText {
    private ShadowSizeText() {
    }

    static Component detail() {
        int wanted = LiteLightsOptions.SHADOW_CUSTOM_SIZE.value();
        String memory = Long.toString(ShadowMapSizes.sunMapBytes(wanted) >> 20);
        int inUse = ShadowMapSizes.inUse();
        boolean custom = LiteLightsOptions.SHADOW_DETAIL.get() == LiteLightsOptions.ShadowDetail.CUSTOM;
        if (custom && inUse > 0 && inUse != wanted) {
            return Component.translatable("litelights.shadows.custom_size.in_use", memory, inUse);
        }
        return Component.translatable("litelights.shadows.custom_size.memory", memory);
    }
}
