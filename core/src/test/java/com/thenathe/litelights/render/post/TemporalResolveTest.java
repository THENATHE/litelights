package com.thenathe.litelights.render.post;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;

/** Whether a temporal pass resolves the frame: yes as soon as any registered pass says so. */
class TemporalResolveTest {
    @Test
    void anyRegisteredPassSayingYesIsEnough() {
        AtomicBoolean first = new AtomicBoolean();
        AtomicBoolean second = new AtomicBoolean();
        TemporalResolve.register(settings -> first.get());
        TemporalResolve.register(settings -> second.get());
        assertFalse(TemporalResolve.thisFrame(null));
        second.set(true);
        assertTrue(TemporalResolve.thisFrame(null));
        second.set(false);
        first.set(true);
        assertTrue(TemporalResolve.thisFrame(null));
        first.set(false);
    }
}
