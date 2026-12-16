package com.thenathe.litelights.render.feature.farterrain.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.junit.jupiter.api.Test;

/**
 * The structure sets whose pieces are never built on predicted land aren't laid out at all
 * (seedspeed-137): every start that is built is still there, in the same place, and only the
 * never-built ones are gone.
 */
class StructureStartsTest {
    private static final long SEED = 20261125L;

    @Test
    void onlyStructuresNeverBuiltAreLeftOut() {
        PredictionInputs inputs = VanillaGenerationData.get().inputsFor("minecraft:overworld", SEED).orElseThrow();
        VanillaGenerationData.readyBlocks();
        LevelHeightAccessor heights = LevelHeightAccessor.create(-64, 384);
        StructureStarts everySet = new StructureStarts(inputs, heights, true);
        StructureStarts built = new StructureStarts(inputs, heights);
        int neverBuilt = 0;
        for (int[] at : new int[][] {{0, 0}, {3072, -1024}, {-2048, 2560}}) {
            List<String> expected = new ArrayList<>();
            for (StructureStart start : everySet.touching(at[0], at[1], at[0] + 1023, at[1] + 1023)) {
                if (StructureStarts.built(start.getStructure().step())) {
                    expected.add(describe(start));
                } else {
                    neverBuilt++;
                }
            }
            List<String> made = new ArrayList<>();
            for (StructureStart start : built.touching(at[0], at[1], at[0] + 1023, at[1] + 1023)) {
                made.add(describe(start));
            }
            assertEquals(expected, made, "starts round " + at[0] + ", " + at[1]);
        }
        System.out.println("Structure starts laid out: " + everySet.started() + " before, " + built.started() + " now; never built " + neverBuilt);
        assertTrue(neverBuilt > 0, "some structures that are never built (mineshafts, buried treasure) round the places");
    }

    private static String describe(StructureStart start) {
        return start.getStructure().type() + " " + start.getBoundingBox();
    }
}
