package com.thenathe.litelights.api;

/** Lets tests in other packages put the backend decision back to undecided. */
public final class VulkanOnlyForTests {
    private VulkanOnlyForTests() {
    }

    public static void forget() {
        VulkanOnly.forget();
    }
}
