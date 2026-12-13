package com.thenathe.litelights.speedups;

import com.google.common.collect.ImmutableMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/**
 * A block entity type's remembered renderer. Every frame each block entity in view looks up its
 * renderer in the dispatcher's map, a hash lookup each time; with this, each type keeps the answer
 * along with the map it came from, and the next lookup is a field read and one comparison.
 *
 * <p>The answer is only reused while the dispatcher still holds that very map, and only when it is
 * an immutable one, as vanilla builds it: the dispatcher swaps in a new map on every resource
 * reload, so the comparison alone notices a reload, and an immutable map can't give a different
 * answer later. The map and renderer are kept in one immutable record so a lookup from another
 * thread sees both or neither.
 *
 * <p>A faster block entity renderer lookup is an idea from Vectors 1.6.0 (MIT; CREDITS.md), which
 * copies the map into an identity map; measured, that is no quicker than vanilla's map, so the
 * remembered renderer here is LiteLights' own.
 */
public interface RendererSlot {
    @Nullable Remembered litelights$remembered();

    void litelights$remember(Remembered remembered);

    /** A renderer (null when the type has none) and the map it was read from. */
    record Remembered(Map<?, ?> source, @Nullable Object renderer) {
    }

    /** Whether this map's answers can be remembered: only an immutable map's can. */
    static boolean rememberable(Map<?, ?> renderers) {
        return renderers instanceof ImmutableMap<?, ?>;
    }

    /** The slot's remembered entry if it came from this very map, or null when the map must be asked. */
    static @Nullable Remembered rememberedFrom(RendererSlot slot, Map<?, ?> renderers) {
        Remembered remembered = slot.litelights$remembered();
        return remembered != null && remembered.source() == renderers ? remembered : null;
    }
}
