package com.thenathe.litelights.speedups;

import com.mojang.blaze3d.audio.ListenerTransform;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/**
 * Lets the sound engine's per-frame listener update be skipped when it would change nothing.
 * Vanilla hands the sound thread a new listener position and facing every frame, which allocates
 * the transform and a task and makes two OpenAL calls, whether or not the camera moved.
 *
 * <p>An update is skipped only when both hold: the last update handed over (the newest one queued
 * for the sound thread, so nothing older can land after it) had exactly these values, and the
 * listener holds exactly the transform vanilla would build from them now. The second catches the
 * sound engine starting again (a device change or a sound reload), which puts the listener back at
 * its starting transform: the next frame then sends the camera again, as vanilla would. Values are
 * compared bit for bit, so -0 and 0, or any rounding, count as a change.
 *
 * <p>Skipping the listener update while the camera hasn't moved or turned is an idea from Vectors
 * 1.6.0 (MIT; CREDITS.md), whose check against its own last copy is adapted here; the check
 * against the listener's transform is LiteLights' own.
 */
public final class StillSoundListener {
    private boolean handedOver;
    private long positionX;
    private long positionY;
    private long positionZ;
    private int forwardX;
    private int forwardY;
    private int forwardZ;
    private int upX;
    private int upY;
    private int upZ;

    /** Whether vanilla's update for this camera can be skipped, given the listener's transform now. */
    public boolean unchanged(Vec3 position, Vector3fc forward, Vector3fc up, ListenerTransform listener) {
        return handedOver && lastHandedOver(position, forward, up) && holds(listener, position, forward, up);
    }

    /** Notes the values of an update that goes ahead. */
    public void handedOver(Vec3 position, Vector3fc forward, Vector3fc up) {
        handedOver = true;
        positionX = Double.doubleToRawLongBits(position.x);
        positionY = Double.doubleToRawLongBits(position.y);
        positionZ = Double.doubleToRawLongBits(position.z);
        forwardX = Float.floatToRawIntBits(forward.x());
        forwardY = Float.floatToRawIntBits(forward.y());
        forwardZ = Float.floatToRawIntBits(forward.z());
        upX = Float.floatToRawIntBits(up.x());
        upY = Float.floatToRawIntBits(up.y());
        upZ = Float.floatToRawIntBits(up.z());
    }

    private boolean lastHandedOver(Vec3 position, Vector3fc forward, Vector3fc up) {
        return positionX == Double.doubleToRawLongBits(position.x)
            && positionY == Double.doubleToRawLongBits(position.y)
            && positionZ == Double.doubleToRawLongBits(position.z)
            && forwardX == Float.floatToRawIntBits(forward.x())
            && forwardY == Float.floatToRawIntBits(forward.y())
            && forwardZ == Float.floatToRawIntBits(forward.z())
            && upX == Float.floatToRawIntBits(up.x())
            && upY == Float.floatToRawIntBits(up.y())
            && upZ == Float.floatToRawIntBits(up.z());
    }

    /** Whether the listener holds what vanilla builds: the camera's position, and its facing widened to doubles. */
    static boolean holds(ListenerTransform listener, Vec3 position, Vector3fc forward, Vector3fc up) {
        return same(listener.position().x, position.x)
            && same(listener.position().y, position.y)
            && same(listener.position().z, position.z)
            && same(listener.forward().x, forward.x())
            && same(listener.forward().y, forward.y())
            && same(listener.forward().z, forward.z())
            && same(listener.up().x, up.x())
            && same(listener.up().y, up.y())
            && same(listener.up().z, up.z());
    }

    private static boolean same(double held, double wanted) {
        return Double.doubleToRawLongBits(held) == Double.doubleToRawLongBits(wanted);
    }
}
