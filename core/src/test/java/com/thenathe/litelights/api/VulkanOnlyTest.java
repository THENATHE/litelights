package com.thenathe.litelights.api;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VulkanOnlyTest {
    @AfterEach
    void forgetTheDecision() {
        VulkanOnly.forget();
    }

    @Test
    void undecidedCountsAsRunning() {
        assertFalse(VulkanOnly.switchedOff());
        assertNull(VulkanOnly.backend());
    }

    @Test
    void runsOnVulkan() {
        assertTrue(VulkanOnly.decide("Vulkan"));
        assertFalse(VulkanOnly.switchedOff());
        assertEquals("Vulkan", VulkanOnly.backend());
    }

    @Test
    void switchesOffOnOpenGl() {
        assertFalse(VulkanOnly.decide("OpenGL"));
        assertTrue(VulkanOnly.switchedOff());
        assertEquals("OpenGL", VulkanOnly.backend());
    }

    @Test
    void anyOtherBackendSwitchesItOffToo() {
        assertTrue(VulkanOnly.runsOn("vulkan"));
        assertFalse(VulkanOnly.runsOn("Metal"));
        assertFalse(VulkanOnly.runsOn(""));
        assertFalse(VulkanOnly.runsOn(null));
    }

    @Test
    void theBackendIsDecidedOnce() {
        VulkanOnly.decide("OpenGL");
        assertThrows(IllegalStateException.class, () -> VulkanOnly.decide("Vulkan"));
        assertTrue(VulkanOnly.switchedOff());
    }
}
