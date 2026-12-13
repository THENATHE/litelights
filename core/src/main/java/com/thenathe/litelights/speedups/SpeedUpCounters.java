package com.thenathe.litelights.speedups;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * How much work the game speed-ups on General have saved, for QA runs only. Nothing is counted
 * until {@link #count} turns counting on, so the speed-ups' hot paths pay one field read and no
 * more in play. The counts are plain fields: the block entity lookups can come from more than one
 * thread, and a count that misses the odd increment is good enough for a per-second figure.
 */
public final class SpeedUpCounters {
    private static boolean counting;
    private static long ambientLookups;
    private static long ambientFromCache;
    private static long listenerUpdates;
    private static long listenerSkips;
    private static long rendererLookups;
    private static long rendererFromSlot;

    private SpeedUpCounters() {
    }

    public static boolean counting() {
        return counting;
    }

    /** QA only: starts counting from zero, or stops. */
    public static void count(boolean on) {
        ambientLookups = 0;
        ambientFromCache = 0;
        listenerUpdates = 0;
        listenerSkips = 0;
        rendererLookups = 0;
        rendererFromSlot = 0;
        counting = on;
    }

    /** An ambient particle lookup during the random display tick while the cache could be used. */
    public static void ambientLookup() {
        ambientLookups++;
    }

    /** One of those answered from the cache. */
    public static void ambientFromCache() {
        ambientFromCache++;
    }

    /** A camera update for the sound listener, skipped or not. */
    public static void listenerUpdate(boolean skipped) {
        listenerUpdates++;
        if (skipped) {
            listenerSkips++;
        }
    }

    /** A block entity renderer lookup, answered by the type's remembered renderer or not. */
    public static void rendererLookup(boolean fromSlot) {
        rendererLookups++;
        if (fromSlot) {
            rendererFromSlot++;
        }
    }

    /** QA only: the counts since {@link #count} turned counting on. */
    public static Map<String, Object> describe() {
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("ambientLookups", ambientLookups);
        counts.put("ambientFromCache", ambientFromCache);
        counts.put("listenerUpdates", listenerUpdates);
        counts.put("listenerSkips", listenerSkips);
        counts.put("rendererLookups", rendererLookups);
        counts.put("rendererFromSlot", rendererFromSlot);
        return counts;
    }
}
