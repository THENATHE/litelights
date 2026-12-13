package com.thenathe.litelights.render.feature.farterrain.land;

/**
 * Sodium's height limit lifted under far land, if it can be (owner, 2026-12-13: "can we make a
 * mixin that calmly disables itself without crashing if it no longer works?"). Sodium draws no
 * section more than the render distance above or below the camera (its search's cylinder test),
 * with Use Spherical Render Fog none outside a sphere (its draw list's distance test), and none
 * below the floor of the tree it keeps the drawn sections in, one section more than the render
 * distance under the camera. Three optional mixins (mixin.farterrainsodium) take the height out
 * of both tests and move the tree's floor down while far land is drawn, so the land under a high
 * camera is Sodium's own chunks, inside the render distance's circle as before.
 *
 * <p>Everything here fails soft. The mixins go in only if Sodium's classes have the methods they
 * were written for ({@link #hooked}, from the config plugin, which also checks the methods really
 * call them afterwards); they change nothing unless the lift is {@link #requested}; a value that
 * isn't what they should get ({@link #doubt}) turns the lift off for the rest of the game.
 * The seam believes the lift only once all three have run with it ({@link #liftedInSodium}), so
 * far land steps aside under a high camera only where Sodium really draws. No Minecraft classes:
 * the config plugin loads this before the game.
 */
public final class SodiumHeightHook {
    /** The height of Sodium's section tree, in sections. */
    private static final int TREE_SECTIONS = 64;
    /** Why the lift isn't there; null while it is, or might yet be. */
    private static volatile String unavailable = "Sodium isn't installed";
    private static volatile boolean searchHooked;
    private static volatile boolean listHooked;
    private static volatile boolean treeHooked;
    private static volatile boolean requested;
    /** Counts each time the lift is asked for anew; a test that has run with it notes the count it saw. */
    private static volatile int generation;
    private static volatile int searchSaw = -1;
    private static volatile int listSaw = -1;
    private static volatile int treeSaw = -1;
    /** The world's lowest section, for the tree's floor; set with each request. */
    private static volatile int minSectionY;

    private SodiumHeightHook() {
    }

    // --- From the config plugin, before the game ---

    /** The plugin's verdict before applying: null when both mixins may go in, otherwise why not. */
    public static void checked(String whyNot) {
        unavailable = whyNot;
    }

    /** The search's cylinder test calls the mixin's code. */
    public static void searchHooked() {
        searchHooked = true;
    }

    /** The draw list's distance test calls the mixin's code. */
    public static void listHooked() {
        listHooked = true;
    }

    /** The tree's constructor calls the mixin's code. */
    public static void treeHooked() {
        treeHooked = true;
    }

    // --- Render thread ---

    /** Whether all three mixins are in, and nothing has given cause for doubt. */
    public static boolean hooked() {
        return unavailable == null && searchHooked && listHooked && treeHooked;
    }

    /** Why the lift isn't available (for the log), or null when it is. */
    public static String whyUnavailable() {
        if (unavailable != null) {
            return unavailable;
        }
        if (!searchHooked) {
            return "the mixin couldn't attach to Sodium's search distance test";
        }
        if (!listHooked) {
            return "the mixin couldn't attach to Sodium's draw list distance test";
        }
        if (!treeHooked) {
            return "the mixin couldn't attach to Sodium's section tree";
        }
        return null;
    }

    /**
     * Asks for the lift (far land drawn) or lets it go, with the world's lowest section; nothing
     * happens unless all three mixins are in.
     */
    public static void request(boolean lift, int lowestSection) {
        minSectionY = lowestSection;
        boolean wanted = lift && hooked();
        if (wanted == requested) {
            return;
        }
        if (wanted) {
            generation++;
        }
        requested = wanted;
    }

    /**
     * Whether Sodium has culled with the lift since it was last asked for: all three mixins have
     * run with it. Until then the seam keeps Sodium's height limit, so far land stays where Sodium
     * doesn't draw yet.
     */
    public static boolean liftedInSodium() {
        int now = generation;
        return requested && searchSaw == now && listSaw == now && treeSaw == now;
    }

    // --- Sodium's culling threads, through the mixins ---

    /**
     * The search's cylinder test, given the height between the camera and a section's box (never
     * negative): none while the lift is on, so the search reaches every section in the circle.
     */
    public static float searchHeight(float height) {
        if (!requested) {
            return height;
        }
        if (!(height >= 0.0f && height < 1.0e7f)) {
            doubt("Sodium's search gave a height of " + height);
            return height;
        }
        int now = generation;
        if (searchSaw != now) {
            searchSaw = now;
        }
        return 0.0f;
    }

    /**
     * The draw list's test, given the height from the camera to a section's box (either sign):
     * none while the lift is on, so the list takes every section in the circle, sphere or cylinder.
     */
    public static float listHeight(float height) {
        if (!requested) {
            return height;
        }
        if (!(Math.abs(height) < 1.0e7f)) {
            doubt("Sodium's draw list gave a height of " + height);
            return height;
        }
        int now = generation;
        if (listSaw != now) {
            listSaw = now;
        }
        return 0.0f;
    }

    /**
     * The floor of a new section tree, Sodium's being the camera's section less the render
     * distance in sections and one more: as low as the world's bottom while the lift is on, as
     * long as the tree's 64 sections still reach twice that far above the camera.
     */
    public static int treeFloor(int floor, float buildDistance) {
        if (!requested) {
            return floor;
        }
        if (!(buildDistance > 0.0f && buildDistance < 100_000.0f) || Math.abs(floor) > 1_000_000) {
            doubt("Sodium's section tree was made for a distance of " + buildDistance + " from section " + floor);
            return floor;
        }
        int now = generation;
        if (treeSaw != now) {
            treeSaw = now;
        }
        return lowerFloor(floor, buildDistance, minSectionY);
    }

    static int lowerFloor(int floor, float buildDistance, int lowestSection) {
        int radius = (int) Math.ceil(buildDistance / 16.0f) + 1;
        int cameraSection = floor + radius;
        int lowestKeepingTheTop = cameraSection + 2 * radius - (TREE_SECTIONS - 1);
        return Math.min(floor, Math.max(lowestSection, lowestKeepingTheTop));
    }

    /** Something isn't as the mixins expect: the lift goes off for the rest of the game. */
    static void doubt(String reason) {
        unavailable = "it stopped: " + reason;
        requested = false;
    }

    /** For unit tests: everything back as at start-up, with both mixins in. */
    static void resetForTest() {
        unavailable = null;
        searchHooked = true;
        listHooked = true;
        treeHooked = true;
        requested = false;
        generation = 0;
        searchSaw = -1;
        listSaw = -1;
        treeSaw = -1;
        minSectionY = -4;
    }
}
