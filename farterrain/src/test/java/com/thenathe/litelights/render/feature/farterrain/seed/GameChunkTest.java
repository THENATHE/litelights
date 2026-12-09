package com.thenathe.litelights.render.feature.farterrain.seed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import it.unimi.dsi.fastutil.objects.ObjectOpenHashSet;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.context.ContextMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.CachedChunkBiomeResolver;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.CarvingMask;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.UpgradeData;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.ChunkTerrainBuilder;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseChunk;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.VerticalAnchor;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.DensityVolume;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.server.level.WorldGenRegion;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Predicted squares against chunks filled by the game's own 26.4 terrain step: noise, the carvers'
 * mask and the material rules in one pass (ChunkTerrainBuilder.fillChunk), over the chunk's
 * per-block biomes, as a server fills a chunk without structures round it. With the rules on every
 * block a predicted chunk is the game's, block for block; as predicted land runs them (only where
 * a face can show), every top and every block within the surface depth (twelve blocks) is.
 */
class GameChunkTest {
    private static final long SEED = 20261125L;
    private static final int MIN_Y = -64;
    private static final int HEIGHT = 384;
    private static PredictionInputs inputs;

    @BeforeAll
    static void load() {
        inputs = VanillaGenerationData.get().inputsFor("minecraft:overworld", SEED).orElseThrow();
        VanillaGenerationData.readyBlocks();
    }

    /** Chunks over land, sea, hills, a ravine's reach, frozen ocean and eroded badlands for this seed (found by {@link #findBiome}). */
    private static List<ChunkPos> chunks() {
        List<ChunkPos> chunks = new ArrayList<>(List.of(new ChunkPos(0, 0), new ChunkPos(64, -128), new ChunkPos(-192, 32), new ChunkPos(256, 256),
            new ChunkPos(-7, 13)));
        chunks.add(findBiome(Biomes.ERODED_BADLANDS));
        chunks.add(findBiome(Biomes.FROZEN_OCEAN));
        return chunks;
    }

    @Test
    void withTheRulesOnEveryBlockAPredictedChunkIsTheGames() {
        TerrainColumns columns = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        columns.rulesOnEveryBlock = true;
        columns.carving = true;
        long blocks = 0;
        List<String> different = new ArrayList<>();
        for (ChunkPos pos : chunks()) {
            ChunkAccess chunk = gameChunk(pos);
            columns.sample(pos.getMinBlockX(), pos.getMinBlockZ(), 16, 1);
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    BlockState[] column = columns.columns[x + z * 16];
                    for (int row = 0; row < HEIGHT; row++) {
                        blocks++;
                        BlockState expected = chunk.getBlockState(new BlockPos(pos.getMinBlockX() + x, MIN_Y + row, pos.getMinBlockZ() + z));
                        if (!expected.equals(column[row]) && different.size() < 20) {
                            different.add(pos + " " + x + "," + (MIN_Y + row) + "," + z + ": " + column[row] + " against the game's " + expected);
                        }
                    }
                }
            }
        }
        assertTrue(different.isEmpty(), "blocks unlike the game's, of " + blocks + ": " + different);
    }

    @Test
    void asPredictedLandRunsTheRulesItsTopsAndSurfacesAreTheGames() {
        TerrainColumns columns = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        columns.carving = true;
        List<String> different = new ArrayList<>();
        for (ChunkPos pos : chunks()) {
            ChunkAccess chunk = gameChunk(pos);
            columns.sample(pos.getMinBlockX(), pos.getMinBlockZ(), 16, 1);
            for (int z = 0; z < 16; z++) {
                for (int x = 0; x < 16; x++) {
                    int index = x + z * 16;
                    int blockX = pos.getMinBlockX() + x;
                    int blockZ = pos.getMinBlockZ() + z;
                    int top = columns.tops[index];
                    int expectedTop = gameTop(chunk, blockX, blockZ);
                    if (top != expectedTop) {
                        different.add(pos + " " + x + "," + z + ": top " + (MIN_Y + top) + " against the game's " + (MIN_Y + expectedTop));
                        continue;
                    }
                    // The twelve solid blocks under the top (TerrainColumns.SURFACE_DEPTH), less any water over them.
                    for (int row = Math.max(0, top - 11); row <= top; row++) {
                        BlockState expected = chunk.getBlockState(new BlockPos(blockX, MIN_Y + row, blockZ));
                        if (!expected.equals(columns.columns[index][row])) {
                            different.add(pos + " " + x + "," + (MIN_Y + row) + "," + z + ": " + columns.columns[index][row] + " against the game's " + expected);
                        }
                    }
                }
            }
        }
        assertTrue(different.isEmpty(), different.size() + " differences: " + different.subList(0, Math.min(20, different.size())));
    }

    @Test
    void theBiomeAtEveryTopIsTheChunks() {
        TerrainColumns columns = new TerrainColumns(inputs, MIN_Y, HEIGHT);
        for (ChunkPos pos : chunks()) {
            ChunkAccess chunk = gameChunk(pos);
            columns.sample(pos.getMinBlockX(), pos.getMinBlockZ(), 16, 1);
            for (int index = 0; index < 256; index++) {
                int blockX = pos.getMinBlockX() + index % 16;
                int blockZ = pos.getMinBlockZ() + index / 16;
                for (int y : new int[] {MIN_Y - 5, MIN_Y + columns.tops[index], MIN_Y + HEIGHT + 3}) {
                    assertEquals(chunk.getBiome(blockX, y, blockZ), columns.zoomedBiome(blockX, y, blockZ), "biome at " + blockX + ", " + y + ", " + blockZ);
                }
            }
        }
    }

    private static int gameTop(ChunkAccess chunk, int blockX, int blockZ) {
        for (int row = HEIGHT - 1; row >= 0; row--) {
            if (!chunk.getBlockState(new BlockPos(blockX, MIN_Y + row, blockZ)).isAir()) {
                return row;
            }
        }
        return -1;
    }

    /** A chunk whose middle is in this biome at sea level, near the origin, for this seed. */
    private static ChunkPos findBiome(net.minecraft.resources.ResourceKey<Biome> wanted) {
        NoiseBiomeResolver biomes = inputs.biomeSource().createUncachedResolver(inputs.randomState());
        for (int ring = 0; ring < 200; ring++) {
            for (int i = 0; i < 8 * Math.max(ring, 1); i++) {
                double angle = i * Math.PI * 2 / (8 * Math.max(ring, 1));
                int chunkX = (int) Math.round(Math.cos(angle) * ring * 8);
                int chunkZ = (int) Math.round(Math.sin(angle) * ring * 8);
                if (biomes.getNoiseBiome(chunkX * 4 + 2, 16, chunkZ * 4 + 2).is(wanted)) {
                    return new ChunkPos(chunkX, chunkZ);
                }
            }
        }
        throw new AssertionError("no " + wanted + " within 25 km for seed " + SEED);
    }

    /**
     * A chunk filled by the game's own terrain step, as NoiseBasedChunkGenerator.buildTerrain fills
     * it with no structures round it: its biomes upscaled per block as the game's biome step does,
     * the carvers' mask from the generator itself, then ChunkTerrainBuilder.
     */
    private static ChunkAccess gameChunk(ChunkPos pos) {
        NoiseBasedChunkGenerator generator = inputs.generator();
        NoiseGeneratorSettings settings = inputs.settings();
        RandomState randomState = inputs.randomState();
        LevelHeightAccessor heights = LevelHeightAccessor.create(MIN_Y, HEIGHT);
        PalettedContainerFactory containers = PalettedContainerFactory.create(inputs.access());
        ProtoChunk chunk = new ProtoChunk(pos, UpgradeData.EMPTY, heights, containers, null);
        NoiseBiomeResolver noiseBiomes = inputs.biomeSource().createResolver(randomState.createClimateSampler(SamplerContext.builder().enableCaches().build()));
        // The chunk and its neighbours' noise biomes, each kept for the world's height only (NoiseBiomeChunk).
        NoiseBiomeResolver stored = (quartX, quartY, quartZ) -> noiseBiomes.getNoiseBiome(quartX, Math.clamp(quartY, MIN_Y >> 2, (MIN_Y + HEIGHT - 1) >> 2), quartZ);
        chunk.fillNoiseBiomesFromNoise(containers, noiseBiomes);
        chunk.setPersistedStatus(ChunkStatus.BIOMES);
        chunk.fillBiomes(new CachedChunkBiomeResolver(chunk, stored, BiomeManager.obfuscateSeed(SEED)));
        DensityVolume volume = new DensityVolume(16, HEIGHT, 16, pos.getMinBlockX(), MIN_Y, pos.getMinBlockZ());
        try (NoiseChunk noise = new NoiseChunk(randomState, volume, ContextMap.EMPTY, settings.noiseRouter().finalDensity(), settings.aquifers().orElse(null),
            TerrainColumns.fluidPicker(generator, settings))) {
            NoiseBiomeResolver carverBiomes = inputs.biomeSource().createResolver(settings.noiseRouter().createClimateSampler(noise.cachingSamplers()));
            CarvingMask mask = carvingMask(chunk, carverBiomes, heights);
            ChunkTerrainBuilder builder = new ChunkTerrainBuilder(randomState, noise.cachingSamplers(), noise.volumeWithBlocks(),
                settings.materialRule().value(), chunk, chunk.collectBiomesInPalette(new ObjectOpenHashSet<Holder<Biome>>()));
            builder.fillChunk(chunk, noise, mask);
        }
        return chunk;
    }

    /** The generator's own carving mask for the chunk (private in NoiseBasedChunkGenerator), so the carvers' arguments are checked against the game's. */
    private static CarvingMask carvingMask(ChunkAccess chunk, NoiseBiomeResolver biomes, LevelHeightAccessor heights) {
        try {
            Method method = NoiseBasedChunkGenerator.class.getDeclaredMethod("generateCarvingMask", ChunkAccess.class, Blender.class, RandomState.class,
                WorldGenRegion.class, NoiseBiomeResolver.class, LevelHeightAccessor.class, VerticalAnchor.Context.class);
            method.setAccessible(true);
            return (CarvingMask) method.invoke(inputs.generator(), chunk, Blender.empty(), inputs.randomState(), null, biomes, heights,
                inputs.randomState().verticalAnchors());
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }
}
