package com.thenathe.layeredclouds;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.jspecify.annotations.Nullable;

/**
 * The cloud settings two mods share when both are installed: which kind of cloud is drawn, how many levels the
 * Layered clouds show, since 1.1.0 their fair-weather clouds' density and sizes ({@link FairClouds}) and, since 1.4.0, how
 * far their full detail reaches ({@link Holder#detail}). Each mod that can draw clouds registers a {@link Holder} for its own saved settings as it
 * starts; the one with the highest priority draws the clouds and is where the settings live, and the other mod's
 * settings screen shows and changes them through it ({@link #owner}). A change on either screen calls
 * {@link #changed}, and every listener hears of it at once.
 *
 * <p>Each mod keeps its own saved values: a mod that isn't the owner never writes the owner's choice into its own
 * file, so when the owner is removed later, the other mod's own choice is what it was.
 *
 * @since 1.0.0
 */
public final class SharedCloudSettings {
    /** Off: no clouds. */
    public static final String OFF = "off";
    /** Vanilla's look, flat (one face). */
    public static final String FLAT = "flat";
    /** Vanilla's look, as boxes: with Almanac's regional weather, grouped where the weather is. */
    public static final String FANCY = "fancy";
    /** Levels of boxes with tall clouds reaching up through them. */
    public static final String LAYERED = "layered";
    /** Soft volumetric clouds. */
    public static final String VOLUMETRIC = "volumetric";

    /** One mod's cloud settings. Called on the client thread. */
    public interface Holder {
        /** The mod's id, for a screen's "these are X's settings". */
        String owner();

        /** The kinds this mod can draw, in the order its screen shows them (ids above, or its own). */
        List<String> kinds();

        String kind();

        void setKind(String kind);

        /** How many levels the Layered clouds show, 1 to {@link LayeredLevels#MOST_LEVELS}. */
        int levels();

        void setLevels(int levels);

        /**
         * The Layered clouds' fair-weather settings, or null from a mod built before 1.1.0, whose clouds have none:
         * a screen then leaves their rows out.
         *
         * @since 1.1.0
         */
        default @Nullable FairClouds fairClouds() {
            return null;
        }

        /**
         * Changes the fair-weather settings; a mod built before 1.1.0 has none to change.
         *
         * @since 1.1.0
         */
        default void setFairClouds(FairClouds fairClouds) {
        }

        /**
         * Whether this mod keeps a detail setting: a mod built before 1.4.0 has none, and a screen then leaves the row
         * out.
         *
         * @since 1.4.0
         */
        default boolean keepsDetail() {
            return false;
        }

        /**
         * How far the Layered clouds' full-size boxes reach before they widen with the distance, as a percentage
         * ({@link LayeredChunks#LEAST_DETAIL} to {@link LayeredChunks#MOST_DETAIL}, {@link LayeredChunks#DEFAULT_DETAIL} what earlier versions drew).
         *
         * @since 1.4.0
         */
        default int detail() {
            return LayeredChunks.DEFAULT_DETAIL;
        }

        /** @since 1.4.0 */
        default void setDetail(int detail) {
        }
    }

    private record Registered(Holder holder, int priority) {
    }

    private static final List<Registered> HOLDERS = new CopyOnWriteArrayList<>();
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    private SharedCloudSettings() {
    }

    /** A mod's settings, as it starts; the highest priority owns the clouds (LiteLights 100, Almanac 0). */
    public static void register(Holder holder, int priority) {
        HOLDERS.add(new Registered(holder, priority));
        changed();
    }

    /** The settings that decide the clouds now: the highest priority registered, or null with none. */
    public static @Nullable Holder owner() {
        Registered best = null;
        for (Registered registered : HOLDERS) {
            if (best == null || registered.priority() > best.priority()) {
                best = registered;
            }
        }
        return best == null ? null : best.holder();
    }

    /** Whether a mod's own holder is the owner, so that mod draws the clouds. */
    public static boolean owns(String owner) {
        Holder current = owner();
        return current != null && current.owner().equals(owner);
    }

    /** Every holder registered, highest priority first. */
    public static List<Holder> holders() {
        List<Registered> sorted = new ArrayList<>(HOLDERS);
        sorted.sort((first, second) -> Integer.compare(second.priority(), first.priority()));
        return sorted.stream().map(Registered::holder).toList();
    }

    /** Hears of every change, on either mod's screen. */
    public static void addListener(Runnable listener) {
        LISTENERS.add(listener);
    }

    /** A holder's settings changed: tells every listener. */
    public static void changed() {
        for (Runnable listener : LISTENERS) {
            listener.run();
        }
    }

    /** For tests: forget every holder and listener. */
    static void reset() {
        HOLDERS.clear();
        LISTENERS.clear();
    }
}
