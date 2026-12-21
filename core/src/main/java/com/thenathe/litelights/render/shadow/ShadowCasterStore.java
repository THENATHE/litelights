package com.thenathe.litelights.render.shadow;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.thenathe.litelights.LiteLightsClient;
import com.thenathe.litelights.render.timing.AbTiming;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jspecify.annotations.Nullable;

/**
 * Owns every section's shadow caster mesh: which sections need building, the worker threads that
 * build them, and where they end up in GPU memory ({@link CasterBufferPool}).
 *
 * <p>Sections are marked dirty by chunk loads and by every block change the level reports (with the
 * section across a face the block lies against). Light updates don't mark anything: they can't
 * change the casters (ClientLevelMixin). A rebuild whose mesh hashes the same as before (another
 * mod marking a section for its own reasons) is dropped without a shadow redraw: only a changed
 * hash is reported through {@link #nearestChangeWithin}.
 */
public final class ShadowCasterStore implements AutoCloseable {
    /**
     * Builds started per frame. Taking a section's snapshot copies up to seven block containers on
     * the client thread, so starting stops after this many sections or this much time, whichever
     * comes first.
     */
    private static final int MAX_BUILDS_PER_FRAME = 48;
    private static final long SNAPSHOT_BUDGET_NANOS = 500_000L;
    private static final int MAX_IN_FLIGHT = 192;
    private static final Direction[] DIRECTIONS = Direction.values();

    public record SectionCasters(long sectionKey, CasterBufferPool.Slot slot, int quadCount, long hash) {
        public GpuBuffer buffer() {
            return slot.buffer();
        }

        public int firstVertex() {
            return slot.firstVertex();
        }
    }

    /**
     * A worker's finished mesh and the generation its build started in. A level change between the
     * build's start and its collection makes it stale, and only the render thread decides that: a
     * check on the worker could pass just before the change and let the old level's mesh through.
     */
    private record Finished(CasterMesh mesh, long generation) {
    }

    /** Dirty sections picked at a time, nearest first; used over the next frames until stale. */
    private static final int NEAREST_LIMIT = 256;
    private static final int FRAMES_PER_PICK = 100;
    /** Sections marked far off (chunks arriving) are picked up at most this often once the last pick is used. */
    private static final int FRAMES_AFTER_MARKS = 10;
    /** A section marked within this of the last pick's camera (squared blocks) is picked at once. */
    private static final double NEAR_MARK_SQUARED = ShadowRedrawRules.NEAR_CHANGE_BLOCKS * ShadowRedrawRules.NEAR_CHANGE_BLOCKS;
    /** A/B switch: side B picks the nearest dirty sections afresh every frame, as before cpu-121. */
    public static final String PICK_EVERY_FRAME = "shadows.casters_pick_every_frame";
    private int candidatePosition;
    private int handledSincePick;
    private int framesSincePick;
    private double pickedAtX;
    private double pickedAtZ;
    private boolean nearMarked;
    private boolean markedSincePick;
    private final long[] nearestKeys = new long[NEAREST_LIMIT];
    private final double[] nearestDistances = new double[NEAREST_LIMIT];
    private final LongArrayList nearest = new LongArrayList(NEAREST_LIMIT);
    private final Long2ObjectMap<SectionCasters> built = new Long2ObjectOpenHashMap<>();
    /** Hashes of sections that were built but turned out empty, so an empty rebuild is no change either. */
    private final LongOpenHashSet builtEmpty = new LongOpenHashSet();
    private final LongOpenHashSet dirty = new LongOpenHashSet();
    private final LongOpenHashSet inFlight = new LongOpenHashSet();
    private final LongArrayList changed = new LongArrayList();
    private final Queue<Finished> finished = new ConcurrentLinkedQueue<>();
    private final ExecutorService workers;
    private final CasterArrayPool meshArrays = new CasterArrayPool();
    private final ThreadLocal<CasterMeshBuilder> builders = ThreadLocal.withInitial(() -> new CasterMeshBuilder(meshArrays));
    /**
     * The block containers copied during one {@link #update}, by section key. Sections started in
     * the same frame are mostly each other's neighbours (a chunk's whole column turns dirty at once),
     * so each section is copied once per frame and its copy shared by every snapshot that needs it.
     * Nothing changes the level during an update, and the copies are only ever read afterwards, so
     * sharing them between worker threads is safe. Cleared when the update ends.
     */
    private final Long2ObjectOpenHashMap<PalettedContainer<BlockState>> frameCopies = new Long2ObjectOpenHashMap<>();
    private final CasterBufferPool buffers;
    private @Nullable ClientLevel level;
    /** Counts level changes and releases; render thread only, handed to each build as it starts. */
    private long generation;
    private int pendingInRange;
    /** Set by {@link #nearestDirty}: every dirty section within range not already being built. */
    private int dirtyInRange;
    /** QA: while set, no mesh is taken in or started, so several sun map redraws see the very same casters. */
    private static volatile boolean frozenForQa;
    /** Diagnostics: rebuilds dropped because their geometry hash didn't change (light-only rebuilds). */
    private long unchangedRebuilds;

    public ShadowCasterStore() {
        this(CasterBufferPool.onGpu());
    }

    ShadowCasterStore(CasterBufferPool buffers) {
        this.buffers = buffers;
        int threads = Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() / 4));
        workers = Executors.newFixedThreadPool(threads, runnable -> {
            Thread thread = new Thread(runnable, "LiteLights shadow casters");
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            return thread;
        });
    }

    /** Drops everything when the level changes (joining a world, changing dimension). */
    public void setLevel(@Nullable ClientLevel newLevel) {
        if (newLevel == level) {
            return;
        }
        clear();
        level = newLevel;
    }

    /**
     * Frees the GPU memory of every mesh (shadows have been switched off for a while) and marks those
     * sections dirty, so they are built again once shadows are back on. Sections known to be empty
     * hold no memory and stay known; builds still running are dropped and their sections marked
     * dirty too. Chunks keep arriving and leaving meanwhile, which keeps the dirty set current.
     */
    public void releaseMeshes() {
        dirty.addAll(built.keySet());
        dirty.addAll(inFlight);
        generation++;
        buffers.clear();
        built.clear();
        inFlight.clear();
        changed.clear();
        finished.clear();
    }

    /** Rebuild everything, for example after a resource reload changed the block models. */
    public void invalidateAll() {
        dirty.addAll(built.keySet());
        dirty.addAll(builtEmpty);
    }

    public void markSectionDirty(int sectionX, int sectionY, int sectionZ) {
        long key = SectionPos.asLong(sectionX, sectionY, sectionZ);
        if (dirty.add(key)) {
            markedSincePick = true;
            if (distanceSquared(key, pickedAtX, pickedAtZ) <= NEAR_MARK_SQUARED) {
                nearMarked = true;
            }
        }
    }

    /**
     * A block changed: its section is built again, and so is the section across any section face
     * the block lies against, whose faces and culling toward it depend on it.
     */
    public void markBlockDirty(int blockX, int blockY, int blockZ) {
        int sectionX = SectionPos.blockToSectionCoord(blockX);
        int sectionY = SectionPos.blockToSectionCoord(blockY);
        int sectionZ = SectionPos.blockToSectionCoord(blockZ);
        markSectionDirty(sectionX, sectionY, sectionZ);
        markEdgeNeighbour(blockX & 15, sectionX, sectionY, sectionZ, 1, 0, 0);
        markEdgeNeighbour(blockY & 15, sectionX, sectionY, sectionZ, 0, 1, 0);
        markEdgeNeighbour(blockZ & 15, sectionX, sectionY, sectionZ, 0, 0, 1);
    }

    private void markEdgeNeighbour(int local, int sectionX, int sectionY, int sectionZ, int stepX, int stepY, int stepZ) {
        if (local == 0) {
            markSectionDirty(sectionX - stepX, sectionY - stepY, sectionZ - stepZ);
        } else if (local == 15) {
            markSectionDirty(sectionX + stepX, sectionY + stepY, sectionZ + stepZ);
        }
    }

    /**
     * A chunk arrived: build all its sections, and rebuild the sections next to it, whose faces
     * toward this chunk were exposed until now.
     */
    public void chunkLoaded(ClientLevel chunkLevel, int chunkX, int chunkZ) {
        // After a dimension change the first chunks arrive before the renderer's next frame has
        // seen the new level; switching here keeps them instead of dropping the spawn area's casters.
        setLevel(chunkLevel);
        int minSection = chunkLevel.getMinSectionY();
        int maxSection = chunkLevel.getMaxSectionY();
        for (int sectionY = minSection; sectionY <= maxSection; sectionY++) {
            markSectionDirty(chunkX, sectionY, chunkZ);
            markSectionDirty(chunkX - 1, sectionY, chunkZ);
            markSectionDirty(chunkX + 1, sectionY, chunkZ);
            markSectionDirty(chunkX, sectionY, chunkZ - 1);
            markSectionDirty(chunkX, sectionY, chunkZ + 1);
        }
    }

    public void chunkUnloaded(ClientLevel chunkLevel, int chunkX, int chunkZ) {
        if (chunkLevel != level) {
            return;
        }
        for (int sectionY = chunkLevel.getMinSectionY(); sectionY <= chunkLevel.getMaxSectionY(); sectionY++) {
            long key = SectionPos.asLong(chunkX, sectionY, chunkZ);
            dirty.remove(key);
            builtEmpty.remove(key);
            SectionCasters removed = built.remove(key);
            if (removed != null) {
                buffers.release(removed.slot());
                changed.add(key);
            }
        }
    }

    /**
     * Once per frame on the render thread: uploads finished meshes and starts new builds, nearest
     * to the camera first, for dirty sections within range of the shadow map.
     */
    public void update(double cameraX, double cameraZ, double range) {
        if (frozenForQa) {
            return;
        }
        buffers.endFrame();
        collectFinished();
        if (level == null || dirty.isEmpty()) {
            pendingInRange = inFlight.size();
            return;
        }
        if (inFlight.size() >= MAX_IN_FLIGHT) {
            // The workers are full: nothing can start, so there is no need to look for what is nearest.
            return;
        }
        BlockStateModelSet models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        // Only the nearest few dirty sections can start this frame, so pick those instead of sorting
        // everything that is dirty (thousands while chunks stream in); and keep the pick for the next
        // frames rather than walk the whole set again each frame (see candidatesStale).
        if (candidatesStale(cameraX, cameraZ) || AbTiming.flipped(PICK_EVERY_FRAME)) {
            nearestDirty(cameraX, cameraZ, (range + 16.0) * (range + 16.0));
            candidatePosition = 0;
            handledSincePick = 0;
            framesSincePick = 0;
            pickedAtX = cameraX;
            pickedAtZ = cameraZ;
            nearMarked = false;
            markedSincePick = false;
        }
        framesSincePick++;
        int started = 0;
        long deadline = System.nanoTime() + SNAPSHOT_BUDGET_NANOS;
        try {
            while (candidatePosition < nearest.size() && started < MAX_BUILDS_PER_FRAME && inFlight.size() < MAX_IN_FLIGHT
                && System.nanoTime() < deadline) {
                long key = nearest.getLong(candidatePosition++);
                if (inFlight.contains(key) || !dirty.remove(key)) {
                    // Being built (it stays marked, for the next pick) or built since it was picked.
                    continue;
                }
                handledSincePick++;
                SectionSnapshot snapshot = snapshot(level, key);
                if (snapshot == null) {
                    accept(CasterMesh.empty(key));
                    continue;
                }
                inFlight.add(key);
                started++;
                long buildGeneration = generation;
                ClientLevel buildLevel = level;
                workers.execute(() -> build(snapshot, models, buildLevel, buildGeneration));
            }
        } finally {
            frameCopies.clear();
        }
        // Sections marked since the pick aren't counted yet; one is enough to say something is waiting.
        int waiting = Math.max(0, dirtyInRange - handledSincePick);
        pendingInRange = Math.max(waiting, markedSincePick ? 1 : 0) + inFlight.size();
    }

    /**
     * Whether the nearest dirty sections should be picked again: all of the last pick was used and
     * there is more to pick, a section near the camera was marked (the player building), the camera
     * moved a section's width, or a second has gone by at a hundred frames a second.
     */
    private boolean candidatesStale(double cameraX, double cameraZ) {
        if (nearMarked || framesSincePick >= FRAMES_PER_PICK) {
            return true;
        }
        // Used up: pick again only if more were in range than were picked, or more were marked since.
        // Dirty sections out of range (often thousands) aren't walked again for nothing every frame.
        if (candidatePosition >= nearest.size()
            && (dirtyInRange > nearest.size() || markedSincePick && framesSincePick >= FRAMES_AFTER_MARKS)) {
            return true;
        }
        double dx = cameraX - pickedAtX;
        double dz = cameraZ - pickedAtZ;
        return dx * dx + dz * dz > 16.0 * 16.0;
    }

    /**
     * Up to {@link #NEAREST_LIMIT} dirty sections within range, nearest first, skipping ones already
     * being built, and how many there are in all ({@link #dirtyInRange}): one pass over the dirty
     * set for both. Render thread only: the result reuses the same arrays every frame.
     */
    LongArrayList nearestDirty(double cameraX, double cameraZ, double rangeSquared) {
        int limit = NEAREST_LIMIT;
        long[] keys = nearestKeys;
        double[] distances = nearestDistances;
        int count = 0;
        int inRange = 0;
        LongIterator iterator = dirty.iterator();
        while (iterator.hasNext()) {
            long key = iterator.nextLong();
            double distance = distanceSquared(key, cameraX, cameraZ);
            if (distance > rangeSquared) {
                // A chunk that isn't loaded (beside one that was, never loaded itself) has nothing to
                // build, and its arrival marks it again; kept, such marks pile up wherever the player
                // has been.
                if (level != null && !level.getChunkSource().hasChunk(SectionPos.x(key), SectionPos.z(key))) {
                    iterator.remove();
                }
                continue;
            }
            if (inFlight.contains(key)) {
                continue;
            }
            inRange++;
            if (count == limit && distance >= distances[count - 1]) {
                continue;
            }
            // The kept ones are in order: find where this one goes, and move the farther ones up one.
            int position = insertionPoint(distances, count, distance);
            int moving = (count == limit ? limit - 1 : count) - position;
            System.arraycopy(keys, position, keys, position + 1, moving);
            System.arraycopy(distances, position, distances, position + 1, moving);
            keys[position] = key;
            distances[position] = distance;
            if (count < limit) {
                count++;
            }
        }
        nearest.clear();
        nearest.addElements(0, keys, 0, count);
        dirtyInRange = inRange;
        return nearest;
    }

    /** The first place among the first {@code count} sorted distances past {@code distance}, so equal ones keep their order. */
    private static int insertionPoint(double[] distances, int count, double distance) {
        int low = 0;
        int high = count;
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (distances[middle] > distance) {
                high = middle;
            } else {
                low = middle + 1;
            }
        }
        return low;
    }

    private static double distanceSquared(long key, double cameraX, double cameraZ) {
        double dx = SectionPos.sectionToBlockCoord(SectionPos.x(key)) + 8.0 - cameraX;
        double dz = SectionPos.sectionToBlockCoord(SectionPos.z(key)) + 8.0 - cameraZ;
        return dx * dx + dz * dz;
    }

    /** {@code buildLevel} is only for asking Joinery what shares a block space; the blocks come from the snapshot. */
    private void build(SectionSnapshot snapshot, BlockStateModelSet models, ClientLevel buildLevel, long buildGeneration) {
        CasterMesh mesh;
        try {
            mesh = builders.get().build(snapshot, models, buildLevel);
        } catch (Throwable error) {
            LiteLightsClient.LOG.warn("Couldn't build shadow casters for section {}", SectionPos.of(snapshot.sectionKey()), error);
            mesh = CasterMesh.empty(snapshot.sectionKey());
        }
        finishedBuild(mesh, buildGeneration);
    }

    /** A worker hands over a mesh built for {@code buildGeneration}; any thread. */
    void finishedBuild(CasterMesh mesh, long buildGeneration) {
        finished.add(new Finished(mesh, buildGeneration));
    }

    @SuppressWarnings("unchecked")
    private @Nullable SectionSnapshot snapshot(ClientLevel level, long key) {
        int sectionX = SectionPos.x(key);
        int sectionY = SectionPos.y(key);
        int sectionZ = SectionPos.z(key);
        PalettedContainer<BlockState> states = copyForThisFrame(level, sectionX, sectionY, sectionZ);
        if (states == null) {
            return null;
        }
        PalettedContainer<BlockState>[] neighbours = new PalettedContainer[DIRECTIONS.length];
        for (Direction direction : DIRECTIONS) {
            neighbours[direction.ordinal()] = copyForThisFrame(level,
                sectionX + direction.getStepX(), sectionY + direction.getStepY(), sectionZ + direction.getStepZ());
        }
        return new SectionSnapshot(key, states, neighbours);
    }

    /** The section's blocks, copied at most once per update (see {@link #frameCopies}). */
    private @Nullable PalettedContainer<BlockState> copyForThisFrame(ClientLevel level, int sectionX, int sectionY, int sectionZ) {
        long key = SectionPos.asLong(sectionX, sectionY, sectionZ);
        PalettedContainer<BlockState> copy = frameCopies.get(key);
        if (copy == null) {
            // Sections without blocks aren't kept: finding that out again costs no copy.
            copy = copySection(level, sectionX, sectionY, sectionZ);
            if (copy != null) {
                frameCopies.put(key, copy);
            }
        }
        return copy;
    }

    private static @Nullable PalettedContainer<BlockState> copySection(ClientLevel level, int sectionX, int sectionY, int sectionZ) {
        if (sectionY < level.getMinSectionY() || sectionY > level.getMaxSectionY()) {
            return null;
        }
        LevelChunk chunk = level.getChunkSource().getChunk(sectionX, sectionZ, ChunkStatus.FULL, false);
        if (chunk == null) {
            return null;
        }
        LevelChunkSection section = chunk.getSection(level.getSectionIndexFromSectionY(sectionY));
        if (section.hasOnlyAir()) {
            return null;
        }
        return section.getStates().copy();
    }

    /** Render thread: keeps the meshes built for the current level and drops the rest. */
    void collectFinished() {
        Finished entry;
        while ((entry = finished.poll()) != null) {
            if (entry.generation() != generation) {
                // Built for a level (or a release) that is gone. Its section may already be in
                // flight again for the new one, so it mustn't touch that build's entry either.
                meshArrays.give(entry.mesh().vertices());
                continue;
            }
            inFlight.remove(entry.mesh().sectionKey());
            accept(entry.mesh());
        }
    }

    /** Whether a section is waiting to be built, for the tests. */
    boolean isDirtyForTests(long key) {
        return dirty.contains(key);
    }

    /** Sections waiting to be built, for the tests. */
    int dirtyCount() {
        return dirty.size();
    }

    /** The current generation, for the tests (builds started now carry it). */
    long generation() {
        return generation;
    }

    /** Keeps a freshly built mesh, and reports it as changed only if its geometry differs. */
    private void accept(CasterMesh mesh) {
        long key = mesh.sectionKey();
        SectionCasters previous = built.get(key);
        if (mesh.isEmpty()) {
            if (previous != null) {
                built.remove(key);
                buffers.release(previous.slot());
                changed.add(key);
            }
            builtEmpty.add(key);
            return;
        }
        builtEmpty.remove(key);
        if (previous != null && previous.hash() == mesh.hash() && previous.quadCount() == mesh.quadCount()) {
            unchangedRebuilds++;
            meshArrays.give(mesh.vertices());
            return;
        }
        // The vertices are copied out during the store, so their array can go back to the workers.
        built.put(key, new SectionCasters(key, buffers.store(mesh.vertices(), mesh.byteCount()), mesh.quadCount(), mesh.hash()));
        meshArrays.give(mesh.vertices());
        if (previous != null) {
            buffers.release(previous.slot());
        }
        changed.add(key);
    }

    /**
     * The horizontal distance from (x, z) to the nearest section that changed geometry since the
     * last {@link #clearChanges}, among those within the given square; infinity if none did.
     * Changes outside the square can't affect a map that covers it.
     */
    public double nearestChangeWithin(double centerX, double centerZ, double radius, double fromX, double fromZ) {
        return nearestChangeWithin(changed, centerX, centerZ, radius, fromX, fromZ);
    }

    /** {@link #nearestChangeWithin} over a list of section keys; static for the tests. */
    static double nearestChangeWithin(LongArrayList changed, double centerX, double centerZ, double radius, double fromX, double fromZ) {
        double nearest = Double.POSITIVE_INFINITY;
        double nearestSquared = Double.POSITIVE_INFINITY;
        for (int i = 0; i < changed.size(); i++) {
            long key = changed.getLong(i);
            double x = SectionPos.sectionToBlockCoord(SectionPos.x(key)) + 8.0;
            double z = SectionPos.sectionToBlockCoord(SectionPos.z(key)) + 8.0;
            if (Math.abs(x - centerX) <= radius + 8.0 && Math.abs(z - centerZ) <= radius + 8.0) {
                double dx = x - fromX;
                double dz = z - fromZ;
                double squared = dx * dx + dz * dz;
                // Math.hypot is slow and this list holds thousands of sections while chunks stream
                // in, so a section clearly further than the nearest so far isn't measured. The
                // margin is far wider than the rounding of either calculation, so a skipped one
                // could never have been the nearest: the result is exactly what measuring all gives.
                if (squared <= nearestSquared * (1.0 + 1.0e-9)) {
                    double distance = Math.hypot(dx, dz);
                    if (distance < nearest) {
                        nearest = distance;
                        nearestSquared = squared;
                    }
                }
            }
        }
        return nearest;
    }

    /** QA: holds the casters as they are (true) or lets them change again (false). */
    public static void freezeForQa(boolean frozen) {
        frozenForQa = frozen;
    }

    public void clearChanges() {
        changed.clear();
    }

    public @Nullable SectionCasters get(long sectionKey) {
        return built.get(sectionKey);
    }

    public void forEachBuilt(Consumer<SectionCasters> consumer) {
        for (SectionCasters casters : built.values()) {
            consumer.accept(casters);
        }
    }

    /** GPU memory the caster meshes take: buffers, bytes reserved, bytes holding geometry. */
    public record Memory(int buffers, long reservedBytes, long usedBytes) {
    }

    public Memory memory() {
        return new Memory(buffers.pageCount(), buffers.reservedBytes(), buffers.usedBytes());
    }

    public long unchangedRebuilds() {
        return unchangedRebuilds;
    }

    public int builtCount() {
        return built.size();
    }

    /** Sections near enough to matter that are still waiting to be built, as of the last update. */
    public int pendingInRange() {
        return pendingInRange;
    }

    void clear() {
        generation++;
        buffers.clear();
        built.clear();
        builtEmpty.clear();
        dirty.clear();
        inFlight.clear();
        changed.clear();
        finished.clear();
    }

    @Override
    public void close() {
        clear();
        workers.shutdownNow();
    }
}
