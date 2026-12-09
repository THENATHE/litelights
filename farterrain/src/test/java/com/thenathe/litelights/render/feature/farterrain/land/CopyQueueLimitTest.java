package com.thenathe.litelights.render.feature.farterrain.land;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class CopyQueueLimitTest {
    @Test
    void loadedChunksWaitWhileTheStoreIsBehind() {
        assertEquals(48, FarLandSession.copiesAllowed(0), "a tick's worth with nothing waiting");
        assertEquals(48, FarLandSession.copiesAllowed(FarLandSession.MAX_WAITING_COPIES - 48));
        assertEquals(6, FarLandSession.copiesAllowed(FarLandSession.MAX_WAITING_COPIES - 6), "only up to the limit");
        assertEquals(0, FarLandSession.copiesAllowed(FarLandSession.MAX_WAITING_COPIES));
        assertEquals(0, FarLandSession.copiesAllowed(FarLandSession.MAX_WAITING_COPIES + 300), "unloading chunks may push it past");
    }
}
