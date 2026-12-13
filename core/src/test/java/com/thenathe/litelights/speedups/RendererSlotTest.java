package com.thenathe.litelights.speedups;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.common.collect.ImmutableMap;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

class RendererSlotTest {
    private static final class FakeType implements RendererSlot {
        private @Nullable Remembered remembered;

        @Override
        public @Nullable Remembered litelights$remembered() {
            return remembered;
        }

        @Override
        public void litelights$remember(Remembered remembered) {
            this.remembered = remembered;
        }
    }

    @Test
    void remembersOnlyWhatCameFromTheMapStillInUse() {
        FakeType chest = new FakeType();
        Object chestRenderer = new Object();
        Map<Object, Object> loaded = ImmutableMap.of(chest, chestRenderer);
        assertNull(RendererSlot.rememberedFrom(chest, loaded), "nothing remembered yet");
        chest.litelights$remember(new RendererSlot.Remembered(loaded, loaded.get(chest)));
        assertSame(chestRenderer, RendererSlot.rememberedFrom(chest, loaded).renderer());

        // A resource reload builds a new map: the old answer is not used, even for an equal map.
        Map<Object, Object> reloaded = ImmutableMap.of(chest, chestRenderer);
        assertNull(RendererSlot.rememberedFrom(chest, reloaded));
    }

    @Test
    void aTypeWithoutARendererRemembersThatToo() {
        FakeType marker = new FakeType();
        Map<Object, Object> loaded = ImmutableMap.of();
        marker.litelights$remember(new RendererSlot.Remembered(loaded, loaded.get(marker)));
        RendererSlot.Remembered remembered = RendererSlot.rememberedFrom(marker, loaded);
        assertNull(remembered.renderer());
    }

    @Test
    void onlyImmutableMapsAreRemembered() {
        assertTrue(RendererSlot.rememberable(ImmutableMap.of()));
        assertFalse(RendererSlot.rememberable(new HashMap<>()), "another mod's map could change under it");
    }
}
