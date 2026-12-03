package com.thenathe.litelights.render.feature.farterrain.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.litelights.render.feature.farterrain.land.FarTerrainExtensions;
import com.thenathe.litelights.render.feature.farterrain.land.TileKey;
import com.thenathe.litelights.render.feature.farterrain.land.TileVoxels;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Other mods' hooks through far terrain's API: a prediction provider's blocks in predicted land, and hooks that fail dropped. */
class FarTerrainApiTest {
    private static PredictionInputs inputs;

    @BeforeAll
    static void load() {
        inputs = VanillaGenerationData.get().inputsFor("minecraft:overworld", 20261125L).orElseThrow();
        VanillaGenerationData.readyBlocks();
    }

    @AfterEach
    void forget() {
        FarTerrainExtensions.clear();
    }

    @Test
    void aProvidersBlocksStandInPredictedLand() {
        long key = TileKey.of(0, 3, -5);
        int x = TileKey.originX(key) + 7;
        int z = TileKey.originZ(key) + 9;
        // A mod's beacon: a gold pillar five blocks over the ground at one column.
        FarTerrainExtensions.add("test", null, square -> {
            int top = square.topY(x, z);
            for (int y = top + 1; y <= top + 5; y++) {
                square.setBlock(x, y, z, Blocks.GOLD_BLOCK.defaultBlockState());
            }
        });
        TerrainSamplerTest.TableIds ids = new TerrainSamplerTest.TableIds();
        TileVoxels tile = new TerrainSampler(inputs, -64, 384, ids, null).sample(key);
        int gold = 0;
        for (int y = 0; y < tile.height; y++) {
            int state = tile.states[TileVoxels.index(7, y, 9)];
            if (state != 0 && ids.state(state).is(Blocks.GOLD_BLOCK)) {
                gold++;
            }
        }
        assertEquals(5, gold, "the provider's pillar in the predicted tile");
    }

    @Test
    void aHookThatThrowsIsDroppedAndTheRestGoOn() {
        FarTerrainExtensions.add("broken", (state, x, y, z) -> {
            throw new IllegalStateException("broken");
        }, null);
        FarTerrainExtensions.add("fine", (state, x, y, z) -> state.is(Blocks.SNOW) ? Blocks.AIR.defaultBlockState() : state, null);
        BlockState kept = FarTerrainExtensions.rewrite(Blocks.SNOW.defaultBlockState(), 0, 64, 0);
        assertTrue(kept.isAir(), "the working rewrite still ran");
        assertTrue(FarTerrainExtensions.rewriting());
        assertEquals(Blocks.STONE.defaultBlockState(), FarTerrainExtensions.rewrite(Blocks.STONE.defaultBlockState(), 0, 0, 0));
        FarTerrainExtensions.clear();
        assertFalse(FarTerrainExtensions.rewriting());
    }
}
