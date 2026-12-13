package com.thenathe.litelights.render.feature.particles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.thenathe.litelights.render.RenderSettings.ParticleDensity;
import org.junit.jupiter.api.Test;

class SpawnQueueNearReserveTest {
    private static final double CAMERA_X = 100.0;
    private static final double CAMERA_Z = -40.0;

    @Test
    void farSpawnsStopAtTheNearReserveAndNearOnesFillTheCap() {
        SpawnQueue queue = startedQueue(true);
        int fireCap = queue.categoryCap(ParticleCategory.FIRE);
        int reserve = Math.round(fireCap * SpawnQueue.NEAR_RESERVE_SHARE);
        assertTrue(reserve > 0, "Full has a reserve to test");

        int farAccepted = fill(queue, ParticleKind.EMBER, CAMERA_X + 40.0, CAMERA_Z);
        assertEquals(fireCap - reserve, farAccepted, "far embers leave the reserve");
        assertEquals(reserve, queue.roomInCap(ParticleCategory.FIRE));
        assertTrue(queue.farRefused() > 0);

        int nearAccepted = fill(queue, ParticleKind.EMBER, CAMERA_X + 3.0, CAMERA_Z - 5.0);
        assertEquals(reserve, nearAccepted, "near embers take the reserve");
        assertEquals(0, queue.roomInCap(ParticleCategory.FIRE));
    }

    @Test
    void nearMeansWithinSixteenBlocksAcrossWhateverTheHeight() {
        SpawnQueue queue = startedQueue(true);
        fill(queue, ParticleKind.EMBER, CAMERA_X + 40.0, CAMERA_Z);
        assertTrue(queue.admits(ParticleKind.EMBER, CAMERA_X + SpawnQueue.NEAR_RADIUS, CAMERA_Z));
        assertTrue(queue.admits(ParticleKind.EMBER, CAMERA_X - 11.0, CAMERA_Z + 11.0));
        assertTrue(!queue.admits(ParticleKind.EMBER, CAMERA_X - 12.0, CAMERA_Z + 12.0));
        // Height doesn't count: a spawn straight above the camera is near.
        assertTrue(queue.add(ParticleKind.EMBER, CAMERA_X, 300.0, CAMERA_Z, 0, 0, 0, 0.1f, 20, -1, 0, 1));
    }

    @Test
    void hazeKeepsTheWholeCapBecauseItIsPlacedAwayFromTheCamera() {
        SpawnQueue queue = startedQueue(true);
        int weatherCap = queue.categoryCap(ParticleCategory.WEATHER);
        int accepted = 0;
        for (int i = 0; i < weatherCap + 10; i++) {
            if (queue.add(ParticleKind.MIST, CAMERA_X + 30.0, 70.0, CAMERA_Z, 0, 0, 0, 5.0f, 20, -1, 0, i)) {
                accepted++;
            }
        }
        assertEquals(weatherCap, accepted);
        assertEquals(0, queue.farRefused());
    }

    @Test
    void theSwitchPutsTheOldRuleBack() {
        SpawnQueue queue = startedQueue(false);
        int fireCap = queue.categoryCap(ParticleCategory.FIRE);
        assertEquals(fireCap, fill(queue, ParticleKind.EMBER, CAMERA_X + 40.0, CAMERA_Z));
        assertEquals(0, queue.farRefused());
    }

    @Test
    void aCategoryWithRoomToSpareTakesFarSpawnsAsBefore() {
        SpawnQueue queue = startedQueue(true);
        for (int i = 0; i < 20; i++) {
            assertTrue(queue.add(ParticleKind.EMBER, CAMERA_X + 200.0, 64.0, CAMERA_Z + 200.0, 0, 0, 0, 0.1f, 20, -1, 0, i));
        }
        assertEquals(0, queue.farRefused());
    }

    @Test
    void theRefusalCountStartsAgainEachTick() {
        SpawnQueue queue = startedQueue(true);
        fill(queue, ParticleKind.EMBER, CAMERA_X + 40.0, CAMERA_Z);
        assertTrue(queue.farRefused() > 0);
        queue.begin(ParticleDensity.FULL, ParticleBudget.unscaled(), new int[ParticleCategory.values().length], 0);
        assertEquals(0, queue.farRefused());
    }

    private static SpawnQueue startedQueue(boolean reserveNear) {
        SpawnQueue queue = new SpawnQueue();
        queue.begin(ParticleDensity.FULL, ParticleBudget.unscaled(), new int[ParticleCategory.values().length], 0);
        queue.camera(CAMERA_X, CAMERA_Z, reserveNear);
        return queue;
    }

    /** Adds this kind at (x, z) until the queue refuses twice the cap's worth, and says how many it took. */
    private static int fill(SpawnQueue queue, ParticleKind kind, double x, double z) {
        int accepted = 0;
        int tries = queue.categoryCap(kind.category) * 2;
        for (int i = 0; i < tries; i++) {
            if (queue.add(kind, x, 64.0, z, 0, 0, 0, 0.1f, 20, -1, 0, i)) {
                accepted++;
            }
        }
        return accepted;
    }
}
