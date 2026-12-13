package com.thenathe.litelights.render.feature.farterrain.seed;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.thenathe.litelights.render.feature.farterrain.land.BlockKinds;
import com.thenathe.litelights.render.feature.farterrain.land.FaceLooks;
import com.thenathe.litelights.render.feature.farterrain.land.FarShape;
import com.thenathe.litelights.render.feature.farterrain.land.SeeThrough;
import com.thenathe.litelights.render.feature.farterrain.land.TileKey;
import com.thenathe.litelights.render.feature.farterrain.land.TileVoxels;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Investigation probe: holes in predicted land's meshes, by kind and level. */
class FarHolesProbeTest {
    private static final long SEED = 20261125L;
    private static PredictionInputs inputs;

    @BeforeAll
    static void load() {
        assumeTrue(Boolean.getBoolean("litelights.farterrain.probe"));
        inputs = VanillaGenerationData.get().inputsFor("minecraft:overworld", SEED).orElseThrow();
        VanillaGenerationData.readyBlocks();
    }

    @Test
    void probeHoles() {
        TerrainSamplerTest.TableIds ids = new TerrainSamplerTest.TableIds();
        FaceLooks looks = new ProbeLooks(ids);
        TerrainSampler sampler = new TerrainSampler(inputs, -64, 384, ids, new Canopies(SEED));
        Random random = new Random(7);
        List<int[]> spots = hollowSpots(sampler, looks, random, Integer.getInteger("litelights.holes.candidates", 80), 8);
        for (int level = 0; level <= 4; level++) {
            Map<String, Integer> total = new LinkedHashMap<>();
            int holes = 0;
            int casts = 0;
            List<String> lines = new ArrayList<>();
            long quadsOld = 0;
            long quadsNew = 0;
            for (int[] spot : spots) {
                int cx = Math.floorDiv(spot[0], TileKey.span(level));
                int cz = Math.floorDiv(spot[1], TileKey.span(level));
                TileVoxels[] tiles = new TileVoxels[9];
                for (int i = 0; i < 9; i++) {
                    tiles[i] = sampler.sample(TileKey.of(level, cx + i % 3 - 1, cz + i / 3 - 1));
                }
                boolean withHollows = !Boolean.getBoolean("litelights.holes.old");
                SeeThrough view = SeeThrough.of(tiles, looks, true, withHollows);
                SeeThrough old = SeeThrough.of(tiles, looks, true, false);
                quadsOld += old.mesh(1, 1).totalQuads();
                quadsNew += view.mesh(1, 1).totalQuads();
                List<SeeThrough.Hole> found = new ArrayList<>();
                found.addAll(view.cast(random, 20000, 2, 40));
                found.addAll(view.cast(random, 10000, 40, 88));
                casts += 30000;
                holes += found.size();
                SeeThrough.byKind(found).forEach((kind, count) -> total.merge(kind, count, Integer::sum));
                lines.add(TileKey.describe(TileKey.of(level, cx, cz)) + " (" + spot[0] + ", " + spot[1] + ") " + found.size() + " "
                    + SeeThrough.byKind(found) + (found.isEmpty() ? "" : " e.g. " + found.get(0)));
            }
            System.out.println("Level " + level + ": " + holes + " holes of " + casts + " lines, " + total + "; middle tiles' quads " + quadsOld + " -> "
                + quadsNew);
            lines.forEach(line -> System.out.println("   " + line));
        }
    }

    /** Places with the most open hollows under the land's top (overhangs, cave mouths), from level-1 tiles. */
    private static List<int[]> hollowSpots(TerrainSampler sampler, FaceLooks looks, Random random, int candidates, int keep) {
        List<int[]> scored = new ArrayList<>();
        for (int i = 0; i < candidates; i++) {
            int x = random.nextInt(16000) - 8000;
            int z = random.nextInt(16000) - 8000;
            TileVoxels tile = sampler.sample(TileKey.of(1, Math.floorDiv(x, 64), Math.floorDiv(z, 64)));
            int score = 0;
            for (int column = 0; column < TileVoxels.COLUMNS; column++) {
                int top = tile.top(column % 32, column / 32, looks);
                for (int y = Math.max(0, top - 24); y < top; y++) {
                    int index = column + y * TileVoxels.COLUMNS;
                    if (tile.states[index] == 0) {
                        score++;
                    }
                }
            }
            scored.add(new int[] {x, z, score});
        }
        scored.sort((a, b) -> b[2] - a[2]);
        List<int[]> chosen = scored.subList(0, Math.min(keep, scored.size()));
        chosen.forEach(spot -> System.out.println("hollow spot " + spot[0] + " " + spot[1] + " score " + spot[2]));
        return chosen;
    }

    /** Kinds by the table; every solid block a whole voxel. */
    static final class ProbeLooks implements FaceLooks {
        private final TerrainSamplerTest.TableIds ids;

        ProbeLooks(TerrainSamplerTest.TableIds ids) {
            this.ids = ids;
        }

        @Override
        public int kind(int state) {
            return state == 0 ? BlockKinds.AIR : ids.kind(state);
        }

        @Override
        public int appearance(int state, int face) {
            return (state * 8 + face + 1) & 0xFFFF;
        }

        @Override
        public int tint(int state, int face, int biome) {
            return 0xFFFFFF;
        }

        @Override
        public FarShape shape(int state) {
            return kind(state) == BlockKinds.SOLID ? FarShape.WHOLE : FarShape.EMPTY;
        }

        @Override
        public int lightEmission(int state) {
            return state == 0 ? 0 : ids.state(state).getLightEmission();
        }

        @Override
        public int lightColour(int state) {
            return 0xFFB46A;
        }
    }
}
