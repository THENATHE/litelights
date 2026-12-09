package com.thenathe.litelights.render.feature.farterrain.seed;

import com.thenathe.litelights.api.LiteLightsMod;
import it.unimi.dsi.fastutil.ints.IntArraySet;
import it.unimi.dsi.fastutil.ints.IntSet;
import it.unimi.dsi.fastutil.objects.ObjectArraySet;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.FeatureSorter;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import net.minecraft.world.level.levelgen.placement.FeaturePlacer;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import org.jspecify.annotations.Nullable;

/**
 * The game's own features (trees, ice spikes, boulders, plants, icebergs, surface lakes and the
 * like) placed on predicted land, chunk by chunk, as the game's decoration step places them: the
 * same decoration seed for each chunk, the same feature seed for each feature by its step and
 * index, the same placement rules, so they stand where the real ones will (litelights-idea.md,
 * part 3: "Run the game's own placement against predicted land"). Placed into a square of
 * predicted columns through {@link ColumnsLevel}.
 *
 * <p>Structures are built first in each step, as the game builds them: the pieces of every
 * structure starting round the land ({@link StructureStarts}) that reach into the chunk, a
 * village's houses and paths, a desert's pyramid, an igloo.
 *
 * <p>Left out: the steps nothing of shows from afar and that cost the most (ores, underground
 * decoration and structures, strongholds). A feature or structure that needs what predicted land
 * hasn't got (a server, a chunk, entities) fails; it is left out from then on and named
 * ({@link #failingNames}).
 *
 * <p>One per set of inputs, shared by the worker threads.
 */
public final class Decorations {
    private static final Set<GenerationStep.Decoration> LEFT_OUT = Set.of(GenerationStep.Decoration.UNDERGROUND_STRUCTURES,
        GenerationStep.Decoration.STRONGHOLDS, GenerationStep.Decoration.UNDERGROUND_ORES, GenerationStep.Decoration.UNDERGROUND_DECORATION);

    private final PredictionInputs inputs;
    private final RegistryAccess registries;
    private final DimensionType dimensionType;
    private final List<FeatureSorter.StepFeatureData> steps;
    private final Set<Holder<Biome>> possibleBiomes;
    private final Set<PlacedFeature> failing = ConcurrentHashMap.newKeySet();
    /** The features left out, by name, and why (the first failure of each). */
    private final Map<String, String> failingNames = new ConcurrentSkipListMap<>();
    private final AtomicLong placed = new AtomicLong();
    private final AtomicLong chunks = new AtomicLong();
    private final StructureStarts structures;
    private final PalettedContainerFactory containers;
    /** The structures built in each step, in the registry's order, as the game's decoration step takes them (their index is part of their seed). */
    private final List<List<Structure>> structuresByStep;
    private final AtomicLong piecesBuilt = new AtomicLong();
    /** Whether the guard holds on the integrated server's level, found out on the first square placed; null until then. */
    private volatile @Nullable Boolean guardHolds;

    private Decorations(PredictionInputs inputs, RegistryAccess registries, DimensionType dimensionType) {
        this.inputs = inputs;
        this.registries = registries;
        this.dimensionType = dimensionType;
        this.steps = featuresPerStep(inputs.generator());
        this.possibleBiomes = inputs.biomeSource().possibleBiomes();
        this.containers = PalettedContainerFactory.create(registries);
        this.structures = new StructureStarts(inputs, LevelHeightAccessor.create(dimensionType.minY(), dimensionType.height()));
        List<List<Structure>> byStep = new ArrayList<>();
        for (int step = 0; step < GenerationStep.Decoration.values().length; step++) {
            byStep.add(new ArrayList<>());
        }
        registries.lookupOrThrow(Registries.STRUCTURE).stream().forEach(structure -> byStep.get(structure.step().ordinal()).add(structure));
        this.structuresByStep = byStep;
    }

    /** Features for these inputs, placed in a world of this dimension type. */
    public static Decorations of(PredictionInputs inputs, DimensionType dimensionType) {
        return new Decorations(inputs, inputs.access(), dimensionType);
    }

    /**
     * The generator's own list of features by step, in its own order, as its decoration step uses
     * it (each feature's index there is part of its seed); built the same way where it can't be read.
     */
    @SuppressWarnings("unchecked")
    private static List<FeatureSorter.StepFeatureData> featuresPerStep(ChunkGenerator generator) {
        try {
            Field field = ChunkGenerator.class.getDeclaredField("featuresPerStep");
            field.setAccessible(true);
            return ((Supplier<List<FeatureSorter.StepFeatureData>>) field.get(generator)).get();
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return FeatureSorter.buildFeaturesPerStep(List.copyOf(generator.getBiomeSource().possibleBiomes()),
                biome -> biome.value().getGenerationSettings().features(), true);
        }
    }

    /**
     * Places the features of the chunks {@code firstChunkX} to {@code firstChunkX + count - 1} (and
     * the same in z) into the square, which must hold every block column of them. Each column's top
     * and biome are worked out again after.
     */
    void decorate(TerrainColumns columns, int firstChunkX, int firstChunkZ, int count) {
        ColumnsLevel level = new ColumnsLevel(columns, inputs.seed(), registries, dimensionType, inputs.seaLevel(), containers, guardedLevel());
        PredictionGuard.placing();
        try {
            placeFeatures(level, columns, firstChunkX, firstChunkZ, count);
        } finally {
            PredictionGuard.placed();
        }
        columns.findTops();
    }

    /**
     * The integrated server's own level, for features that ask predicted land for it, once the
     * guard is known to hold on it; null on a server, or if it doesn't hold (those features are then
     * left out, as before).
     */
    private @Nullable ServerLevel guardedLevel() {
        ServerLevel world = inputs.level();
        if (world == null) {
            return null;
        }
        Boolean holds = guardHolds;
        if (holds == null) {
            holds = PredictionGuard.holds(world);
            guardHolds = holds;
            if (holds) {
                LiteLightsMod.LOG.info("LiteLights: features on predicted land in {} are shown the world's own level, guarded", inputs.dimension());
            } else {
                LiteLightsMod.LOG.warn("LiteLights: the guard round the world's own level isn't in place in {} (another mod may have reshaped the "
                    + "methods it sits on), so features that ask predicted land for the server stay left out", inputs.dimension());
            }
        }
        return holds ? world : null;
    }

    private void placeFeatures(ColumnsLevel level, TerrainColumns columns, int firstChunkX, int firstChunkZ, int count) {
        FeaturePlacer placer = new FeaturePlacer(level, inputs.generator());
        WorldgenRandom random = new WorldgenRandom(new XoroshiroRandomSource(RandomSupport.generateUniqueSeed()));
        GenerationStep.Decoration[] stepNames = GenerationStep.Decoration.values();
        List<StructureStart> starts = structures.touching(firstChunkX << 4, firstChunkZ << 4, ((firstChunkX + count) << 4) - 1,
            ((firstChunkZ + count) << 4) - 1);
        for (int chunkZ = firstChunkZ; chunkZ < firstChunkZ + count; chunkZ++) {
            for (int chunkX = firstChunkX; chunkX < firstChunkX + count; chunkX++) {
                BlockPos origin = new BlockPos(chunkX << 4, columns.minY(), chunkZ << 4);
                long decorationSeed = random.setDecorationSeed(inputs.seed(), origin.getX(), origin.getZ());
                Set<Holder<Biome>> biomes = biomesAround(columns, chunkX, chunkZ);
                BoundingBox writable = new BoundingBox(origin.getX(), columns.minY() + 1, origin.getZ(), origin.getX() + 15,
                    columns.minY() + columns.height() - 1, origin.getZ() + 15);
                ChunkPos chunk = new ChunkPos(chunkX, chunkZ);
                for (int step = 0; step < steps.size(); step++) {
                    if (step < stepNames.length && LEFT_OUT.contains(stepNames[step])) {
                        continue;
                    }
                    if (!starts.isEmpty() && step < structuresByStep.size()) {
                        buildStructures(level, random, decorationSeed, step, starts, writable, chunk);
                    }
                    FeatureSorter.StepFeatureData data = steps.get(step);
                    for (int index : featureIndices(biomes, step, data)) {
                        PlacedFeature feature = data.features().get(index);
                        if (failing.contains(feature)) {
                            continue;
                        }
                        random.setFeatureSeed(decorationSeed, index, step);
                        try {
                            if (OneAtATime.get(OneAtATime.waits(feature), () -> placer.placeWithBiomeCheck(feature, random, origin))) {
                                placed.incrementAndGet();
                            }
                        } catch (RuntimeException failure) {
                            if (failing.add(feature)) {
                                String name = registries.lookupOrThrow(Registries.PLACED_FEATURE).getResourceKey(feature)
                                    .map(key -> key.identifier().toString()).orElse("an unnamed feature");
                                String reason = failure + caller(failure);
                                failingNames.put(name, reason);
                                if (failure instanceof PredictionGuard.Refused) {
                                    LiteLightsMod.LOG.info("LiteLights: {} asked the real world for something while placed on predicted land, "
                                        + "and is left out: {}", name, reason);
                                } else {
                                    LiteLightsMod.LOG.debug("{} can't be placed on predicted land and is left out: {}", name, reason);
                                }
                            }
                        }
                    }
                }
                chunks.incrementAndGet();
            }
        }
    }

    /**
     * Where a failure came from, for the log and QA: the first frame of the stack outside
     * predicted land's own stand-in level and the JDK, which names the code (a mod's mixin
     * handler shows there by its name) that asked predicted land for something it hasn't got.
     */
    static String caller(Throwable failure) {
        // A refusal is thrown inside the game's own method the feature reached; the code that asked is further down.
        boolean refused = failure instanceof PredictionGuard.Refused;
        for (StackTraceElement frame : failure.getStackTrace()) {
            String type = frame.getClassName();
            if (type.startsWith("java.") || type.startsWith("jdk.") || type.equals(ColumnsLevel.class.getName())
                || refused && (type.startsWith("net.minecraft.") || type.startsWith("com.thenathe.litelights."))) {
                continue;
            }
            return " (from " + type + "." + frame.getMethodName() + ")";
        }
        return "";
    }

    /**
     * The pieces of the structures of this step that reach into the chunk, each structure with the
     * seed the game's decoration gives it there (its index among the step's structures).
     */
    private void buildStructures(ColumnsLevel level, WorldgenRandom random, long decorationSeed, int step, List<StructureStart> starts,
                                 BoundingBox writable, ChunkPos chunk) {
        List<Structure> ofStep = structuresByStep.get(step);
        for (int index = 0; index < ofStep.size(); index++) {
            Structure structure = ofStep.get(index);
            boolean seeded = false;
            for (StructureStart start : starts) {
                if (start.getStructure() != structure || !start.getBoundingBox().intersects(writable)) {
                    continue;
                }
                if (!seeded) {
                    random.setFeatureSeed(decorationSeed, index, step);
                    seeded = true;
                }
                try {
                    OneAtATime.run(OneAtATime.waits(structure), () -> start.placeInChunk(level, null, inputs.generator(), random, writable, chunk));
                    piecesBuilt.incrementAndGet();
                } catch (RuntimeException failure) {
                    String name = registries.lookupOrThrow(Registries.STRUCTURE).getResourceKey(structure)
                        .map(key -> key.identifier().toString()).orElse("an unnamed structure");
                    failingNames.putIfAbsent(name, failure.toString());
                }
            }
        }
    }

    /** The biomes at the tops of the columns of a chunk and the chunks round it that the square holds, of those the generator can make. */
    private Set<Holder<Biome>> biomesAround(TerrainColumns columns, int chunkX, int chunkZ) {
        Set<Holder<Biome>> biomes = new ObjectArraySet<>();
        int minX = Math.max(0, ((chunkX - 1) << 4) - columns.originX);
        int minZ = Math.max(0, ((chunkZ - 1) << 4) - columns.originZ);
        int maxX = Math.min(columns.size, ((chunkX + 2) << 4) - columns.originX);
        int maxZ = Math.min(columns.size, ((chunkZ + 2) << 4) - columns.originZ);
        for (int z = minZ; z < maxZ; z += 4) {
            for (int x = minX; x < maxX; x += 4) {
                biomes.add(columns.biomes[x + z * columns.size]);
            }
        }
        biomes.retainAll(possibleBiomes);
        return biomes;
    }

    /** The indices of the step's features any of the biomes has, in order. */
    private static int[] featureIndices(Set<Holder<Biome>> biomes, int step, FeatureSorter.StepFeatureData data) {
        IntSet indices = new IntArraySet();
        for (Holder<Biome> biome : biomes) {
            List<HolderSet<PlacedFeature>> features = biome.value().getGenerationSettings().features();
            if (step < features.size()) {
                for (Holder<PlacedFeature> feature : features.get(step)) {
                    indices.add(data.indexMapping().applyAsInt(feature.value()));
                }
            }
        }
        int[] sorted = indices.toIntArray();
        Arrays.sort(sorted);
        return sorted;
    }

    /**
     * Whether some of these tree features (Canopies.treeFeatures, a biome's) failed and were left
     * out: the biome's trees then aren't on predicted land unless the stand-ins are put back.
     */
    public boolean treesLeftOut(Set<PlacedFeature> treeFeatures) {
        if (failing.isEmpty()) {
            return false;
        }
        for (PlacedFeature feature : treeFeatures) {
            if (failing.contains(feature)) {
                return true;
            }
        }
        return false;
    }

    /** For the unit tests: a feature taken as failing, as one that throws on predicted land is. */
    void leaveOut(PlacedFeature feature) {
        failing.add(feature);
    }

    /** Features left out because they failed on predicted land. */
    public int failures() {
        return failing.size();
    }

    /** The features and structures left out, by name, and the first failure of each. */
    public Map<String, String> failingNames() {
        Map<String, String> names = new java.util.TreeMap<>(failingNames);
        names.putAll(structures.failingNames());
        return names;
    }

    /**
     * For QA: the pieces of the structures laid out round predicted land that reach into a
     * rectangle of block columns, each "structure minX minY minZ maxX maxY maxZ", to set beside
     * the same structure in the game's own world.
     */
    public List<String> piecesTouching(int minX, int minZ, int maxX, int maxZ) {
        List<String> pieces = new ArrayList<>();
        for (StructureStart start : structures.touching(minX, minZ, maxX, maxZ)) {
            String name = registries.lookupOrThrow(Registries.STRUCTURE).getResourceKey(start.getStructure())
                .map(key -> key.identifier().toString()).orElse("?");
            start.getPieces().forEach(piece -> {
                BoundingBox box = piece.getBoundingBox();
                pieces.add(name + " " + box.minX() + " " + box.minY() + " " + box.minZ() + " " + box.maxX() + " " + box.maxY() + " " + box.maxZ());
            });
        }
        return pieces;
    }

    /** The features alone left out, by name. */
    public Map<String, String> failingFeatureNames() {
        return Map.copyOf(failingNames);
    }

    /** Structures laid out round predicted land, and their pieces built into it, chunk by chunk. */
    public long structuresStarted() {
        return structures.started();
    }

    public long piecesBuilt() {
        return piecesBuilt.get();
    }

    public long placed() {
        return placed.get();
    }

    public long chunks() {
        return chunks.get();
    }
}
