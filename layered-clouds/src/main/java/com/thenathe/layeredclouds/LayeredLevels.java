package com.thenathe.layeredclouds;

import java.util.List;

/**
 * The Layered clouds' levels: four slabs of sky, each a grid of boxes in vanilla's Fancy style
 * with its own cell size, and how a tall cloud reaches up through them.
 *
 * <p>Every level is drawn on a grid of its own. The lowest grid is also where the tall clouds and
 * storm decks live: it reaches from the floor up through every level, so a cloud that grows from
 * the low level into the ones above is one body on one grid, and the levels above only add their
 * own thin flat clouds. All heights are in blocks over the floor (the dimension's cloud height,
 * 192 in the overworld) and every height is a whole number of {@link #STEP}s.
 */
public final class LayeredLevels {
    /** The height of one step of a box, in blocks, on every grid. */
    public static final int STEP = 4;
    public static final int MOST_LEVELS = 4;

    /**
     * One level's grid.
     *
     * @param cell        the width of a box, in blocks
     * @param bottom      the grid's lowest step, in blocks over the floor
     * @param steps       how many steps tall the grid is
     * @param feature     the size of its flat clouds' noise, in blocks
     * @param stretch     how much longer its flat clouds are along their heading than across it
     * @param cover       the share of its sky its flat clouds cover in fair weather, on average
     * @param flatSteps   how many steps thick its flat clouds are at most
     * @param inRain      how its flat clouds' cover changes as the overcast closes in (1 none; more thickens, less thins)
     */
    public record Grid(int index, int cell, int bottom, int steps, double feature, double stretch, double cover, int flatSteps,
                       double inRain) {
        public int topBlocks() {
            return bottom + steps * STEP;
        }
    }

    /**
     * The low level (boxes of 8, finer than vanilla's 12) holds the heaped clumps, the tall clouds
     * and the storm decks; the middle level broad patches of vanilla's own size; the high level
     * small boxes in rows; the top level the finest speckle, one step thick. The middle level is four steps tall since
     * 1.5.0 (two before), room for its flat clouds to ride the height wave.
     */
    public static final List<Grid> GRIDS = List.of(
        new Grid(0, 8, 0, 128, 120.0, 1.0, 0.11, 2, 0.4),
        new Grid(1, 12, 96, 4, 280.0, 1.6, 0.20, 2, 1.6),
        new Grid(2, 6, 200, 2, 96.0, 2.4, 0.16, 2, 0.5),
        new Grid(3, 4, 320, 1, 60.0, 1.8, 0.12, 1, 0.4)
    );

    /** The low level's own flat clouds stay within this many steps of the floor; tall clouds go higher. */
    public static final int LOW_LEVEL_STEPS = 12;

    /**
     * How high a tall cloud may reach with this many levels shown, in steps over the floor: past
     * the top of the highest level shown, so a storm tower stands out over it.
     */
    private static final int[] TOP_STEPS = {12, 30, 56, 86};

    private LayeredLevels() {
    }

    public static Grid grid(int index) {
        return GRIDS.get(index);
    }

    /** How high a tall cloud may reach with {@code levels} levels shown, in steps over the floor. */
    public static int topSteps(int levels) {
        return TOP_STEPS[Math.clamp(levels, 1, MOST_LEVELS) - 1];
    }

    /**
     * How high a storm's bodies may reach, in steps over the floor: well over the fair-weather
     * clouds' top, so a storm stands out over the sky from afar (with four levels, 496 blocks over
     * the floor), within the low grid.
     */
    public static int stormTopSteps(int levels) {
        return Math.min(topSteps(levels) * 145 / 100, GRIDS.get(0).steps() - 4);
    }

    /** Whether a grid is drawn with this many levels shown (the low grid always is). */
    public static boolean shown(int grid, int levels) {
        return grid < Math.clamp(levels, 1, MOST_LEVELS);
    }

    /** The highest any cloud reaches, in blocks over the floor, for the far plane. */
    public static int tallestBlocks() {
        return GRIDS.get(0).topBlocks();
    }
}
