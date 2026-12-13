package com.thenathe.layeredclouds;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Measures of the fair-weather bodies' surfaces, for the tests and the probe: how tall the steps between neighbouring
 * columns are, how broad the flat treads of their tops are, and how their undersides lie.
 */
final class BodySurfaces {
    static final long SEED = LayeredField.skySeed(42L);
    /** A body's kind by its rank: the clumps, the middling bodies and the tall clouds. */
    enum Kind { CLUMP, MIDDLING, TALL }

    private BodySurfaces() {
    }

    /** The fair-weather bodies of a kind standing on 2,500 lattice cells in clear weather, as the field asks for them. */
    static List<LayeredBodies.Body> bodies(FairClouds fair, Kind kind) {
        FairAmounts amounts = FairAmounts.of(fair, 4);
        ClearPatches clear = ClearPatches.of(SEED, fair);
        LayeredBodies bodies = new LayeredBodies();
        LayeredWeather.Sample scratch = new LayeredWeather.Sample();
        List<LayeredBodies.Body> found = new ArrayList<>();
        for (int cell = 0; cell < 2_500; cell++) {
            int x = cell % 50 - 25;
            int z = cell / 50 - 25;
            long cellHash = LayeredNoise.hash(SEED, 0xFA14L, LayeredNoise.hash(x, z));
            double rank = LayeredNoise.unit(LayeredNoise.mix(cellHash + 0x9E3779B97F4A7C15L));
            Kind of = rank >= LayeredBodies.TALL_FROM ? Kind.TALL : rank < LayeredBodies.clumpsBelow(fair) ? Kind.CLUMP : Kind.MIDDLING;
            if (of != kind) {
                continue;
            }
            LayeredBodies.Body body = bodies.get(SEED, false, x, z, LayeredWeather.CLEAR, 4, 1, scratch, fair, amounts, clear,
                HorizonThinning.NONE);
            if (body != null) {
                found.add(body);
            }
        }
        return found;
    }

    /**
     * How many bodies there are and a checksum of what 1.7.0 keeps of 1.6.0's: each one's place, its box of columns, its
     * reach, which columns hold cloud (its footprint) and its highest step.
     */
    static String outlines(List<LayeredBodies.Body> bodies) {
        long sum = 0;
        for (LayeredBodies.Body body : bodies) {
            int[] tops = tops(body);
            long footprint = 0;
            int peak = 0;
            for (int column = 0; column < tops.length; column++) {
                footprint = footprint * 31 + (tops[column] > 0 ? column + 1 : 0);
                peak = Math.max(peak, tops[column]);
            }
            sum = sum * 31 + footprint * 17L + body.minX() * 7L + body.minZ() + body.width() * 3L + body.depth() * 5L
                + body.radiusBlocks() * 11L + peak * 13L;
        }
        return bodies.size() + " " + Long.toHexString(sum);
    }

    /** Each column's top (the step over its highest box), 0 where it holds no cloud. */
    static int[] tops(LayeredBodies.Body body) {
        int[] tops = new int[body.low().length];
        for (int column = 0; column < tops.length; column++) {
            tops[column] = StepBits.highest(body.low()[column], body.high()[column]) + 1;
        }
        return tops;
    }

    /** Each column's underside (its lowest box), -1 where it holds no cloud. */
    static int[] bottoms(LayeredBodies.Body body) {
        int[] bottoms = new int[body.low().length];
        for (int column = 0; column < bottoms.length; column++) {
            long low = body.low()[column];
            long high = body.high()[column];
            bottoms[column] = low != 0L ? Long.numberOfTrailingZeros(low) : high != 0L ? 64 + Long.numberOfTrailingZeros(high) : -1;
        }
        return bottoms;
    }

    /** What the surfaces of a set of bodies come to. */
    record Reading(int bodies, double meanRiser, double risersOverTwo, double risersOverFour, double meanTread, double meanBaseRange,
                   double meanBaseSpread, double atLowest, int mostBaseRange, double floorShare, long columns, long cloudBoxes) {
        @Override
        public String toString() {
            return String.format(Locale.ROOT,
                "%d bodies: riser mean %.2f steps, over 2 steps %.3f, over 4 %.3f; tread %.1f columns; base range %.2f (most %d), "
                    + "spread %.2f steps, at its lowest %.3f, on the floor %.3f; %d columns, %d boxes",
                bodies, meanRiser, risersOverTwo, risersOverFour, meanTread, meanBaseRange, mostBaseRange, meanBaseSpread, atLowest,
                floorShare, columns, cloudBoxes);
        }
    }

    static Reading read(List<LayeredBodies.Body> bodies) {
        long pairs = 0;
        long riserSum = 0;
        long overTwo = 0;
        long overFour = 0;
        double treadSum = 0.0;
        long columns = 0;
        long boxes = 0;
        double rangeSum = 0.0;
        double spreadSum = 0.0;
        long atLowest = 0;
        long onFloor = 0;
        int mostRange = 0;
        for (LayeredBodies.Body body : bodies) {
            int width = body.width();
            int[] tops = tops(body);
            int[] bottoms = bottoms(body);
            int lowest = Integer.MAX_VALUE;
            int highestBase = 0;
            double baseSum = 0.0;
            double baseSquares = 0.0;
            int bodyColumns = 0;
            for (int column = 0; column < tops.length; column++) {
                if (tops[column] == 0) {
                    continue;
                }
                bodyColumns++;
                boxes += Long.bitCount(body.low()[column]) + Long.bitCount(body.high()[column]);
                lowest = Math.min(lowest, bottoms[column]);
                highestBase = Math.max(highestBase, bottoms[column]);
                baseSum += bottoms[column];
                baseSquares += (double) bottoms[column] * bottoms[column];
                onFloor += bottoms[column] == 0 ? 1 : 0;
                int x = column % width;
                if (x + 1 < width && tops[column + 1] != 0) {
                    int riser = Math.abs(tops[column] - tops[column + 1]);
                    pairs++;
                    riserSum += riser;
                    overTwo += riser > 2 ? 1 : 0;
                    overFour += riser > 4 ? 1 : 0;
                }
                if (column + width < tops.length && tops[column + width] != 0) {
                    int riser = Math.abs(tops[column] - tops[column + width]);
                    pairs++;
                    riserSum += riser;
                    overTwo += riser > 2 ? 1 : 0;
                    overFour += riser > 4 ? 1 : 0;
                }
            }
            for (int column = 0; column < tops.length; column++) {
                if (tops[column] != 0 && bottoms[column] == lowest) {
                    atLowest++;
                }
            }
            columns += bodyColumns;
            treadSum += treadColumns(tops, width, body.depth());
            double mean = baseSum / bodyColumns;
            rangeSum += highestBase - lowest;
            mostRange = Math.max(mostRange, highestBase - lowest);
            spreadSum += Math.sqrt(Math.max(0.0, baseSquares / bodyColumns - mean * mean));
        }
        int count = bodies.size();
        return new Reading(count, riserSum / (double) pairs, overTwo / (double) pairs, overFour / (double) pairs, treadSum / columns,
            rangeSum / count, spreadSum / count, atLowest / (double) columns, mostRange, onFloor / (double) columns, columns, boxes);
    }

    /**
     * How many of the cloud columns of an area stand in a piece of underside smaller than {@code least} columns: the
     * columns of one underside height joined by their sides. {@code undersides} holds -1 where there is no cloud.
     */
    static int inSmallPieces(int[] undersides, int width, int depth, int least) {
        boolean[] seen = new boolean[undersides.length];
        int found = 0;
        for (int start = 0; start < undersides.length; start++) {
            if (undersides[start] < 0 || seen[start]) {
                continue;
            }
            ArrayDeque<Integer> open = new ArrayDeque<>();
            open.add(start);
            seen[start] = true;
            int size = 0;
            while (!open.isEmpty()) {
                int index = open.poll();
                size++;
                int x = index % width;
                int z = index / width;
                int[] beside = {x > 0 ? index - 1 : -1, x < width - 1 ? index + 1 : -1, z > 0 ? index - width : -1,
                    z < depth - 1 ? index + width : -1};
                for (int next : beside) {
                    if (next >= 0 && !seen[next] && undersides[next] == undersides[start]) {
                        seen[next] = true;
                        open.add(next);
                    }
                }
            }
            if (size < least) {
                found += size;
            }
        }
        return found;
    }

    /** The sum over a body's columns of the size of the flat tread (columns of one top joined by sides) each stands in. */
    private static double treadColumns(int[] tops, int width, int depth) {
        boolean[] seen = new boolean[tops.length];
        double sum = 0.0;
        for (int start = 0; start < tops.length; start++) {
            if (tops[start] == 0 || seen[start]) {
                continue;
            }
            ArrayDeque<Integer> open = new ArrayDeque<>();
            open.add(start);
            seen[start] = true;
            int size = 0;
            while (!open.isEmpty()) {
                int index = open.poll();
                size++;
                int x = index % width;
                int z = index / width;
                int[] beside = {x > 0 ? index - 1 : -1, x < width - 1 ? index + 1 : -1, z > 0 ? index - width : -1,
                    z < depth - 1 ? index + width : -1};
                for (int next : beside) {
                    if (next >= 0 && !seen[next] && tops[next] == tops[start]) {
                        seen[next] = true;
                        open.add(next);
                    }
                }
            }
            sum += (double) size * size;
        }
        return sum;
    }
}
