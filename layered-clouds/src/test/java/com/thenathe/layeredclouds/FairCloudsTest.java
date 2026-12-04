package com.thenathe.layeredclouds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ForkJoinPool;
import org.junit.jupiter.api.Test;

/**
 * The fair-weather settings: the density and how it is shared between the levels, the sizes and the tall clouds,
 * that the cover stays what the density asks for whatever the sizes, that storms are left alone, and that a change
 * fades in rather than starting the sky afresh.
 */
class FairCloudsTest {
    private static final long SEED = LayeredField.skySeed(42L);

    @Test
    void theDensityIsSharedOutOverTheLevelsShown() {
        FairClouds shared = new FairClouds(100, true, 100, 0, 20);
        assertEquals(2.0, shared.levelShare(1));
        assertEquals(0.5, shared.levelShare(4));
        assertEquals(1.0, shared.levelShare(2));
        FairClouds own = shared.withShareDensity(false);
        assertEquals(2.0, own.levelShare(1));
        assertEquals(2.0, own.levelShare(4));
        // One level shown: sharing changes nothing, so it is the same sky.
        assertTrue(shared.sameSky(own, 1));
        assertFalse(shared.sameSky(own, 4));
        assertEquals(0.5, FairClouds.DEFAULTS.levelShare(4), "the defaults give each of four levels half its 1.0.0 cover");
    }

    @Test
    void settingsOutOfRangeAreBroughtIn() {
        FairClouds wild = new FairClouds(1_000, true, 5, -3, 400);
        assertEquals(FairClouds.MOST_DENSITY, wild.density());
        assertEquals(FairClouds.LEAST_LARGEST, wild.largest());
        assertEquals(0, wild.variation());
        assertEquals(FairClouds.MOST_TALL, wild.tall());
    }

    @Test
    void oneZerosSettingsChangeNothing() {
        for (int levels = 1; levels <= LayeredLevels.MOST_LEVELS; levels++) {
            assertEquals(new FairAmounts(1.0, 1.0, 1.0, 1.0), FairAmounts.of(FairClouds.AS_ONE_ZERO, levels));
        }
        // A request made the 1.0.0 way draws exactly what one with 1.0.0's settings does.
        LayeredBuild old = new LayeredBuilder(ForkJoinPool.commonPool()).build(new LayeredBuilder.Request(SEED, 3, LayeredWeather.CLEAR,
            10.0, 20.0, 1_200.0, 1, true, false));
        LayeredBuild same = new LayeredBuilder(ForkJoinPool.commonPool()).build(new LayeredBuilder.Request(SEED, 3, LayeredWeather.CLEAR,
            10.0, 20.0, 1_200.0, 1, true, false, FairClouds.AS_ONE_ZERO));
        assertTrue(Arrays.equals(Arrays.copyOf(old.faces(), old.faceCount() * 2), Arrays.copyOf(same.faces(), same.faceCount() * 2)));
    }

    @Test
    void theDensityScalesTheFlatClouds() {
        // The middle level has flat clouds only.
        double oneZero = cover(FairClouds.AS_ONE_ZERO, 4, 1);
        double half = cover(FairClouds.AS_ONE_ZERO.withDensity(25), 4, 1);
        double sharedDefaults = cover(FairClouds.DEFAULTS.withLargest(100).withVariation(0), 4, 1);
        assertEquals(0.5, half / oneZero, 0.08, oneZero + " then " + half);
        assertEquals(half, sharedDefaults, oneZero * 0.08, "a shared 100 % over four levels is half of 1.0.0's on each");
        double fewest = cover(FairClouds.AS_ONE_ZERO.withDensity(FairClouds.LEAST_DENSITY), 4, 1);
        double most = cover(FairClouds.AS_ONE_ZERO.withDensity(FairClouds.MOST_DENSITY), 4, 1);
        assertTrue(fewest < oneZero * 0.3 && most > oneZero * 2.5, fewest + " " + oneZero + " " + most);
    }

    @Test
    void theLowLevelsCoverStaysWhateverTheSizes() {
        double defaults = cover(FairClouds.DEFAULTS, 4, 0);
        List<FairClouds> others = List.of(FairClouds.DEFAULTS.withLargest(300).withVariation(100), FairClouds.DEFAULTS.withLargest(100)
            .withVariation(0), FairClouds.DEFAULTS.withTall(0), FairClouds.DEFAULTS.withTall(80));
        for (FairClouds other : others) {
            double cover = cover(other, 4, 0);
            assertEquals(1.0, cover / defaults, 0.3, other + ": " + cover + " against the defaults' " + defaults);
        }
        // Smaller than 1.0.0's, every lattice cell would need more than one body to keep the cover: it falls short.
        double smallest = cover(FairClouds.DEFAULTS.withLargest(FairClouds.LEAST_LARGEST), 4, 0);
        assertTrue(smallest > defaults * 0.6 && smallest < defaults, "the smallest sizes cover " + smallest);
        double oneZero = cover(FairClouds.AS_ONE_ZERO, 4, 0);
        assertEquals(0.5, defaults / oneZero, 0.15, "the defaults' low level against 1.0.0's");
    }

    @Test
    void theTallCloudsSettingShiftsCoverToTallClouds() {
        FairClouds few = FairClouds.DEFAULTS.withTall(10);
        FairClouds many = FairClouds.DEFAULTS.withTall(70);
        assertTrue(tallColumns(many) > tallColumns(few) * 3, tallColumns(few) + " then " + tallColumns(many));
        // 1.0.0's share of tall clouds is what the setting calls 20 %.
        double all = cover(FairClouds.AS_ONE_ZERO, 4, 0);
        double withoutTall = cover(new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1, FairClouds.AS_ONE_ZERO,
            new FairAmounts(1.0, 1.0, 1.0, 0.0)), 0);
        double measured = (all - withoutTall) / all;
        if (Boolean.getBoolean("layeredclouds.probe")) {
            System.out.printf("1.0.0's tall clouds: %.3f of the low level's cover%n", measured);
        }
        assertEquals(FairAmounts.ONE_ZERO_TALL_SHARE, measured, 0.05);
    }

    @Test
    void sizesVaryAndTheLargestGrowLargerAndTaller() {
        FairClouds even = FairClouds.DEFAULTS.withVariation(0).withLargest(100);
        FairClouds varied = FairClouds.DEFAULTS.withVariation(100).withLargest(300);
        int[] evenRadii = radii(even);
        int[] variedRadii = radii(varied);
        double evenSpread = evenRadii[evenRadii.length * 9 / 10] / (double) evenRadii[evenRadii.length / 10];
        double variedSpread = variedRadii[variedRadii.length * 9 / 10] / (double) variedRadii[variedRadii.length / 10];
        assertTrue(variedSpread > evenSpread * 1.5, "spread " + evenSpread + " then " + variedSpread);
        assertTrue(variedRadii[variedRadii.length - 1] > evenRadii[evenRadii.length - 1] * 2, "the largest grew");
        assertTrue(tallestTop(FairClouds.DEFAULTS) > tallestTop(FairClouds.AS_ONE_ZERO) + 6, "the largest stand taller");
    }

    @Test
    void oneThreesLargestCloudsAreLargerAndTallerAndTallCloudsALittleMoreCommon() {
        FairClouds before = FairClouds.DEFAULTS;
        FairClouds now = FairClouds.ONE_THREE_DEFAULTS.withClearPatches(0);
        int[] beforeRadii = radii(before);
        int[] nowRadii = radii(now);
        int top = beforeRadii.length * 99 / 100;
        assertTrue(nowRadii[top] > beforeRadii[top] * 1.15, "the largest " + beforeRadii[top] + " then " + nowRadii[top]);
        // The smaller ranks keep their sizes.
        assertEquals(beforeRadii[beforeRadii.length / 2], nowRadii[nowRadii.length / 2]);
        assertTrue(tallestTop(now) > tallestTop(before) + 6, "the largest stand taller");
        double share = FairAmounts.of(now, 4).tallBodies() / FairAmounts.of(before, 4).tallBodies();
        assertTrue(tallColumns(now) > tallColumns(before) * 1.05, tallColumns(before) + " then " + tallColumns(now));
        assertTrue(tallColumns(now) < tallColumns(before) * 1.6, "only a little more: " + tallColumns(before) + " then " + tallColumns(now)
            + ", tall bodies " + share + " as likely");
        // At 100 % nothing of 1.3.0 differs, so 1.0.0's sky is kept with either meaning.
        assertEquals(FairAmounts.of(FairClouds.AS_ONE_ZERO, 4), FairAmounts.of(FairClouds.AS_ONE_ZERO.withShapes(FairClouds.Shapes.ONE_THREE), 4));
    }

    @Test
    void theThinLevelsAboveAreTheSameWithEitherMeaning() {
        LayeredField before = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1, FairClouds.DEFAULTS);
        LayeredField now = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1,
            FairClouds.ONE_THREE_DEFAULTS.withClearPatches(0));
        for (int grid = 1; grid < LayeredLevels.MOST_LEVELS; grid++) {
            for (int shift = 0; shift <= LayeredChunks.WIDEST_SHIFT; shift += 2) {
                for (int chunk = 0; chunk < 9; chunk++) {
                    ChunkKey key = new ChunkKey(grid, shift, chunk % 3 - 1, chunk / 3 - 1);
                    ChunkVoxels beforeVoxels = new ChunkVoxels();
                    ChunkVoxels nowVoxels = new ChunkVoxels();
                    before.sample(key, beforeVoxels);
                    now.sample(key, nowVoxels);
                    assertTrue(beforeVoxels.sameAs(nowVoxels), "level " + (grid + 1) + ", chunk " + key);
                }
            }
        }
    }

    @Test
    void everyBodyStaysOnePieceWithinItsReach() {
        FairClouds largest = FairClouds.ONE_THREE_DEFAULTS.withLargest(FairClouds.MOST_LARGEST).withVariation(100);
        for (int i = 0; i < 160; i++) {
            LayeredBodies.Body body = LayeredBodies.make(LayeredNoise.hash(SEED, i), false, i * 300.0, 0.0, (i % 3) / 2.0f, 0.0f,
                1 + i % 4, largest);
            assertEquals(1, LayeredFieldTest.pieces(body), "body " + i + " falls apart");
            double middle = i * 300.0;
            int cell = LayeredLevels.grid(0).cell();
            assertTrue(body.minX() * cell >= middle - LayeredBodies.mostExtent(largest) - cell
                && (body.minX() + body.width()) * cell <= middle + LayeredBodies.mostExtent(largest) + cell, "body " + i + " reaches too far");
        }
    }

    @Test
    void stormsKeepTheirOwnClouds() {
        LayeredWeather storm = LayeredFieldTest.storm(0.0, 0.0, 1_200.0, true);
        int sparse = decked(storm, FairClouds.DEFAULTS.withDensity(FairClouds.LEAST_DENSITY));
        int full = decked(storm, FairClouds.DEFAULTS.withDensity(FairClouds.MOST_DENSITY));
        int cells = ChunkKey.CELLS * ChunkKey.CELLS;
        assertTrue(sparse > cells * 0.85 && Math.abs(sparse - full) < cells * 0.03, sparse + " and " + full);
        // Under vanilla's whole overcast, the middle level is what the weather makes of it at any density.
        LayeredWeather overcast = LayeredWeather.of(1.0f, 0.5f, List.of());
        double thin = cover(new LayeredField(SEED, 4, overcast, new LayeredBodies(), 1, FairClouds.DEFAULTS.withDensity(10)), 1);
        double thick = cover(new LayeredField(SEED, 4, overcast, new LayeredBodies(), 1, FairClouds.DEFAULTS.withDensity(200)), 1);
        assertEquals(thick, thin, 0.01);
    }

    @Test
    void aChangeOfSettingsFadesInRatherThanStartingAfresh() {
        LayeredBuilder builder = new LayeredBuilder(ForkJoinPool.commonPool());
        builder.build(new LayeredBuilder.Request(SEED, 4, LayeredWeather.CLEAR, 0.0, 0.0, 2_000.0, 1, true, false, FairClouds.DEFAULTS));
        LayeredBuild quiet = builder.build(new LayeredBuilder.Request(SEED, 4, LayeredWeather.CLEAR, 0.0, 0.0, 2_000.0, 2, false, false,
            FairClouds.DEFAULTS));
        assertFalse(quiet.changed());
        LayeredBuild thinner = builder.build(new LayeredBuilder.Request(SEED, 4, LayeredWeather.CLEAR, 0.0, 0.0, 2_000.0, 3, false, false,
            FairClouds.DEFAULTS.withDensity(40)));
        assertTrue(thinner.changed());
        int going = 0;
        int appearing = 0;
        for (int face = 0; face < thinner.faceCount(); face++) {
            int change = LayeredFaces.change(thinner.faces()[face * 2 + 1]);
            going += change == LayeredFaces.GOING ? 1 : 0;
            appearing += change == LayeredFaces.APPEARING ? 1 : 0;
        }
        assertTrue(going > 1_000, "fewer clouds fade out: " + going + " faces going, " + appearing + " appearing");
        // Sharing switched on or off with one level shown changes nothing.
        builder.build(new LayeredBuilder.Request(SEED, 1, LayeredWeather.CLEAR, 0.0, 0.0, 2_000.0, 4, true, false, FairClouds.DEFAULTS));
        LayeredBuild unshared = builder.build(new LayeredBuilder.Request(SEED, 1, LayeredWeather.CLEAR, 0.0, 0.0, 2_000.0, 5, false, false,
            FairClouds.DEFAULTS.withShareDensity(false)));
        assertFalse(unshared.changed());
    }

    @Test
    void aChangeOfLevelsFadesRatherThanStartingAfresh() {
        LayeredBuilder builder = new LayeredBuilder(ForkJoinPool.commonPool());
        builder.build(new LayeredBuilder.Request(SEED, 4, LayeredWeather.CLEAR, 0.0, 0.0, 2_000.0, 1, true, false,
            FairClouds.ONE_THREE_DEFAULTS));
        LayeredBuild two = builder.build(new LayeredBuilder.Request(SEED, 2, LayeredWeather.CLEAR, 0.0, 0.0, 2_000.0, 2, false, false,
            FairClouds.ONE_THREE_DEFAULTS));
        assertTrue(two.changed());
        int going = 0;
        int goingAbove = 0;
        for (int face = 0; face < two.faceCount(); face++) {
            int description = two.faces()[face * 2 + 1];
            if (LayeredFaces.change(description) == LayeredFaces.GOING) {
                going++;
                goingAbove += LayeredFaces.grid(description) >= 2 ? 1 : 0;
            }
        }
        // The two levels no longer shown fade out, rather than the sky being drawn again whole.
        assertTrue(goingAbove > 1_000 && going >= goingAbove, goingAbove + " faces of the high levels going");
    }

    /** The share of a level's columns with cloud, over 6 km of the low level (16-block boxes) or 3 to 6 km of the others. */
    private static double cover(FairClouds fair, int levels, int grid) {
        return cover(new LayeredField(SEED, levels, LayeredWeather.CLEAR, new LayeredBodies(), 1, fair), grid);
    }

    private static double cover(LayeredField field, int grid) {
        int shift = grid == 0 ? 1 : 0;
        int chunks = grid == 0 ? 12 : 10;
        int columns = 0;
        int clouded = 0;
        for (int chunk = 0; chunk < chunks * chunks; chunk++) {
            ChunkVoxels voxels = new ChunkVoxels();
            field.sample(new ChunkKey(grid, shift, chunk % chunks - chunks / 2, chunk / chunks - chunks / 2), voxels);
            for (int z = 0; z < ChunkKey.CELLS; z++) {
                for (int x = 0; x < ChunkKey.CELLS; x++) {
                    columns++;
                    clouded += voxels.anyIn(x, z) ? 1 : 0;
                }
            }
        }
        return clouded / (double) columns;
    }

    /** Low-level columns (16-block boxes over 6 km) whose cloud reaches over the low level's own flat clouds. */
    private static int tallColumns(FairClouds fair) {
        LayeredField field = new LayeredField(SEED, 4, LayeredWeather.CLEAR, new LayeredBodies(), 1, fair);
        int tall = 0;
        for (int chunk = 0; chunk < 144; chunk++) {
            ChunkVoxels voxels = new ChunkVoxels();
            field.sample(new ChunkKey(0, 1, chunk % 12 - 6, chunk / 12 - 6), voxels);
            for (int z = 0; z < ChunkKey.CELLS; z++) {
                for (int x = 0; x < ChunkKey.CELLS; x++) {
                    tall += voxels.highest(x, z) >= LayeredLevels.LOW_LEVEL_STEPS ? 1 : 0;
                }
            }
        }
        return tall;
    }

    /** The radii of 600 fair-weather bodies, smallest first. */
    private static int[] radii(FairClouds fair) {
        List<Integer> radii = new ArrayList<>();
        for (int i = 0; i < 600; i++) {
            radii.add(LayeredBodies.make(LayeredNoise.hash(SEED, i), false, 0.0, 0.0, 0.0f, 0.0f, 4, fair).radiusBlocks());
        }
        return radii.stream().mapToInt(Integer::intValue).sorted().toArray();
    }

    /** The highest step any of 600 fair-weather bodies reaches, four levels shown. */
    private static int tallestTop(FairClouds fair) {
        int tallest = 0;
        for (int i = 0; i < 600; i++) {
            LayeredBodies.Body body = LayeredBodies.make(LayeredNoise.hash(SEED, i), false, 0.0, 0.0, 0.0f, 0.0f, 4, fair);
            for (int index = 0; index < body.low().length; index++) {
                tallest = Math.max(tallest, StepBits.highest(body.low()[index], body.high()[index]));
            }
        }
        return tallest;
    }

    /** Columns of the chunk under a storm's middle whose deck reaches its third step. */
    private static int decked(LayeredWeather storm, FairClouds fair) {
        LayeredField field = new LayeredField(SEED, 4, storm, new LayeredBodies(), 1, fair);
        ChunkVoxels middle = new ChunkVoxels();
        field.sample(new ChunkKey(0, 0, 0, 0), middle);
        int decked = 0;
        for (int z = 0; z < ChunkKey.CELLS; z++) {
            for (int x = 0; x < ChunkKey.CELLS; x++) {
                decked += middle.solid(x, 2, z) ? 1 : 0;
            }
        }
        return decked;
    }
}
