package com.thenathe.litelights.render.feature.farterrain.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.level.LevelHeightAccessor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The start-up check passes on the game's own generator and fails on one that makes other land. */
class SelfCheckTest {
    private static final long SEED = 20261125L;
    private static PredictionInputs inputs;

    @BeforeAll
    static void load() {
        inputs = VanillaGenerationData.get().inputsFor("minecraft:overworld", SEED).orElseThrow();
        VanillaGenerationData.readyBlocks();
    }

    @Test
    void theGamesOwnGeneratorPasses() {
        for (int[] around : new int[][] {{0, 0}, {5000, -7000}}) {
            SelfCheck.Result result = SelfCheck.run(inputs, around[0], around[1]);
            assertTrue(result.passed(), String.valueOf(result));
            assertEquals(12, result.checked());
        }
    }

    /** A generator that makes its land ten blocks higher in its own code, as a mod's mixin might. */
    @Test
    void aGeneratorThatMakesOtherLandFails() {
        SelfCheck.Result honest = SelfCheck.run(inputs, 0, 0);
        LevelHeightAccessor heights = LevelHeightAccessor.create(inputs.generator().getMinY(), inputs.generator().getGenDepth());
        SelfCheck.Result result = SelfCheck.run(inputs, 0, 0,
            (blockX, blockZ) -> inputs.generator().getBaseColumn(blockX, blockZ, heights, inputs.randomState()).topBlockY() + 10);
        assertTrue(honest.passed(), String.valueOf(honest));
        assertFalse(result.passed(), String.valueOf(result));
        assertTrue(result.worstOff() >= 10, String.valueOf(result));
    }
}
