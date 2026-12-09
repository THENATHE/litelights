package com.thenathe.litelights.render.feature.farterrain.seed;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

/** The real world refuses only the thread placing features on predicted land, and only while it does. */
class PredictionGuardTest {
    @Test
    void refusesOnlyThePlacingThreadWhileItPlaces() throws Exception {
        assertDoesNotThrow(() -> PredictionGuard.refuse("before"));
        PredictionGuard.placing();
        try {
            assertThrows(PredictionGuard.Refused.class, () -> PredictionGuard.refuse("while placing"));
            // The server thread, or any other, goes on as ever.
            CompletableFuture.runAsync(() -> PredictionGuard.refuse("another thread")).get();
            // Placing again on the same thread is the same placing.
            PredictionGuard.placing();
            assertThrows(PredictionGuard.Refused.class, () -> PredictionGuard.refuse("still placing"));
        } finally {
            PredictionGuard.placed();
        }
        assertDoesNotThrow(() -> PredictionGuard.refuse("after"));
    }
}
