package com.thenathe.litelights.render.feature.farterrain.seed;

import com.thenathe.litelights.api.LiteLightsMod;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;

/**
 * Where the game's structures start round predicted land, and their pieces, from the seed alone:
 * for each chunk, each structure set's placement asked whether the chunk is one of its own, and the
 * set's structure chosen and laid out as the game's structure step does it (the same random seed for
 * the choice, the same layout from the generator, its biomes checked). Decorations then builds the
 * pieces that reach into the land being decorated, in their own step, as the game's decoration
 * does.
 *
 * <p>Left out: structures placed in rings (strongholds, deep underground) and those of the steps
 * Decorations leaves out, whose sets aren't even asked (mineshafts, trial chambers, buried
 * treasure, trail ruins, ancient cities: their pieces are never built, seedspeed-137). Without the server's structure templates (on a server, where the client
 * has none) structures assembled from templates (villages, outposts, igloos and the like) can't be
 * laid out and are left out, named in {@link #failingNames}. The ground under a village isn't
 * shaped to it as the game shapes it, so a piece can stand a little over or into the predicted
 * ground on a slope.
 *
 * <p>One per set of inputs, shared by the worker threads; what each chunk starts is kept, a few
 * thousand chunks at most.
 */
public final class StructureStarts {
    /** How far a structure's pieces may reach from its start, in chunks: a village or an outpost, not a mansion's far wings. */
    static final int REACH_CHUNKS = 8;
    private static final int KEPT_CHUNKS = 16_384;

    private final PredictionInputs inputs;
    private final ResourceKey<Level> dimension;
    private final LevelHeightAccessor heights;
    private final ChunkGeneratorStructureState state;
    private final List<Holder<StructureSet>> sets;
    private final Map<Long, List<StructureStart>> byChunk = new ConcurrentHashMap<>();
    private final Map<String, String> failingNames = new ConcurrentSkipListMap<>();
    private final Set<String> failing = ConcurrentHashMap.newKeySet();
    private final AtomicLong started = new AtomicLong();

    StructureStarts(PredictionInputs inputs, LevelHeightAccessor heights) {
        this(inputs, heights, false);
    }

    /** @param everySet lay out the sets whose structures are never built too, as up to 1.3.6 (for the tests) */
    StructureStarts(PredictionInputs inputs, LevelHeightAccessor heights, boolean everySet) {
        this.inputs = inputs;
        this.dimension = ResourceKey.create(Registries.DIMENSION, Identifier.parse(inputs.dimension()));
        this.heights = heights;
        this.state = inputs.generator().createState(inputs.access().lookupOrThrow(Registries.STRUCTURE_SET), inputs.randomState(), inputs.seed());
        this.sets = state.possibleStructureSets().stream()
            .filter(set -> !(set.value().placement() instanceof ConcentricRingsStructurePlacement))
            .filter(set -> everySet || anyBuilt(set.value()))
            .toList();
    }

    /**
     * The structures whose box reaches into the blocks from (minX, minZ) to (maxX, maxZ), started
     * in the chunks round them.
     */
    List<StructureStart> touching(int minX, int minZ, int maxX, int maxZ) {
        List<StructureStart> found = new ArrayList<>();
        int minChunkX = (minX >> 4) - REACH_CHUNKS;
        int minChunkZ = (minZ >> 4) - REACH_CHUNKS;
        int maxChunkX = (maxX >> 4) + REACH_CHUNKS;
        int maxChunkZ = (maxZ >> 4) + REACH_CHUNKS;
        for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
            for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
                for (StructureStart start : startsAt(chunkX, chunkZ)) {
                    BoundingBox box = start.getBoundingBox();
                    if (box.maxX() >= minX && box.minX() <= maxX && box.maxZ() >= minZ && box.minZ() <= maxZ) {
                        found.add(start);
                    }
                }
            }
        }
        return found;
    }

    /** What starts in one chunk, worked out once. */
    private List<StructureStart> startsAt(int chunkX, int chunkZ) {
        long key = ChunkPos.pack(chunkX, chunkZ);
        List<StructureStart> known = byChunk.get(key);
        if (known != null) {
            return known;
        }
        List<StructureStart> starts = workOut(chunkX, chunkZ);
        if (byChunk.size() > KEPT_CHUNKS) {
            byChunk.clear();
        }
        byChunk.put(key, starts);
        return starts;
    }

    /**
     * The game's structure step for one chunk: each set whose placement takes the chunk tries its
     * one structure, or chooses among several by weight with the chunk's large-feature seed,
     * trying the rest in turn while a choice can't start here.
     */
    private List<StructureStart> workOut(int chunkX, int chunkZ) {
        List<StructureStart> starts = new ArrayList<>(1);
        ChunkPos chunk = new ChunkPos(chunkX, chunkZ);
        Climate.Sampler climate = null;
        for (Holder<StructureSet> set : sets) {
            if (!set.value().placement().isStructureChunk(state, chunkX, chunkZ)) {
                continue;
            }
            if (climate == null) {
                climate = inputs.randomState().createClimateSampler(SamplerContext.builder().enableCaches().build());
            }
            List<StructureSet.StructureSelectionEntry> entries = set.value().structures();
            if (entries.size() == 1) {
                StructureStart start = tryStart(entries.getFirst(), chunk, climate);
                if (start != null) {
                    starts.add(start);
                }
                continue;
            }
            List<StructureSet.StructureSelectionEntry> left = new ArrayList<>(entries);
            WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(0L));
            random.setLargeFeatureSeed(state.getLevelSeed(), chunkX, chunkZ);
            int total = 0;
            for (StructureSet.StructureSelectionEntry entry : left) {
                total += entry.weight();
            }
            while (!left.isEmpty()) {
                int pick = random.nextInt(total);
                int index = 0;
                for (StructureSet.StructureSelectionEntry entry : left) {
                    pick -= entry.weight();
                    if (pick < 0) {
                        break;
                    }
                    index++;
                }
                StructureSet.StructureSelectionEntry chosen = left.get(index);
                StructureStart start = tryStart(chosen, chunk, climate);
                if (start != null) {
                    starts.add(start);
                    break;
                }
                left.remove(index);
                total -= chosen.weight();
            }
        }
        return starts;
    }

    /** The structure laid out from this chunk, or null where it can't start here (or can't be laid out at all on predicted land). */
    private StructureStart tryStart(StructureSet.StructureSelectionEntry entry, ChunkPos chunk, Climate.Sampler climate) {
        Structure structure = entry.structure().value();
        String name = entry.structure().unwrapKey().map(key -> key.identifier().toString()).orElse("an unnamed structure");
        if (failing.contains(name)) {
            return null;
        }
        try {
            StructureStart start = OneAtATime.get(OneAtATime.waits(structure), () -> structure.generate(entry.structure(), dimension, inputs.access(),
                inputs.generator(), inputs.biomeSource(), climate, inputs.randomState(), inputs.templates(), inputs.seed(), chunk, heights,
                structure.biomes()::contains));
            if (start == null) {
                return null;
            }
            started.incrementAndGet();
            return start;
        } catch (RuntimeException failure) {
            if (failing.add(name)) {
                failingNames.put(name, failure.toString());
                LiteLightsMod.LOG.debug("{} can't be laid out on predicted land and is left out: {}", name, failure.toString());
            }
            return null;
        }
    }

    /** Whether structures of this step are built at all (Decorations leaves some steps out). */
    static boolean built(GenerationStep.Decoration step) {
        return !Decorations.LEFT_OUT.contains(step);
    }

    /**
     * Whether any structure a set may choose is built. A set's choice has its own random seed and
     * no set's placement depends on another's starts (an exclusion zone asks only the other set's
     * placement), so leaving a set out changes no other start.
     */
    private static boolean anyBuilt(StructureSet set) {
        for (StructureSet.StructureSelectionEntry entry : set.structures()) {
            if (built(entry.structure().value().step())) {
                return true;
            }
        }
        return false;
    }

    /** Structures left out, by name, and why. */
    public Map<String, String> failingNames() {
        return Map.copyOf(failingNames);
    }

    /** Structure starts laid out so far. */
    public long started() {
        return started.get();
    }
}
