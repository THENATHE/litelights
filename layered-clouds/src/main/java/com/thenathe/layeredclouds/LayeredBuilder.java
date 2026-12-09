package com.thenathe.layeredclouds;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ForkJoinPool;
import org.jspecify.annotations.Nullable;

/**
 * Builds the Layered clouds: chooses the chunks round the camera, samples the ones whose cloud
 * may have changed, meshes them and lays every face out in one list. Chunks are kept from build to
 * build, so in fair weather (where the clouds only drift) a build samples only the chunks that came
 * into reach; under a storm the chunks it covers are sampled again each build, the far ones every
 * {@link #FAR_EVERY} builds. A chunk whose boxes changed is meshed as a change from the shown
 * build ({@link LayeredMesher}), and meshed again plainly in the build after.
 *
 * <p>Where the camera's moving changes a place from one box width to another (a chunk splitting
 * into four of narrower boxes, or four joining into one), the new chunks are meshed as appearing and
 * the ones they replace, kept for one more build, as going: the two cross-fade on complementary
 * dither pixels instead of switching. Chunks coming into or leaving the reach fade the same way.
 *
 * <p>One build at a time, run on a worker; its chunks are shared out over the given pool.
 */
public final class LayeredBuilder {
    /** Far chunks (boxes four cells wide or more) under a storm are sampled again only every this many builds. */
    static final int FAR_EVERY = 4;
    /** The build's origin is a whole number of this many blocks: a multiple of every grid's widest box. */
    static final int ORIGIN_STEP = 768;
    private static final int LOW_CELL = LayeredLevels.grid(0).cell();
    /** A chunk with no cloud, to mesh a chunk's coming or going against. */
    private static final ChunkVoxels NOTHING = new ChunkVoxels();
    private static final boolean[] ALL_OPEN = {true, true, true, true};
    /**
     * How much light a block of cloud takes away on the way through, for the shadow map (1/e over
     * 8 blocks): even a one-step flat cloud casts a shadow you can see, a deck a deep one.
     */
    private static final double SHADOW_EXTINCTION = 0.12;

    private final LayeredBodies bodies = new LayeredBodies();
    private final ForkJoinPool pool;
    private final ThreadLocal<LayeredMesher> meshers = ThreadLocal.withInitial(LayeredMesher::new);
    private Map<ChunkKey, Kept> kept = new HashMap<>();
    private long lastSeed;

    /** A chunk as the last build left it. */
    private record Kept(ChunkVoxels voxels, int[] faces, boolean change, boolean[] openSides, boolean stormy, float overcast,
                        FairClouds fair, int levels, long sampledIn, HorizonThinning thinning) {
    }

    private record Done(LayeredChunks.Chosen chosen, Kept kept, boolean changed) {
    }

    public LayeredBuilder(ForkJoinPool pool) {
        this.pool = pool;
    }

    /**
     * What a build needs.
     *
     * @param seed    the sky's seed
     * @param levels  how many levels are shown
     * @param cameraX the camera in cloud space
     * @param reach   how far the clouds reach, in blocks
     * @param number  counts builds
     * @param afresh  forget every kept chunk first (a new world, a jump), so nothing is drawn as a change
     * @param shadows whether to make the shadow map
     * @param fair    the fair-weather clouds' settings (since 1.1.0). A change to them doesn't start afresh: the chunks are
     *                sampled again and what changed fades, as a change of weather does. Since 1.3.0 neither does a change
     *                of {@code levels}: a level no longer shown fades out and a new one fades in
     * @param detail  how far the full-size boxes reach before they widen with the distance, as a percentage of what earlier
     *                versions drew ({@link LayeredChunks#DEFAULT_DETAIL}; since 1.4.0). A change fades like a move of the
     *                camera: the chunks of the new widths fade in over the old
     * @param cameraHeight the camera's height over the clouds' floor in blocks, negative below it (since 1.5.0). With it,
     *                the rounded sky's fair-weather clouds thin toward the horizon as seen from below
     *                ({@link HorizonThinning}); NaN, as the earlier constructors give, for none
     */
    public record Request(long seed, int levels, LayeredWeather weather, double cameraX, double cameraZ, double reach, long number,
                          boolean afresh, boolean shadows, FairClouds fair, int detail, double cameraHeight) {
        /** A request made the 1.0.0 way: the sky exactly as 1.0.0 drew it. */
        public Request(long seed, int levels, LayeredWeather weather, double cameraX, double cameraZ, double reach, long number,
                       boolean afresh, boolean shadows) {
            this(seed, levels, weather, cameraX, cameraZ, reach, number, afresh, shadows, FairClouds.AS_ONE_ZERO);
        }

        /** A request made before 1.4.0: the detail every earlier version drew. */
        public Request(long seed, int levels, LayeredWeather weather, double cameraX, double cameraZ, double reach, long number,
                       boolean afresh, boolean shadows, FairClouds fair) {
            this(seed, levels, weather, cameraX, cameraZ, reach, number, afresh, shadows, fair, LayeredChunks.DEFAULT_DETAIL);
        }

        /** A request made before 1.5.0: no camera height, so nothing thins toward the horizon. */
        public Request(long seed, int levels, LayeredWeather weather, double cameraX, double cameraZ, double reach, long number,
                       boolean afresh, boolean shadows, FairClouds fair, int detail) {
            this(seed, levels, weather, cameraX, cameraZ, reach, number, afresh, shadows, fair, detail, Double.NaN);
        }
    }

    /** Makes a build; call from one thread at a time. */
    public LayeredBuild build(Request request) {
        if (request.afresh() || request.seed() != lastSeed) {
            kept = new HashMap<>();
            lastSeed = request.seed();
        }
        boolean showChange = !kept.isEmpty();
        HorizonThinning thinning = HorizonThinning.from(request.cameraX(), request.cameraZ(), request.cameraHeight());
        LayeredField field = new LayeredField(request.seed(), request.levels(), request.weather(), bodies, request.number(), request.fair(),
            thinning);
        List<LayeredChunks.Chosen> chosen = new ArrayList<>();
        for (LayeredLevels.Grid grid : LayeredLevels.GRIDS) {
            if (LayeredLevels.shown(grid.index(), request.levels())) {
                chosen.addAll(LayeredChunks.select(grid.index(), request.cameraX(), request.cameraZ(), request.reach(), request.detail()));
            }
        }
        Map<ChunkKey, Kept> before = kept;
        Map<ChunkKey, Done> done = new ConcurrentHashMap<>();
        pool.submit(() -> chosen.parallelStream().forEach(choice -> {
            Done result = buildChunk(choice, before.get(choice.key()), field, request, showChange);
            done.put(choice.key(), result);
        })).join();

        int originX = Math.floorDiv((int) Math.floor(request.cameraX()), ORIGIN_STEP) * ORIGIN_STEP;
        int originZ = Math.floorDiv((int) Math.floor(request.cameraZ()), ORIGIN_STEP) * ORIGIN_STEP;
        int total = 0;
        boolean changed = before.size() != chosen.size();
        for (LayeredChunks.Chosen choice : chosen) {
            Done result = done.get(choice.key());
            total += result.kept.faces.length / LayeredFaces.WORDS;
            changed |= result.changed || !before.containsKey(choice.key());
        }
        // Chunks no longer chosen go over this build's change, then are gone.
        Map<ChunkKey, int[]> going = new HashMap<>();
        if (showChange) {
            for (Map.Entry<ChunkKey, Kept> entry : before.entrySet()) {
                if (!done.containsKey(entry.getKey())) {
                    int[] chunkFaces = meshers.get().mesh(entry.getKey(), NOTHING, entry.getValue().voxels, ALL_OPEN);
                    going.put(entry.getKey(), chunkFaces);
                    total += chunkFaces.length / LayeredFaces.WORDS;
                    changed = true;
                }
            }
        }
        int[] faces = new int[total * LayeredFaces.WORDS];
        List<LayeredBuild.Chunk> runs = new ArrayList<>(chosen.size());
        Map<ChunkKey, Kept> next = new HashMap<>();
        Map<ChunkKey, ChunkVoxels> nearLow = new HashMap<>();
        Map<ChunkKey, ChunkVoxels> nearUpper = new HashMap<>();
        int at = 0;
        for (LayeredChunks.Chosen choice : chosen) {
            ChunkKey key = choice.key();
            Kept chunk = done.get(key).kept;
            LayeredLevels.Grid grid = LayeredLevels.grid(key.grid());
            LayeredMesher.place(key, chunk.faces, originX / grid.cell(), originZ / grid.cell(), faces, at);
            int count = chunk.faces.length / LayeredFaces.WORDS;
            runs.add(new LayeredBuild.Chunk(key, at / LayeredFaces.WORDS, count));
            at += chunk.faces.length;
            next.put(key, chunk);
            if (key.shift() == 0) {
                (key.grid() == 0 ? nearLow : nearUpper).put(key, chunk.voxels);
            }
        }
        for (Map.Entry<ChunkKey, int[]> entry : going.entrySet()) {
            ChunkKey key = entry.getKey();
            LayeredLevels.Grid grid = LayeredLevels.grid(key.grid());
            LayeredMesher.place(key, entry.getValue(), originX / grid.cell(), originZ / grid.cell(), faces, at);
            runs.add(new LayeredBuild.Chunk(key, at / LayeredFaces.WORDS, entry.getValue().length / LayeredFaces.WORDS));
            at += entry.getValue().length;
        }
        kept = next;
        bodies.forgetUnused(request.number());
        LayeredBuild.ShadowMap shadow = request.shadows() ? shadowMap(originX, originZ, next) : null;
        return new LayeredBuild(originX, originZ, faces, total, List.copyOf(runs), Map.copyOf(nearLow), changed, request.levels(),
            request.cameraX(), request.cameraZ(), shadow, Map.copyOf(nearUpper));
    }

    private Done buildChunk(LayeredChunks.Chosen choice, @Nullable Kept before, LayeredField field, Request request, boolean showChange) {
        ChunkKey key = choice.key();
        double margin = (double) LayeredLevels.grid(key.grid()).cell() * key.scale()
            + Math.max(field.fairFarthest() + LayeredBodies.FAIR_SPACING, LayeredBodies.STORM_FARTHEST + LayeredBodies.STORM_SPACING);
        boolean stormy = field.weather().touches(key.minX() - margin, key.minZ() - margin, key.minX() + key.widthBlocks() + margin,
            key.minZ() + key.widthBlocks() + margin);
        float overcast = field.weather().overcast();
        // The thinning's camera moved on a step: the chunks it reaches, before or now, are sampled again.
        HorizonThinning thinning = field.thinning();
        boolean thinned = before != null && !before.thinning.equals(thinning)
            && (reachedBy(before.thinning, key, field) || reachedBy(thinning, key, field));
        boolean due = before == null
            || thinned
            || before.overcast != overcast
            || before.levels != request.levels()
            || !before.fair.sameSky(request.fair(), request.levels())
            || (stormy || before.stormy) && (key.shift() < 2 || request.number() - before.sampledIn >= FAR_EVERY);
        ChunkVoxels previous = before != null ? before.voxels : null;
        ChunkVoxels voxels = previous;
        boolean changed = false;
        long sampledIn = before != null ? before.sampledIn : request.number();
        if (due) {
            ChunkVoxels sampled = new ChunkVoxels();
            field.sample(key, sampled);
            sampledIn = request.number();
            if (previous == null || !previous.sameAs(sampled)) {
                changed = previous != null;
                voxels = sampled;
            }
        }
        boolean sidesSame = before != null && Arrays.equals(before.openSides, choice.openSides());
        int[] faces;
        boolean change = false;
        if (changed && showChange) {
            faces = meshers.get().mesh(key, voxels, previous, choice.openSides());
            change = true;
        } else if (before == null && showChange) {
            // New to the build (a change of box width here, or come into reach): it fades in.
            faces = meshers.get().mesh(key, voxels, NOTHING, choice.openSides());
            change = true;
        } else if (before == null || before.change || changed || !sidesSame) {
            faces = meshers.get().mesh(key, voxels, null, choice.openSides());
        } else {
            faces = before.faces;
        }
        Kept result = new Kept(voxels, faces, change, choice.openSides().clone(), stormy, overcast, request.fair(), request.levels(),
            sampledIn, thinning);
        return new Done(choice, result, changed || before == null || before.change);
    }

    private static boolean reachedBy(HorizonThinning thinning, ChunkKey key, LayeredField field) {
        double bodyReach = key.grid() == 0 ? field.fairFarthest() : 0.0;
        return thinning.reaches(key.grid(), key.minX(), key.minZ(), key.minX() + key.widthBlocks(), key.minZ() + key.widthBlocks(), bodyReach);
    }

    /**
     * How much sunlight gets through the clouds over each column, from the low grid's chunks (the
     * levels above are too thin to cast much): thicker cloud lets less through.
     */
    private static LayeredBuild.ShadowMap shadowMap(int originX, int originZ, Map<ChunkKey, Kept> chunks) {
        int size = LayeredBuild.ShadowMap.SIZE;
        int texel = LayeredBuild.ShadowMap.TEXEL;
        int cornerX = originX - size * texel / 2;
        int cornerZ = originZ - size * texel / 2;
        byte[] light = new byte[size * size];
        for (int z = 0; z < size; z++) {
            for (int x = 0; x < size; x++) {
                long cellX = Math.floorDiv(cornerX + x * texel + texel / 2, LOW_CELL);
                long cellZ = Math.floorDiv(cornerZ + z * texel + texel / 2, LOW_CELL);
                int steps = stepsOver(chunks, cellX, cellZ);
                double through = Math.exp(-steps * LayeredLevels.STEP * SHADOW_EXTINCTION);
                light[x + z * size] = (byte) Math.round(through * 255.0);
            }
        }
        return new LayeredBuild.ShadowMap(light, cornerX, cornerZ);
    }

    private static int stepsOver(Map<ChunkKey, Kept> chunks, long cellX, long cellZ) {
        for (int shift = 0; shift <= LayeredChunks.WIDEST_SHIFT; shift++) {
            long width = (long) ChunkKey.CELLS << shift;
            ChunkKey key = new ChunkKey(0, shift, (int) Math.floorDiv(cellX, width), (int) Math.floorDiv(cellZ, width));
            Kept chunk = chunks.get(key);
            if (chunk != null) {
                int x = (int) (Math.floorMod(cellX, width) >> shift);
                int z = (int) (Math.floorMod(cellZ, width) >> shift);
                int index = ChunkVoxels.index(x, z);
                return Long.bitCount(chunk.voxels.low[index]) + Long.bitCount(chunk.voxels.high[index]);
            }
        }
        return 0;
    }

    /** How many bodies are kept, for QA. */
    public int bodiesKept() {
        return bodies.kept();
    }

    /** The memory the kept bodies' columns take, in bytes, for the cost probe. */
    long bodyBytes() {
        return bodies.keptColumns() * Long.BYTES * 2;
    }
}
