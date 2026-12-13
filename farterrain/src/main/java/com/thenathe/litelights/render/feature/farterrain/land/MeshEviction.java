package com.thenathe.litelights.render.feature.farterrain.land;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToLongFunction;

/**
 * Which meshes to let go of when video memory is full: those wanted longest ago, oldest first.
 *
 * <p>The answer is a list of keys, never the map's own entries. fastutil's open hash maps hand out
 * entries that point at a slot in the table, and removing a key moves other keys between slots, so
 * entries copied out of the map before a removal can afterwards read another tile's mesh or none
 * at all. 1.3.2 removed meshes while walking such a copy; with the memory budget full that threw
 * (a null mesh), and every throw closed and reopened the whole far terrain session.
 */
final class MeshEviction {
    private MeshEviction() {
    }

    /**
     * The keys of at most {@code most} meshes last wanted no later than {@code cutoff}, the oldest
     * first. Nothing in the map is changed.
     */
    static <E> List<Long> oldestBefore(Long2ObjectMap<E> meshes, ToLongFunction<E> wantedAt, long cutoff, int most) {
        List<Long> keys = new ArrayList<>();
        for (Long2ObjectMap.Entry<E> entry : meshes.long2ObjectEntrySet()) {
            if (wantedAt.applyAsLong(entry.getValue()) <= cutoff) {
                keys.add(entry.getLongKey());
            }
        }
        keys.sort(Comparator.comparingLong(key -> wantedAt.applyAsLong(meshes.get((long) key))));
        return keys.size() <= most ? keys : new ArrayList<>(keys.subList(0, most));
    }
}
