package com.thenathe.litelights.render.feature.farterrain.seed;

/** Vanilla's blocks, their tags and shapes, ready for tests outside this package. */
public final class VanillaBlocksForTests {
    private VanillaBlocksForTests() {
    }

    public static void ready() {
        VanillaGenerationData.get();
        VanillaGenerationData.readyBlocks();
    }
}
