package com.thenathe.layeredclouds;

/**
 * Since 1.7.0, the surface of a rounded fair-weather body, drawn in the same boxes as every other cloud: a box's width
 * across and a step or two up at a time, where 1.6.0's mounds left broad flat terraces and walls many steps tall at
 * their rims, which up close read as a coarser model than the flat clouds beside them. And its underside, which was the
 * floor right out to the outline, now has relief.
 *
 * <p>It works on the body as laid out by its mounds, where every column stands on the floor ({@code [0, top)}), and
 * changes only how the columns are built, not which hold cloud or how high the body stands:
 * <ol>
 *   <li><b>Billows</b>: a fine noise a few boxes across lifts or lowers each column's top a step, so a broad crown breaks
 *   into small rounded heads rather than one terrace. Thin columns near the outline take less of it.</li>
 *   <li><b>Small steps</b>: a column stands at most {@link #MOST_RISER_STEPS} over a neighbour, or over open sky at the
 *   outline, as far as lowering it by {@link #MOST_LOWERED_STEPS} allows, so the skirt of wall round a tall cloud's rim
 *   and the foot of each wall turn into stairs of boxes, while the steep, bulging sides above stay as they were.</li>
 *   <li><b>The underside</b> (the tall clouds fully, the middling bodies {@link #MIDDLING_RELIEF} as much, the clumps
 *   not at all): level and lowest under the thick middle, rising a step at a time toward the rim where the cloud thins,
 *   raggedly, with broad, shallow hollows here and there away from the thickest part. Each column keeps about half its
 *   height as cloud ({@link #thinnest}) and overlaps each neighbour, so the body stays one piece and nothing opens
 *   through a thick part; and a single box cut up into the underside or hanging under it is evened out.</li>
 * </ol>
 */
final class RoundedSurface {
    /** The most a column of a rounded body stands over a side neighbour, or over open sky, in steps, where it may. */
    static final int MOST_RISER_STEPS = 2;
    /**
     * The most the small steps lower any column, in steps: past it a wall stays a wall, so a tall cloud keeps its bulging
     * sides and its height, and only the foot of a wall and the rim round the body turn into stairs.
     */
    static final int MOST_LOWERED_STEPS = 2;
    /** The billows' size, in boxes, and how far they lift or lower a top, in steps either way. */
    private static final double BILLOW_CELLS = 2.5;
    private static final double BILLOW_STEPS = 1.4;
    /** A column this many steps tall or more takes the billows in full; thinner ones less. */
    private static final double FULL_BILLOW_STEPS = 4.0;

    /** How far a tall cloud's underside rises toward its rim, in steps. */
    static final double RIM_LIFT_STEPS = 3.0;
    /** How far in from the outline the rise reaches, as a share of the body's radius, and at least this many boxes. */
    private static final double RIM_SHARE = 0.4;
    private static final double LEAST_RIM_CELLS = 3.0;
    /** How raggedly the rise climbs, in steps up or down, and the size of that noise in boxes. */
    private static final double RIM_RAGGED_STEPS = 1.2;
    private static final double RIM_RAGGED_CELLS = 3.0;
    /** The broad hollows in a tall cloud's underside: how deep at most in steps, and their size as a share of the radius. */
    static final double HOLLOW_STEPS = 2.0;
    private static final double HOLLOW_SHARE = 0.3;
    private static final double LEAST_HOLLOW_CELLS = 5.0;
    /** The share of the hollows' noise under which the underside lies level: they lift over the rest. */
    private static final double HOLLOW_FROM = 0.55;
    /**
     * No underside lies higher than this, in steps over the floor, so the field can tell a fair-weather body's lifted
     * underside from a storm's anvil.
     */
    static final int HIGHEST_UNDERSIDE = 8;
    /**
     * How much of a tall cloud's underside relief a middling body has: a lighter version, a step or so toward its rim.
     * 0 leaves the middling bodies' undersides flat, as before 1.7.0.
     */
    static final double MIDDLING_RELIEF = 0.4;

    private static final int CELL = LayeredLevels.grid(0).cell();
    private static final int OPEN = 0;

    private RoundedSurface() {
    }

    /**
     * Shapes a rounded body's columns in place: billows, small steps and, by {@code relief}, its underside.
     *
     * @param relief how much underside relief: 1 for a tall cloud, {@link #MIDDLING_RELIEF} for a middling body, 0 none
     * @param radius the body's radius, in blocks
     * @param seed   the body's own, so each body's noise is its own
     */
    static void shape(long[] low, long[] high, int width, int depth, int minX, int minZ, double relief, double radius, long seed) {
        int[] tops = new int[low.length];
        int peak = 0;
        for (int index = 0; index < tops.length; index++) {
            tops[index] = (low[index] | high[index]) == 0L ? OPEN : StepBits.highest(low[index], high[index]) + 1;
            peak = Math.max(peak, tops[index]);
        }
        if (peak == 0) {
            return;
        }
        int[] billowed = billow(tops, width, minX, minZ, peak, LayeredNoise.hash(seed, 0xB111));
        int[] stepped = smallSteps(billowed, width, depth, peak);
        int[] bottoms = relief > 0.0 ? undersides(stepped, width, depth, minX, minZ, relief, radius, seed) : new int[tops.length];
        for (int index = 0; index < tops.length; index++) {
            if (stepped[index] == OPEN) {
                continue;
            }
            low[index] = StepBits.lowRange(bottoms[index], stepped[index]);
            high[index] = StepBits.highRange(bottoms[index], stepped[index]);
        }
    }

    /** The tops with the billows' step up or down, never past the body's height, which some column still reaches. */
    private static int[] billow(int[] tops, int width, int minX, int minZ, int peak, long seed) {
        int[] billowed = new int[tops.length];
        int highest = 0;
        for (int index = 0; index < tops.length; index++) {
            if (tops[index] == OPEN) {
                continue;
            }
            double x = (minX + index % width + 0.5) / BILLOW_CELLS;
            double z = (minZ + index / width + 0.5) / BILLOW_CELLS;
            double weight = Math.min(1.0, (tops[index] - 1) / (FULL_BILLOW_STEPS - 1.0));
            double billow = (LayeredNoise.evenFractal(seed, x, z, 2) * 2.0 - 1.0) * BILLOW_STEPS * weight;
            billowed[index] = Math.clamp(tops[index] + Math.round(billow), 1, peak);
            highest = Math.max(highest, billowed[index]);
        }
        if (highest < peak) {
            for (int index = 0; index < tops.length; index++) {
                if (tops[index] == peak) {
                    billowed[index] = peak;
                }
            }
        }
        return billowed;
    }

    /**
     * The tops with no column more than {@link #MOST_RISER_STEPS} over a neighbour or the open sky round the body, but none
     * lowered by more than {@link #MOST_LOWERED_STEPS}, and the body's height kept.
     */
    private static int[] smallSteps(int[] tops, int width, int depth, int peak) {
        int[] stepped = withinSteps(tops, width, depth, MOST_RISER_STEPS);
        int highest = 0;
        for (int index = 0; index < stepped.length; index++) {
            if (stepped[index] != OPEN) {
                stepped[index] = Math.max(stepped[index], tops[index] - MOST_LOWERED_STEPS);
                highest = Math.max(highest, stepped[index]);
            }
        }
        if (highest < peak) {
            for (int index = 0; index < stepped.length; index++) {
                if (tops[index] == peak) {
                    stepped[index] = peak;
                }
            }
        }
        return stepped;
    }

    /**
     * Each top lowered to at most {@code most} steps a box over the lowest way in from the open sky: two sweeps, forward
     * and back, carry the limit along every path between columns, as a distance over the grid is worked out.
     */
    private static int[] withinSteps(int[] tops, int width, int depth, int most) {
        int[] stepped = tops.clone();
        for (int index = 0; index < stepped.length; index++) {
            if (stepped[index] == OPEN) {
                continue;
            }
            int x = index % width;
            int z = index / width;
            int west = x > 0 ? stepped[index - 1] : OPEN;
            int north = z > 0 ? stepped[index - width] : OPEN;
            stepped[index] = Math.min(stepped[index], Math.min(west, north) + most);
        }
        for (int index = stepped.length - 1; index >= 0; index--) {
            if (stepped[index] == OPEN) {
                continue;
            }
            int x = index % width;
            int z = index / width;
            int east = x < width - 1 ? stepped[index + 1] : OPEN;
            int south = z < depth - 1 ? stepped[index + width] : OPEN;
            stepped[index] = Math.min(stepped[index], Math.min(east, south) + most);
        }
        return stepped;
    }

    /** Each column's underside step, 0 on the floor. */
    private static int[] undersides(int[] tops, int width, int depth, int minX, int minZ, double relief, double radius, long seed) {
        int[] inward = boxesIn(tops, width, depth);
        double radiusCells = radius / CELL;
        double rimCells = Math.max(LEAST_RIM_CELLS, radiusCells * RIM_SHARE);
        double hollowCells = Math.max(LEAST_HOLLOW_CELLS, radiusCells * HOLLOW_SHARE);
        long raggedSeed = LayeredNoise.hash(seed, 0x2A66);
        long hollowSeed = LayeredNoise.hash(seed, 0x4011);
        int peak = 0;
        for (int top : tops) {
            peak = Math.max(peak, top);
        }
        int[] bottoms = new int[tops.length];
        for (int index = 0; index < tops.length; index++) {
            if (tops[index] == OPEN) {
                continue;
            }
            double cellX = minX + index % width + 0.5;
            double cellZ = minZ + index / width + 0.5;
            // Toward the rim: up to RIM_LIFT_STEPS at the outline, nothing from rimCells in, climbing raggedly.
            double rim = Math.clamp(1.0 - (inward[index] - 1) / rimCells, 0.0, 1.0);
            double ragged = (LayeredNoise.evenFractal(raggedSeed, cellX / RIM_RAGGED_CELLS, cellZ / RIM_RAGGED_CELLS, 2) - 0.5) * 2.0
                * RIM_RAGGED_STEPS;
            double lift = rim > 0.0 ? RIM_LIFT_STEPS * rim + ragged * Math.min(1.0, rim * 2.0) : 0.0;
            // The hollows fade out under the thickest part, which stays level and lowest.
            double thinner = Math.clamp((1.0 - tops[index] / (double) peak) * 2.0, 0.0, 1.0);
            double hollow = Math.clamp((LayeredNoise.evenFractal(hollowSeed, cellX / hollowCells, cellZ / hollowCells, 2) - HOLLOW_FROM)
                / (1.0 - HOLLOW_FROM), 0.0, 1.0) * HOLLOW_STEPS * thinner;
            bottoms[index] = Math.clamp(Math.round((Math.max(lift, 0.0) + hollow) * relief), 0, HIGHEST_UNDERSIDE);
        }
        do {
            holdTogether(bottoms, tops, width, depth);
        } while (evenLoneColumns(bottoms, tops, width, depth));
        return bottoms;
    }

    /** How many boxes in from the open sky each column is, the fewest moves between side neighbours: 1 on the outline. */
    private static int[] boxesIn(int[] tops, int width, int depth) {
        int far = width + depth;
        int[] inward = new int[tops.length];
        for (int index = 0; index < tops.length; index++) {
            if (tops[index] == OPEN) {
                continue;
            }
            int x = index % width;
            int z = index / width;
            int west = x > 0 ? inward[index - 1] : 0;
            int north = z > 0 ? inward[index - width] : 0;
            inward[index] = Math.min(far, Math.min(west, north) + 1);
        }
        for (int index = tops.length - 1; index >= 0; index--) {
            if (tops[index] == OPEN) {
                continue;
            }
            int x = index % width;
            int z = index / width;
            int east = x < width - 1 ? inward[index + 1] : 0;
            int south = z < depth - 1 ? inward[index + width] : 0;
            inward[index] = Math.min(inward[index], Math.min(east, south) + 1);
        }
        return inward;
    }

    /**
     * The fewest boxes a column of this height keeps however high its underside lifts: half its height less one, and one
     * at least, so a thin rim may thin to a step, as a flat cloud's does, and a thick part stays thick.
     */
    static int thinnest(int top) {
        return Math.max(1, (top + 1) / 2 - 1);
    }

    /**
     * Lowers undersides until every column keeps {@link #thinnest} of its height, lies under the top of each side
     * neighbour (so the two share a face and the body stays one piece) and at most a step over the underside of each, so
     * the underside climbs in single steps. Only ever lowers, so it settles.
     */
    private static void holdTogether(int[] bottoms, int[] tops, int width, int depth) {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int index = 0; index < bottoms.length; index++) {
                if (tops[index] == OPEN) {
                    continue;
                }
                int most = Math.min(bottoms[index], tops[index] - thinnest(tops[index]));
                int x = index % width;
                int z = index / width;
                for (int next : beside(index, x, z, width, depth)) {
                    if (next >= 0 && tops[next] != OPEN) {
                        most = Math.min(most, Math.min(tops[next] - 1, bottoms[next] + 1));
                    }
                }
                if (most < bottoms[index]) {
                    bottoms[index] = Math.max(0, most);
                    changed = true;
                }
            }
        }
    }

    /**
     * Evens out a column with three or four side neighbours whose underside lies over every one's (a single box cut up
     * into the underside: it comes down to the highest of theirs) or under every one's (a single box hanging under it: its
     * neighbours come down to it). Only ever lowers, so with {@link #holdTogether} it settles.
     *
     * @return whether anything changed
     */
    private static boolean evenLoneColumns(int[] bottoms, int[] tops, int width, int depth) {
        boolean changed = false;
        for (int index = 0; index < bottoms.length; index++) {
            if (tops[index] == OPEN) {
                continue;
            }
            int x = index % width;
            int z = index / width;
            int[] neighbours = beside(index, x, z, width, depth);
            int count = 0;
            int lowest = Integer.MAX_VALUE;
            int highest = Integer.MIN_VALUE;
            for (int next : neighbours) {
                if (next >= 0 && tops[next] != OPEN) {
                    count++;
                    lowest = Math.min(lowest, bottoms[next]);
                    highest = Math.max(highest, bottoms[next]);
                }
            }
            if (count < 3) {
                continue;
            }
            if (bottoms[index] > highest) {
                bottoms[index] = highest;
                changed = true;
            } else if (bottoms[index] < lowest) {
                for (int next : neighbours) {
                    if (next >= 0 && tops[next] != OPEN) {
                        bottoms[next] = bottoms[index];
                    }
                }
                changed = true;
            }
        }
        return changed;
    }

    private static int[] beside(int index, int x, int z, int width, int depth) {
        return new int[] {x > 0 ? index - 1 : -1, x < width - 1 ? index + 1 : -1, z > 0 ? index - width : -1,
            z < depth - 1 ? index + width : -1};
    }
}
