package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The accuracy readings' finer counts (T1, seedspeed-137): land above the sea, signed bands, top blocks and snow. */
class AccuracyReadingTest {
    private static final int SEA_LEVEL = 63;

    @BeforeAll
    static void boot() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void landAboveTheSeaAndBandsAreCountedApart() {
        PredictedLand.Reading reading = new PredictedLand.Reading();
        var grass = Blocks.GRASS_BLOCK.defaultBlockState();
        var snow = Blocks.SNOW.defaultBlockState();
        reading.add(0, 40, SEA_LEVEL, true, Blocks.SAND.defaultBlockState(), Blocks.SAND.defaultBlockState());
        reading.add(3, 80, SEA_LEVEL, true, grass, grass);
        reading.add(-6, 120, SEA_LEVEL, false, snow, Blocks.STONE.defaultBlockState());
        reading.add(-1, 200, SEA_LEVEL, true, snow, snow);
        Map<String, Object> described = reading.describe();
        assertEquals(4L, described.get("columns"));
        assertEquals(3L, described.get("landColumns"));
        assertEquals(1.0 / 3.0, (Double) described.get("landWithinOne"), 1.0e-9);
        assertEquals(2.0 / 3.0, (Double) described.get("landWithinFour"), 1.0e-9);
        assertEquals(0.75, (Double) described.get("sameTopBlock"), 1.0e-9);
        assertEquals(2L, described.get("snowSeen"));
        assertEquals(1L, described.get("snowBoth"));
        Map<?, ?> bands = (Map<?, ?>) described.get("signedByBand");
        assertEquals(1L, ((Map<?, ?>) bands.get("underSea")).get("columns"));
        assertEquals(3.0, (Double) ((Map<?, ?>) bands.get("to32")).get("meanSigned"), 1.0e-9);
        assertEquals(1.0, (Double) ((Map<?, ?>) bands.get("to96")).get("lower"), 1.0e-9);
        assertEquals(1L, ((Map<?, ?>) bands.get("higher")).get("columns"));
    }
}
