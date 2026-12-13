package com.thenathe.litelights.speedups;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mojang.blaze3d.audio.ListenerTransform;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class StillSoundListenerTest {
    private static final Vec3 POSITION = new Vec3(12.5, 70.62, -300.25);
    private static final Vector3f FORWARD = new Vector3f(0.3f, -0.2f, 0.93f);
    private static final Vector3f UP = new Vector3f(0.06f, 0.98f, 0.2f);

    /** What vanilla's updateSource builds for this camera. */
    private static ListenerTransform vanilla(Vec3 position, Vector3f forward, Vector3f up) {
        return new ListenerTransform(position, new Vec3(forward), new Vec3(up));
    }

    @Test
    void skipsOnlyOnceTheSameCameraHasBeenHandedOverAndTheListenerHoldsIt() {
        StillSoundListener still = new StillSoundListener();
        assertFalse(still.unchanged(POSITION, FORWARD, UP, vanilla(POSITION, FORWARD, UP)), "nothing handed over yet");
        still.handedOver(POSITION, FORWARD, UP);
        assertFalse(still.unchanged(POSITION, FORWARD, UP, ListenerTransform.INITIAL), "the sound thread hasn't taken it yet");
        assertTrue(still.unchanged(POSITION, FORWARD, UP, vanilla(POSITION, FORWARD, UP)));
    }

    @Test
    void anyMoveOrTurnGoesAhead() {
        StillSoundListener still = new StillSoundListener();
        still.handedOver(POSITION, FORWARD, UP);
        ListenerTransform held = vanilla(POSITION, FORWARD, UP);
        assertFalse(still.unchanged(POSITION.add(0.0, 1.0e-9, 0.0), FORWARD, UP, held));
        assertFalse(still.unchanged(POSITION, new Vector3f(FORWARD).add(1.0e-6f, 0.0f, 0.0f), UP, held));
        assertFalse(still.unchanged(POSITION, FORWARD, new Vector3f(UP).add(0.0f, 0.0f, 1.0e-6f), held));
        assertFalse(still.unchanged(new Vec3(-0.0, 64.0, 0.0), FORWARD, UP, vanilla(new Vec3(0.0, 64.0, 0.0), FORWARD, UP)),
            "-0 and 0 count as a change");
    }

    @Test
    void aNewerUpdateStillOnItsWayIsNeverSkippedOver() {
        // Moved away and back: the listener still holds the first position while the move is
        // queued, so the move back must be sent or the move would land after it.
        StillSoundListener still = new StillSoundListener();
        Vec3 elsewhere = POSITION.add(3.0, 0.0, 0.0);
        still.handedOver(POSITION, FORWARD, UP);
        still.handedOver(elsewhere, FORWARD, UP);
        assertFalse(still.unchanged(POSITION, FORWARD, UP, vanilla(POSITION, FORWARD, UP)));
    }

    @Test
    void aRestartedSoundEngineGetsTheCameraAgain() {
        StillSoundListener still = new StillSoundListener();
        still.handedOver(POSITION, FORWARD, UP);
        assertFalse(still.unchanged(POSITION, FORWARD, UP, ListenerTransform.INITIAL));
    }
}
