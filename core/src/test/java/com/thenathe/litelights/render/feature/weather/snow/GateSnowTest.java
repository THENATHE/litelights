package com.thenathe.litelights.render.feature.weather.snow;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

/**
 * The snow on an open fence gate lies on its leaves where the game draws them (snowfix135, the
 * owner: "when you open it the snow goes to the wrong side"): for each facing, in a wall and out of
 * one, the drawn shape's tops match the game's own open gate model, turned as its blockstate file
 * turns it.
 */
class GateSnowTest {
    @Test
    void anOpenGatesSnowFollowsItsLeavesForEveryFacing() {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (boolean inWall : new boolean[] {false, true}) {
                String variant = String.format(Locale.ROOT, "facing=%s,in_wall=%s,open=true", facing.getSerializedName(), inWall);
                String model = ModelShapes.variantModel("oak_fence_gate", variant);
                int[] drawn = ModelShapes.topHeights(model + "@" + ModelShapes.variantTurn("oak_fence_gate", variant));
                int[] snowedOn = SnowSurfaces.ofBoxes(DrawnShapes.openGate(facing, inWall)).heights();
                assertArrayEquals(drawn, snowedOn, variant);
            }
        }
    }

    @Test
    void theLeavesOfAnOpenGateFacingNorthAreOnItsNorthSide() {
        SnowSurfaces north = SnowSurfaces.ofBoxes(DrawnShapes.openGate(Direction.NORTH, false));
        assertTrue(north.heightAt(1, 3) > 0, "a leaf swung north");
        assertTrue(north.heightAt(1, 12) == 0, "nothing on the side it swung away from");
    }
}
