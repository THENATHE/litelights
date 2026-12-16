package com.thenathe.litelights.render.feature.farterrain.land;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.thenathe.litelights.api.CameraView;
import com.thenathe.litelights.api.LiteLightsApi;
import com.thenathe.litelights.api.LiteLightsMod;
import com.thenathe.litelights.api.NearTerrain;
import com.thenathe.litelights.api.WorldIdentity;
import com.thenathe.litelights.render.feature.farterrain.seed.PredictionInputs;
import it.unimi.dsi.fastutil.booleans.BooleanArrayList;
import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.data.AtlasIds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/**
 * Far terrain for one world and dimension while it is open: its store and the threads that fill it
 * (FarLandStorage) and mesh it, the meshes on the GPU, the seam with the near terrain and each
 * frame's draws. Made when far terrain is on and a level is open; closed (written to disk, threads
 * stopped, video memory freed) when either goes. Its methods run on the client thread.
 */
final class FarLandSession implements AutoCloseable {
    /** A chunk is copied this long after it arrived, so its light has come in too. */
    private static final long LOAD_SETTLE_MILLIS = 1500L;
    /** And this long after its last block change, so a building player's work is copied once. */
    private static final long CHANGE_SETTLE_MILLIS = 3000L;
    /**
     * A chunk loaded this long has surely had its beacons checked by the game (every 80 ticks, on
     * the client's clock), so one unlit there is unlit (FarBeacons). Generous: 6 s put out lit
     * beacons on a busy machine (far-ideas-130), and a beam left on a while is the smaller fault.
     */
    private static final long BEACON_SETTLE_MILLIS = 30_000L;
    private static final int COPIES_PER_TICK = 48;
    /**
     * No new copy of a loaded chunk is made while this many wait for the store (fast flight, a slow
     * disk): each holds a chunk's blocks and light, 50 to 150 KB. They stay due and are copied once
     * the store catches up; a chunk unloading is copied whatever the queue.
     */
    static final int MAX_WAITING_COPIES = 256;
    private static final int MESH_REQUESTS_PER_FRAME = 24;
    private static final long UPLOAD_BYTES_PER_FRAME = 8L << 20;
    /** A mesh nobody wanted for this long gives its video memory back. */
    private static final long UNWANTED_MILLIS = 15_000L;
    /** A gap between frames this long is a pause in drawing, which doesn't age the meshes (holdMeshesOverPause). */
    private static final long PAUSE_HELD_MILLIS = 1000L;
    /**
     * A tile that is drawn waits this long after its last change before it is meshed again, so land
     * filling in chunk by chunk is meshed once rather than once per chunk.
     */
    private static final long REMESH_SETTLE_MILLIS = 1500L;
    /**
     * A tile the near terrain covers whole waits this long after a change instead: chunks keep
     * arriving under it while the player stands there, and it is only drawn once they leave.
     */
    private static final long COVERED_SETTLE_MILLIS = 5000L;
    /** Lights are drawn while daylight (FrameAccess.daylight) is under this. */
    private static final float LIGHTS_DAYLIGHT = 0.98f;
    /**
     * When a tile takes over its ground from its parent or its children (or from nothing), it
     * dithers in over this long while what it replaces dithers out, so a level swap doesn't pop.
     */
    private static final long SWAP_FADE_MILLIS = 250L;
    /** How many sections down under water the seam looks for the bed the near terrain must have drawn. */
    private static final int BED_SECTIONS = 4;
    /** The camera moving this far chooses the tiles again; a tile splits from 128 blocks off at the least, so a few blocks early or late never shows. */
    private static final double RECHOOSE_BLOCKS = 8.0;
    /**
     * With nothing wanted, settling or fading, the tiles are chosen again this often at the least (a
     * still camera): under the two seconds after which a full video memory may let a mesh go
     * (allocate), so a chosen tile's mesh is never one of those.
     */
    private static final long IDLE_RECHOOSE_MILLIS = 1000L;
    /** New meshes choose the tiles again at most this often, not every frame while land fills in... */
    private static final long DIRTY_RECHOOSE_MILLIS = 100L;
    /** ...nor more often than 40 times as long as a choice takes (about 2.5 % of the time on it)... */
    private static final double DIRTY_RECHOOSE_PER_MILLI = 40.0;
    /** ...but at least twice a second. */
    private static final long DIRTY_RECHOOSE_MAX_MILLIS = 500L;
    /** Chunks past the render distance the seam mask clears each frame, as far as the camera may move in one. */
    private static final int SEAM_RING = 3;
    private static final int FADE_IN = 1;
    private static final int FADE_OUT = 2;

    private record MeshResult(long key, long revision, int generation, @Nullable FarMesh mesh, int minY) {
    }

    /** A mesh wanted in the last walk, and how soon (lowest first). */
    private record Wanted(long key, double priority) {
    }

    private static final class MeshEntry {
        final long revision;
        final int generation;
        final FarGpu.@Nullable Slot slot;
        final int[] firstQuad;
        final int[] quadCount;
        final int lowestY;
        final int highestY;
        /** The appearances its quads show, for marking animated sprites with Sodium; null without Sodium. */
        final int @Nullable [] appearanceIds;
        boolean stale;
        long wantedAt;

        MeshEntry(long revision, int generation, FarGpu.@Nullable Slot slot, int[] firstQuad, int[] quadCount, int lowestY, int highestY,
                  int @Nullable [] appearanceIds) {
            this.revision = revision;
            this.generation = generation;
            this.slot = slot;
            this.firstQuad = firstQuad;
            this.quadCount = quadCount;
            this.lowestY = lowestY;
            this.highestY = highestY;
            this.appearanceIds = appearanceIds;
        }
    }

    /** A tile chosen for its ground, and its distance when it was chosen (for drawing near to far). */
    private record Chosen(long key, MeshEntry entry, double distance) {
    }

    private final WorldIdentity world;
    private final FarStore store;
    /** Visited land with seed generation's predictions where nothing was visited (LandView). */
    private final LandView land;
    private @Nullable PredictedLand predicted;
    /** Closes and deletes predictions one after another; a prediction opens once it is done with the last. */
    private final StoreCloser closer = new StoreCloser();
    /** How long closing the session waits for the workers and for {@link #closer}. */
    private static final long CLOSE_WAIT_SECONDS = 20L;
    private final BlockPalette palette;
    private final FarAppearances appearances = new FarAppearances();
    private final AnimatedFarSprites animatedSprites = new AnimatedFarSprites();
    private boolean spritesMarkedThisFrame;
    private final BlockLooks looks;
    private final FarLandStorage storage;
    /** The single-player world's saved chunks being read into far land, null when not. */
    private volatile @Nullable SavedLand savedLand;
    private boolean savedLandStarted;
    private final Thread storageThread;
    private final ThreadPoolExecutor meshPool;
    private final boolean skyLight;
    /** No far light from below this height: the sea level where there is sky light (DECISIONS, seedgen-speed-115). */
    private final int lightFloorY;
    /** Grass on all sides, as the meshes being made now draw it; a change meshes everything again. */
    private volatile boolean grassSides;
    private final int minY;
    private final int worldHeight;
    private final ConcurrentLinkedQueue<MeshResult> results = new ConcurrentLinkedQueue<>();
    private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();
    private final Map<Long, Long> copyDue = new HashMap<>();
    /** When each loaded chunk arrived, for its beacons (BEACON_SETTLE_MILLIS). */
    private final Map<Long, Long> loadedAt = new HashMap<>();
    /** Ticks no copy was made because the store's queue was full (MAX_WAITING_COPIES). */
    private long copiesHeldTicks;
    private final Long2ObjectOpenHashMap<MeshEntry> meshes = new Long2ObjectOpenHashMap<>();
    /** Replaced meshes' room on the GPU, let go once the tiles are chosen again and nothing draws them. */
    private final List<FarGpu.Slot> releaseAfterChoosing = new ArrayList<>();
    /** The seam's facts per chunk column near the camera (columnFacts), by chunkKey. Render thread only. */
    private final Long2ObjectOpenHashMap<ColumnFacts> columnFacts = new Long2ObjectOpenHashMap<>();
    /** When each tile last changed (its own data or a neighbour's edge), for {@link #REMESH_SETTLE_MILLIS}. */
    private final Map<Long, Long> changedAt = new HashMap<>();
    private final FarGpu gpu = new FarGpu();
    private final SeamCoverage seam = new SeamCoverage();
    private final FarSelection selection = new FarSelection();
    private final FrustumIntersection frustum = new FrustumIntersection();
    /**
     * The tiles chosen for their ground, nearest first. Choosing walks the tile tree and asks for
     * meshes, so it runs only when the camera has moved {@link #RECHOOSE_BLOCKS}, a mesh arrived or
     * went, or, while meshes are wanted or tiles are settling, a quarter of a second has passed
     * ({@link #IDLE_RECHOOSE_MILLIS} once all is done); each frame only tests the chosen against the view.
     */
    private final List<Chosen> chosen = new ArrayList<>();
    /** Walks the tile tree off the render thread, one at a time (startChoice). */
    private final ExecutorService chooser = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "LiteLights far terrain chooser");
        thread.setDaemon(true);
        return thread;
    });
    private @Nullable CompletableFuture<Choice> choosing;
    private boolean chosenDirty = true;
    private long chosenAt;
    private double chosenX;
    private double chosenY;
    private double chosenZ;
    private int drawnTiles;
    /**
     * What the draw lists were built for: kept from frame to frame while the camera, its view, the
     * tiles chosen, the seam and the switches are as they were and no tile is fading, so a still
     * camera builds them once (far-perf-120).
     */
    private boolean listsValid;
    /** How long choosing the tiles takes, in milliseconds, smoothed. */
    private double chooseMillis;
    private boolean listsRechosen;
    private double listsX;
    private double listsY;
    private double listsZ;
    private final Matrix4f listsView = new Matrix4f();
    private long listsSeamVersion = -1L;
    private int listsSwitches;
    private long listsFadingUntil;
    /** The tiles chosen last time and this time, and since when (for the swap fade). */
    private Long2LongOpenHashMap chosenBefore = new Long2LongOpenHashMap();
    private Long2LongOpenHashMap chosenNow = new Long2LongOpenHashMap();
    /** Tiles no longer chosen, drawn dithering out until their replacement has faded in. */
    private final Long2LongOpenHashMap fadingOut = new Long2LongOpenHashMap();
    private final FarDrawList openDraws = new FarDrawList();
    private final FarDrawList seamDraws = new FarDrawList();
    /** Plants' cards, drawn only on full-detail tiles within the Detail distance. */
    private final FarDrawList cardDraws = new FarDrawList();
    /** The water, drawn after everything opaque. */
    private final FarDrawList waterDraws = new FarDrawList();
    /** The lights' points, drawn after the water while it is dark. */
    private final FarDrawList lightDraws = new FarDrawList();
    private float cardDistance;
    private boolean cardsShown;
    private boolean waterShown;
    private boolean lightsShown;
    private final AtomicLong meshesBuilt = new AtomicLong();
    private final AtomicLong meshMillis = new AtomicLong();
    private final AtomicInteger generation = new AtomicInteger();
    private final long openedAt = System.nanoTime();
    private final long openedMillis = System.currentTimeMillis();
    private long firstDrawnAt;
    private long settledAt;
    private int seamCursor;
    private int seamCentreX = Integer.MIN_VALUE / 2;
    private int seamCentreZ = Integer.MIN_VALUE / 2;
    private int seamRadius = -1;
    private int meshRequests;
    /** The meshes the last walk wanted, sorted before they go to the workers: in view and nearest first. */
    private final List<Wanted> wanted = new ArrayList<>();
    /** How many of {@link #wanted} have gone to the workers (or were found done) since the walk. */
    private int wantedSent;
    private final LongOpenHashSet wantedKeys = new LongOpenHashSet();
    /** Every tile meshed since the session opened, for how often a tile is meshed. */
    private final LongOpenHashSet meshedTiles = new LongOpenHashSet();
    private int standIns;
    private int standInsAwaitingData;
    /** Tiles near the camera not yet at their level, at the last walk (FarSelection.nearPending), less those the near terrain covers. */
    private int nearPending;
    /** The tiles {@link #nearPending} counts, for QA. */
    private final LongArrayList heldFor = new LongArrayList();
    /** How far from the camera a jump's hold waits for the land to be at its level, in blocks (JumpHold.REACH_PAST_NEAR past the render distance). */
    private double holdReach;
    /** Far land held back after a jump until the land round the camera is at its level. */
    private final JumpHold jumpHold = new JumpHold();
    private long completeAt;
    private boolean memoryFull;
    private int atlasGeneration;
    private long lastEviction;
    /** When {@link #frame} last ran, to tell a pause in drawing (far terrain switched off for a while) from meshes going unwanted. */
    private long lastFrameMillis;
    private @Nullable String meshProblem;
    private long memoryFullAt;
    /** Meshes let go to make room for new ones (allocate), for QA. */
    private long meshesLetGo;
    private boolean deleteOnClose;

    FarLandSession(WorldIdentity world, ClientLevel level, int meshThreads) {
        this.world = world;
        this.store = new FarStore(world.dataFolder().resolve("far").resolve(folderName(world.dimension())));
        this.palette = new BlockPalette(store.blocks(), store.biomes(), level);
        this.looks = new BlockLooks(palette, appearances);
        this.land = new LandView(store, looks);
        this.skyLight = level.dimensionType().hasSkyLight();
        this.lightFloorY = skyLight ? level.getSeaLevel() : FarMesher.NO_LIGHT_FLOOR;
        this.minY = level.getMinY();
        this.worldHeight = level.getHeight();
        this.storage = new FarLandStorage(store, palette, looks, skyLight, minY, worldHeight);
        this.storageThread = new Thread(storage, "LiteLights far terrain store");
        storageThread.setDaemon(true);
        storageThread.setPriority(Thread.NORM_PRIORITY - 2);
        storageThread.start();
        AtomicInteger threadNumber = new AtomicInteger();
        this.meshPool = new ThreadPoolExecutor(meshThreads, meshThreads, 30, TimeUnit.SECONDS, new PriorityBlockingQueue<>(), runnable -> {
            Thread thread = new Thread(runnable, "LiteLights far terrain mesher " + threadNumber.incrementAndGet());
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY - 2);
            return thread;
        });
    }

    /** "minecraft:overworld" becomes "minecraft_overworld". */
    static String folderName(String dimension) {
        return dimension.replace(':', '_').replace('/', '_');
    }

    WorldIdentity world() {
        return world;
    }

    String dimension() {
        return world.dimension();
    }

    // --- Ingest (client thread) ---

    void chunkLoaded(int chunkX, int chunkZ) {
        copyDue.put(chunkKey(chunkX, chunkZ), System.currentTimeMillis() + LOAD_SETTLE_MILLIS);
        loadedAt.put(chunkKey(chunkX, chunkZ), System.currentTimeMillis());
        columnFacts.remove(chunkKey(chunkX, chunkZ));
    }

    void blockChanged(int chunkX, int chunkZ) {
        copyDue.put(chunkKey(chunkX, chunkZ), System.currentTimeMillis() + CHANGE_SETTLE_MILLIS);
        columnFacts.remove(chunkKey(chunkX, chunkZ));
    }

    /** A chunk going away with a copy still due is copied now, while it is there. */
    void chunkUnloading(ClientLevel level, LevelChunk chunk) {
        columnFacts.remove(chunkKey(chunk.getPos().x(), chunk.getPos().z()));
        if (copyDue.remove(chunkKey(chunk.getPos().x(), chunk.getPos().z())) != null) {
            storage.submit(ChunkCopy.take(level, chunk));
        }
        noteBeacons(chunk, loadedAt.remove(chunkKey(chunk.getPos().x(), chunk.getPos().z())));
    }

    private void noteBeacons(LevelChunk chunk, @Nullable Long arrived) {
        boolean settled = arrived != null && System.currentTimeMillis() - arrived >= BEACON_SETTLE_MILLIS;
        storage.beacons().chunkSeen(chunk.getPos().x(), chunk.getPos().z(), FarBeacons.in(chunk), settled);
    }

    /** Every chunk the client holds now, for far terrain switched on in a world already open. */
    void noticeLoadedChunks(ClientLevel level, int centreX, int centreZ, int radius) {
        for (int z = centreZ - radius; z <= centreZ + radius; z++) {
            for (int x = centreX - radius; x <= centreX + radius; x++) {
                if (level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) != null) {
                    chunkLoaded(x, z);
                }
            }
        }
    }

    /** Copies the chunks whose wait is over, a few each tick. */
    void tick(ClientLevel level) {
        if (copyDue.isEmpty()) {
            return;
        }
        int allowed = copiesAllowed(storage.copiesWaiting());
        if (allowed == 0) {
            copiesHeldTicks++;
            return;
        }
        long now = System.currentTimeMillis();
        int copied = 0;
        Iterator<Map.Entry<Long, Long>> due = copyDue.entrySet().iterator();
        while (due.hasNext() && copied < allowed) {
            Map.Entry<Long, Long> entry = due.next();
            if (entry.getValue() > now) {
                continue;
            }
            due.remove();
            int chunkX = (int) (entry.getKey() >> 32);
            int chunkZ = (int) (long) entry.getKey();
            LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
            if (chunk != null) {
                storage.submit(ChunkCopy.take(level, chunk));
                noteBeacons(chunk, loadedAt.get(entry.getKey()));
                copied++;
            }
        }
    }

    /** How many loaded chunks a tick may copy with this many copies waiting for the store. */
    static int copiesAllowed(int waiting) {
        return Math.max(0, Math.min(COPIES_PER_TICK, MAX_WAITING_COPIES - waiting));
    }

    private static long chunkKey(int chunkX, int chunkZ) {
        return (long) chunkX << 32 | (chunkZ & 0xFFFFFFFFL);
    }

    // --- Each frame (render thread) ---

    /**
     * Takes in finished meshes, follows the near terrain's seam and picks this frame's draws.
     * Returns whether anything is drawn.
     */
    boolean frame(CameraView camera, NearTerrain near, FarLandSettings settings, ClientLevel level) {
        if (!storage.opened()) {
            return false;
        }
        long now = System.currentTimeMillis();
        holdMeshesOverPause(now);
        Long changed;
        PredictedLand guessing = predicted;
        while ((changed = storage.pollChanged()) != null) {
            tileChanged(changed, now);
            if (guessing != null) {
                guessing.visitedChanged(changed);
            }
        }
        if (guessing != null) {
            while ((changed = guessing.pollChanged()) != null) {
                tileChanged(changed, now);
            }
        }
        if (settings.grassSides.on() != grassSides) {
            grassSides = settings.grassSides.on();
            generation.incrementAndGet();
            chosenDirty = true;
        }
        takeResults(settings);
        topUpMeshes(now);
        updateSeam(camera, near, level, now);
        select(camera, settings, near, now);
        if (now - lastEviction > 1000L) {
            lastEviction = now;
            evictUnwanted(now - UNWANTED_MILLIS);
            changedAt.values().removeIf(at -> now - at > COVERED_SETTLE_MILLIS);
        }
        gpu.endFrame();
        boolean drawing = !openDraws.isEmpty() || !seamDraws.isEmpty() || !cardDraws.isEmpty() || !waterDraws.isEmpty() || !lightDraws.isEmpty();
        if (drawing && firstDrawnAt == 0) {
            firstDrawnAt = System.nanoTime();
        }
        if (settledAt == 0 && firstDrawnAt != 0 && inFlight.isEmpty() && meshRequests == 0 && storage.queued() == 0) {
            settledAt = System.nanoTime();
        }
        if (completeAt == 0 && firstDrawnAt != 0 && standIns == 0 && inFlight.isEmpty() && meshRequests == 0) {
            completeAt = System.nanoTime();
        }
        return drawing;
    }

    /**
     * Moves every mesh's last wanted time on by a pause in drawing, so meshes wanted when far
     * terrain was switched off still count as wanted when it comes back on within the minute, and
     * a full video memory budget doesn't let go of the land just being drawn again.
     */
    private void holdMeshesOverPause(long now) {
        long paused = lastFrameMillis == 0 ? 0 : now - lastFrameMillis;
        lastFrameMillis = now;
        if (paused < PAUSE_HELD_MILLIS) {
            return;
        }
        for (MeshEntry entry : meshes.values()) {
            entry.wantedAt += paused;
        }
    }

    private void tileChanged(long key, long now) {
        changedAt.put(key, now);
        chosenDirty = true;
        MeshEntry entry = meshes.get(key);
        if (entry != null) {
            entry.stale = true;
        }
    }

    // --- Seed generation (client thread) ---

    /**
     * Starts predicting land from the seed beside the visited land, kept under {@code identity}
     * (the seed and the generation's fingerprint, hashed), and shows it where nothing was visited.
     * Any other prediction for this dimension, made with another seed or other mods, is deleted.
     */
    void startPredictions(PredictionInputs inputs, String identity, ClientLevel level) {
        stopPredictions();
        Path folder = predictionsFolder().resolve(identity);
        closer.then(() -> deleteOtherPredictions(identity));
        predicted = new PredictedLand(folder, store, palette, looks, level, inputs, meshPool, minY, worldHeight, closer.done());
        land.predictions(predicted);
    }

    /** Stops predicting and stops showing predictions; what was predicted stays on disk. */
    void stopPredictions() {
        PredictedLand open = predicted;
        if (open == null) {
            return;
        }
        predicted = null;
        open.stop();
        land.predictions(null);
        // Every tile is meshed again from visited land alone.
        generation.incrementAndGet();
        chosenDirty = true;
        // Its tasks still queued return at once; those running finish and are written, then the
        // store is written to disk, before any prediction opens again.
        closer.then(open::close);
    }

    /**
     * Stops predicting and deletes every prediction kept for this dimension (Clear predicted land).
     * Seed generation starts again only once the deletion is done ({@link #clearingPredictions}):
     * a new prediction opened while it ran would lose its files to it.
     */
    void clearPredictions() {
        PredictedLand open = predicted;
        predicted = null;
        land.predictions(null);
        generation.incrementAndGet();
        chosenDirty = true;
        if (open != null) {
            open.stop();
        }
        closer.then(() -> {
            if (open != null) {
                open.delete();
            }
            deleteOtherPredictions("");
        });
    }

    /** Whether a prediction is still being closed or deleted (seed generation waits for it before starting again). */
    boolean clearingPredictions() {
        return closer.busy();
    }

    /**
     * Once a frame while predicting: the next work, paced by the integrated server's tick
     * ({@code serverTickMillis}, or -1); {@code nearDistance} is how far the near terrain reaches,
     * {@code slowFrames} whether the frame rate is under Keep refining's pause floor.
     */
    void planPredictions(CameraView camera, FarLandSettings settings, double nearDistance, double serverTickMillis, boolean slowFrames) {
        PredictedLand open = predicted;
        if (open != null) {
            PredictedLand.Refining refining = refiningOn(settings)
                ? new PredictedLand.Refining(settings.refinePasses.get().passes, settings.refineImpact.get().workers(open.maxWorkers()), slowFrames,
                    settings.refineFeatures.on())
                : null;
            open.plan(camera.x(), camera.z(), settings.distance.get().blocks, settings.firstFill.get().blocks, settings.detail.get().levelDistance,
                nearDistance, serverTickMillis, System.currentTimeMillis(), refining);
        }
    }

    private static boolean refiningOn(FarLandSettings settings) {
        return settings.seedGeneration.on() && settings.refining.on();
    }

    /** The level distance tiles are chosen by: Detail's, or Keep refining's pass's once it is past Detail. */
    private float drawnLevelDistance(FarLandSettings settings) {
        float detail = settings.detail.get().levelDistance;
        PredictedLand open = predicted;
        return open == null ? detail : open.drawnLevelDistance(detail, refiningOn(settings));
    }

    @Nullable PredictedLand predictions() {
        return predicted;
    }

    /** Whether far land is held back after a jump (JumpHold): nothing of it drawn, the fog the game's own. */
    boolean heldAfterJump() {
        return jumpHold.holds(System.currentTimeMillis());
    }

    /** Every tile drawn next fades in afresh, as far land does when it first appears (after being held back). */
    void fadeInAgain() {
        chosenBefore.clear();
        fadingOut.clear();
        chosenDirty = true;
    }

    private Path predictionsFolder() {
        return world.dataFolder().resolve("far-predicted").resolve(folderName(world.dimension()));
    }

    private void deleteOtherPredictions(String keep) {
        Path folder = predictionsFolder();
        if (!Files.isDirectory(folder)) {
            return;
        }
        try (Stream<Path> identities = Files.list(folder)) {
            for (Path other : identities.filter(path -> !path.getFileName().toString().equals(keep)).toList()) {
                new FarStore(other).delete();
            }
        } catch (IOException failure) {
            LiteLightsMod.LOG.warn("Couldn't delete old predicted far terrain in {}: {}", folder, failure.toString());
        }
    }

    private void takeResults(FarLandSettings settings) {
        long uploaded = 0;
        MeshResult result;
        while (uploaded < UPLOAD_BYTES_PER_FRAME && (result = results.poll()) != null) {
            inFlight.remove(result.key());
            if (result.generation() != generation.get() || result.mesh() == null) {
                continue;
            }
            FarMesh mesh = result.mesh();
            long key = result.key();
            int size = 1 << TileKey.level(key);
            int lowestY = result.minY() + mesh.lowestRow() * size;
            int highestY = result.minY() + (mesh.highestRow() + 1) * size;
            FarGpu.Slot slot = null;
            if (!mesh.isEmpty()) {
                slot = allocate(mesh.totalQuads(), settings.videoMemoryBytes());
                if (slot == null) {
                    memoryFull = true;
                    memoryFullAt = System.currentTimeMillis();
                    continue;
                }
                gpu.upload(slot, mesh.quads(), TileKey.originX(key), result.minY(), TileKey.originZ(key), TileKey.level(key));
                uploaded += (long) mesh.totalQuads() * FarQuad.BYTES;
            }
            meshedTiles.add(key);
            MeshEntry entry = new MeshEntry(result.revision(), result.generation(), slot, mesh.firstQuad(), mesh.quadCount(), lowestY, highestY,
                AnimatedFarSprites.appearanceIds(mesh));
            entry.wantedAt = System.currentTimeMillis();
            MeshEntry old = meshes.put(key, entry);
            chosenDirty = true;
            if (old != null && old.slot != null) {
                // Still drawn until the tiles are chosen again (at most DIRTY_RECHOOSE_MILLIS).
                releaseAfterChoosing.add(old.slot);
            }
        }
    }

    /** Room on the GPU, making it by letting go of the meshes wanted longest ago if the budget is reached. */
    private FarGpu.@Nullable Slot allocate(int quads, long budget) {
        FarGpu.Slot slot = gpu.allocate(quads, budget);
        if (slot != null) {
            return slot;
        }
        chosenDirty = true;
        long cutoff = System.currentTimeMillis() - 2000L;
        List<Long> oldest = MeshEviction.oldestBefore(meshes, entry -> entry.wantedAt, cutoff, 64);
        for (long key : oldest) {
            MeshEntry entry = meshes.remove(key);
            if (entry != null && entry.slot != null) {
                gpu.release(entry.slot);
            }
            meshesLetGo++;
        }
        return oldest.isEmpty() ? null : gpu.allocate(quads, budget);
    }

    private void evictUnwanted(long before) {
        Iterator<MeshEntry> entries = meshes.values().iterator();
        while (entries.hasNext()) {
            MeshEntry entry = entries.next();
            if (entry.wantedAt < before) {
                if (entry.slot != null) {
                    gpu.release(entry.slot);
                }
                entries.remove();
                chosenDirty = true;
            }
        }
    }

    /**
     * Which chunk columns the near terrain draws: each chunk within the render distance whose top
     * section the near renderer has faded in. A quarter of them a frame, the uncovered every frame.
     */
    private void updateSeam(CameraView camera, NearTerrain near, ClientLevel level, long now) {
        int radius = near.renderDistanceChunks();
        int centreX = (int) Math.floor(camera.x()) >> 4;
        int centreZ = (int) Math.floor(camera.z()) >> 4;
        boolean jumped = Math.abs(centreX - seamCentreX) > SEAM_RING || Math.abs(centreZ - seamCentreZ) > SEAM_RING;
        boolean reset = jumped || radius != seamRadius;
        if (jumped) {
            // A teleport, or the session's first frame: far land waits for the land round the camera.
            jumpHold.jumped(now);
        }
        if (reset) {
            // A jump (a teleport, a new render distance): nothing the mask held is known to be right.
            seam.clear();
            columnFacts.clear();
        } else {
            // Chunks the camera has moved away from: the near terrain no longer draws them. The mask
            // keeps a slot per chunk, so one left covered would hide far land when the camera comes
            // back near it from another side.
            for (int dz = -radius - SEAM_RING; dz <= radius + SEAM_RING; dz++) {
                for (int dx = -radius - SEAM_RING; dx <= radius + SEAM_RING; dx++) {
                    if (Math.abs(dx) > radius || Math.abs(dz) > radius) {
                        seam.update(centreX + dx, centreZ + dz, false, now);
                    }
                }
            }
        }
        seamCentreX = centreX;
        seamCentreZ = centreZ;
        seamRadius = radius;
        NearReach reach = nearReach(near, radius);
        int side = radius * 2 + 1;
        int total = side * side;
        int step = Math.max(1, total / 4);
        for (int i = 0; i < total; i++) {
            int dx = i % side - radius;
            int dz = i / side - radius;
            int chunkX = centreX + dx;
            int chunkZ = centreZ + dz;
            boolean inTurn = i >= seamCursor && i < seamCursor + step;
            if (!inTurn && seam.fullyCovered(chunkX, chunkZ)) {
                continue;
            }
            seam.update(chunkX, chunkZ, nearCover(near, reach, level, camera, chunkX, chunkZ, dx, dz, radius), now, reset);
        }
        seamCursor = seamCursor + step >= total ? 0 : seamCursor + step;
    }

    /**
     * How far the near renderer draws this frame: Sodium's reach and shape follow its Use Fog
     * Occlusion and Use Spherical Render Fog (read from its options file through NearTerrain) and
     * the frame's fog as Sodium sees it (FarLand.frameFog), and its height limit only until Sodium
     * has culled with it lifted (SodiumHeightHook); vanilla always draws to the render distance.
     */
    private record NearReach(boolean sodium, double blocks, boolean spherical, boolean heightLifted) {
    }

    private static NearReach nearReach(NearTerrain near, int radius) {
        if (!near.sodium()) {
            return new NearReach(false, radius * 16.0, false, false);
        }
        FarLand.FogEnds fog = FarLand.get().frameFog();
        double blocks = SeamCoverage.sodiumReach(radius, near.fogOcclusion(), fog.renderDistanceEnd(), fog.environmentalEnd(), fog.alpha());
        return new NearReach(true, blocks, near.sphericalReach(), SodiumHeightHook.liftedInSodium());
    }

    private static boolean nearDrawsChunk(NearReach reach, CameraView camera, int chunkX, int chunkZ, int radius) {
        return reach.sodium() ? SeamCoverage.sodiumDrawsChunk(reach.blocks(), camera.x(), camera.z(), chunkX, chunkZ)
            : SeamCoverage.nearDrawsChunk(false, camera.x(), camera.z(), chunkX, chunkZ, radius);
    }

    private SeamCoverage.Cover nearCover(NearTerrain near, NearReach reach, ClientLevel level, CameraView camera, int chunkX, int chunkZ, int dx,
                                         int dz, int radius) {
        // The near renderer compiles a square of chunks but draws only those its render distance
        // rule takes in (SeamCoverage.nearDrawsChunk, sodiumDrawsSection). Far land steps aside only
        // inside one chunk less than the render distance's circle, where every renderer draws every
        // chunk it has, so it never leaves a hole; far water by the renderer's own rule, as near
        // water over far water shows as a brighter band all round the render distance. With Sodium,
        // only where its reach this frame takes the section in: its sphere (Use Spherical Render
        // Fog) stops short of the render distance below a high camera, and its fog occlusion short
        // of it in a short fog; far land fills what it leaves (1.3.2 left a ring of sky there).
        if (!nearDrawsChunk(reach, camera, chunkX, chunkZ, radius)) {
            return SeamCoverage.Cover.NONE;
        }
        boolean landInside = dx * dx + dz * dz <= (radius - 1) * (radius - 1);
        ColumnFacts facts = columnFacts(level, chunkX, chunkZ);
        if (facts == null) {
            return SeamCoverage.Cover.NONE;
        }
        // Sodium's sphere takes a chunk's high ground in before its low ground, so a hill at the
        // chunk's middle can be drawn while the shore or lake beside it is not; hiding far land for
        // the whole chunk then leaves a hole where the low ground should be.
        if (reach.sodium() && reach.spherical() && !SeamCoverage.sodiumDrawsSection(reach.blocks(), true, reach.heightLifted(),
                camera.x(), camera.y(), camera.z(), chunkX, facts.lowestTopSection(), chunkZ)) {
            return SeamCoverage.Cover.NONE;
        }
        SeamCoverage.Cover cover = SeamCoverage.cover(new SeamCoverage.Column() {
            @Override
            public boolean drawn(int section) {
                boolean inReach = reach.sodium()
                    ? SeamCoverage.sodiumDrawsSection(reach.blocks(), reach.spherical(), reach.heightLifted(), camera.x(), camera.y(),
                        camera.z(), chunkX, section, chunkZ)
                    : NearHeightLimit.vanillaDraws((int) Math.floor(camera.y()) >> 4, section, radius, NearHeightLimit.lifted());
                return inReach && near.sectionDrawn(chunkX, section, chunkZ);
            }

            @Override
            public boolean onlyWater(int section) {
                return facts.onlyWater(section);
            }
        }, facts.topSection(), facts.overWater(), level.getMinSectionY(), BED_SECTIONS);
        return cover == SeamCoverage.Cover.ALL && !landInside ? SeamCoverage.Cover.WATER : cover;
    }

    /**
     * What the seam reads of a chunk column's blocks, kept until the chunk changes, loads again or
     * goes (far-perf-120: read afresh, it was a fifth of far terrain's time on the render thread,
     * the columns over water every frame). The section holding the land's (or the water's) top, and
     * under water which sections below hold only water: a lake's surface section can be drawn before
     * the lake bed's, and far land hidden there would show through the water. Far water only waits
     * for the surface: the bed under open sea may never be compiled (SeamCoverage). Null where the
     * chunk isn't loaded.
     */
    private @Nullable ColumnFacts columnFacts(ClientLevel level, int chunkX, int chunkZ) {
        long key = chunkKey(chunkX, chunkZ);
        ColumnFacts known = columnFacts.get(key);
        if (known != null) {
            return known;
        }
        LevelChunk chunk = level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false);
        if (chunk == null) {
            return null;
        }
        int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE, 8, 8);
        int sectionY = Math.floorDiv(Math.max(top - 1, level.getMinY()), 16);
        int onlyWaterBelow = 0;
        for (int below = 1; below <= BED_SECTIONS && sectionY - below >= level.getMinSectionY(); below++) {
            if (onlyWater(chunk.getSection(chunk.getSectionIndexFromSectionY(sectionY - below)))) {
                onlyWaterBelow |= 1 << below;
            }
        }
        int lowestTop = top;
        for (int corner = 0; corner < 4; corner++) {
            lowestTop = Math.min(lowestTop, chunk.getHeight(Heightmap.Types.WORLD_SURFACE, (corner & 1) * 15, (corner >> 1) * 15));
        }
        int lowestTopSection = Math.floorDiv(Math.max(lowestTop - 1, level.getMinY()), 16);
        ColumnFacts facts = new ColumnFacts(sectionY, waterOverSection(chunk, chunkX, chunkZ, top - 1), onlyWaterBelow, lowestTopSection);
        columnFacts.put(key, facts);
        return facts;
    }

    /**
     * A chunk column's top section, whether water lies over it, a bit for each section below it
     * holding only water, and the section of the lowest top among its middle and corners.
     */
    private record ColumnFacts(int topSection, boolean overWater, int onlyWaterBelow, int lowestTopSection) {
        boolean onlyWater(int section) {
            int below = topSection - section;
            return below > 0 && below <= BED_SECTIONS && (onlyWaterBelow & 1 << below) != 0;
        }
    }

    /**
     * Whether the column's top block (at {@code topY}, the chunk's middle) is water with nothing
     * but water under it down to its section's bottom, so its bed lies in a section further down.
     * Ice, land and shallow water are drawn whole by their top section.
     */
    private static boolean waterOverSection(LevelChunk chunk, int chunkX, int chunkZ, int topY) {
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos((chunkX << 4) + 8, topY, (chunkZ << 4) + 8);
        if (!chunk.getBlockState(at).is(Blocks.WATER)) {
            return false;
        }
        int bottom = Math.floorDiv(topY, 16) * 16;
        for (int y = topY - 1; y >= bottom; y--) {
            BlockState state = chunk.getBlockState(at.setY(y));
            if (!state.isAir() && !state.is(Blocks.WATER)) {
                return false;
            }
        }
        return true;
    }

    /** Whether a section holds nothing but water and air. */
    private static boolean onlyWater(LevelChunkSection section) {
        return !section.getStates().maybeHas(state -> !state.isAir() && !state.is(Blocks.WATER));
    }

    /**
     * The highest land the far land knows of in a rectangle of columns (FarTerrainState.highestLand),
     * from the tiles' own highest rows (their highest voxel that isn't air, so water and trees
     * count) at the finest level from {@link #HIGHEST_LAND_LEVEL} up that knows any of it: coarse,
     * never lower than the land it knows. Integer.MIN_VALUE where none of it is known.
     */
    int highestLand(int minX, int minZ, int maxX, int maxZ) {
        int highest = Integer.MIN_VALUE;
        for (int level = HIGHEST_LAND_LEVEL; level <= TileKey.MAX_LEVEL; level++) {
            int span = TileKey.span(level);
            for (int x = Math.floorDiv(minX, span); x <= Math.floorDiv(maxX, span); x++) {
                for (int z = Math.floorDiv(minZ, span); z <= Math.floorDiv(maxZ, span); z++) {
                    TileMeta meta = land.meta(TileKey.of(level, x, z));
                    if (meta != null && !meta.empty()) {
                        highest = Math.max(highest, minY + ((meta.highestRow() + 1) << level));
                    }
                }
            }
            if (highest != Integer.MIN_VALUE) {
                return highest;
            }
        }
        return highest;
    }

    /** highestLand's finest level: tiles of 256 blocks, a handful over a show's place. */
    private static final int HIGHEST_LAND_LEVEL = 3;

    private final FarSelection.Tiles tiles = new FarSelection.Tiles() {
        @Override
        public boolean present(long key) {
            return land.present(key);
        }

        @Override
        public boolean stored(long key) {
            return land.meta(key) != null;
        }

        @Override
        public boolean ready(long key) {
            TileMeta meta = land.meta(key);
            if (meta == null) {
                return false;
            }
            return meta.empty() || meshes.containsKey(key);
        }

        @Override
        public int lowestY(long key) {
            MeshEntry entry = meshes.get(key);
            if (entry != null) {
                return entry.lowestY;
            }
            TileMeta meta = land.meta(key);
            return meta == null || meta.empty() ? minY : minY + (meta.lowestRow() << TileKey.level(key));
        }

        @Override
        public boolean coversWhole(long key) {
            return land.coversWhole(key);
        }

        @Override
        public int highestY(long key) {
            MeshEntry entry = meshes.get(key);
            if (entry != null) {
                return entry.highestY;
            }
            TileMeta meta = land.meta(key);
            return meta == null || meta.empty() ? minY + worldHeight : minY + ((meta.highestRow() + 1) << TileKey.level(key));
        }
    };

    private void select(CameraView camera, FarLandSettings settings, NearTerrain near, long now) {
        spritesMarkedThisFrame = false;
        frustum.set(camera.viewProjection());
        double cameraX = camera.x();
        double cameraY = camera.y();
        double cameraZ = camera.z();
        double moved = (cameraX - chosenX) * (cameraX - chosenX) + (cameraY - chosenY) * (cameraY - chosenY)
            + (cameraZ - chosenZ) * (cameraZ - chosenZ);
        // A stand-in waiting for land still to be predicted (Keep refining's passes) isn't settling:
        // new tiles choose again when they arrive.
        boolean settling = meshRequests > 0 || standIns > standInsAwaitingData || !inFlight.isEmpty() || !changedAt.isEmpty()
            || !fadingOut.isEmpty();
        long rechooseAfter = settling ? 250L : IDLE_RECHOOSE_MILLIS;
        // Meshes arriving (every frame while land fills in) choose again at most this often, and
        // less often the longer a choice takes (tens of thousands of tiles at Ultra), so it stays a
        // small share of the render thread's time.
        long dirtyAfter = Math.min(DIRTY_RECHOOSE_MAX_MILLIS, Math.max(DIRTY_RECHOOSE_MILLIS, (long) (chooseMillis * DIRTY_RECHOOSE_PER_MILLI)));
        boolean meshesArrived = chosenDirty && now - chosenAt >= dirtyAfter;
        Choice made = choosing != null && choosing.isDone() ? choosing.getNow(null) : null;
        if (made != null) {
            choosing = null;
            applyChoice(made, now);
            chooseMillis = chooseMillis * 0.75 + made.millis() * 0.25;
            listsRechosen = true;
        }
        if (choosing == null && (meshesArrived || moved > RECHOOSE_BLOCKS * RECHOOSE_BLOCKS || now - chosenAt > rechooseAfter)) {
            startChoice(settings, near, cameraX, cameraY, cameraZ, now);
        }
        cardDistance = settings.detail.get().levelDistance;
        cardsShown = !LiteLightsApi.passes().abFlipped("farland.cards");
        waterShown = !LiteLightsApi.passes().abFlipped("farland.water");
        // Lights show in the dark only: at night, and always where there is no sky.
        lightsShown = settings.lights.on() && (!skyLight || LiteLightsApi.frame().daylight() < LIGHTS_DAYLIGHT)
            && !LiteLightsApi.passes().abFlipped("farland.lights");
        int radius = near.renderDistanceChunks();
        int switches = (cardsShown ? 1 : 0) | (waterShown ? 2 : 0) | (lightsShown ? 4 : 0) | radius << 3 | (int) cardDistance << 10;
        if (listsValid && !listsRechosen && now >= listsFadingUntil && fadingOut.isEmpty() && cameraX == listsX && cameraY == listsY
            && cameraZ == listsZ && switches == listsSwitches && seam.version() == listsSeamVersion && listsView.equals(camera.viewProjection(), 0.0f)) {
            return;
        }
        openDraws.clear();
        seamDraws.clear();
        cardDraws.clear();
        waterDraws.clear();
        lightDraws.clear();
        animatedSprites.listsCleared();
        drawnTiles = 0;
        long fadingUntil = 0L;
        int cameraChunkX = (int) Math.floor(cameraX) >> 4;
        int cameraChunkZ = (int) Math.floor(cameraZ) >> 4;
        for (int i = 0, count = chosen.size(); i < count; i++) {
            Chosen tile = chosen.get(i);
            if (tile.entry().slot != null) {
                long since = chosenBefore.get(tile.key());
                boolean fading = now - since < SWAP_FADE_MILLIS;
                if (fading) {
                    fadingUntil = Math.max(fadingUntil, since + SWAP_FADE_MILLIS);
                }
                draw(tile.key(), tile.entry(), fading, cameraX, cameraY, cameraZ, cameraChunkX, cameraChunkZ, radius);
            }
        }
        var fading = fadingOut.long2LongEntrySet().fastIterator();
        while (fading.hasNext()) {
            var out = fading.next();
            long key = out.getLongKey();
            MeshEntry entry = meshes.get(key);
            if (now - out.getLongValue() >= SWAP_FADE_MILLIS || entry == null || entry.slot == null) {
                fading.remove();
                continue;
            }
            draw(key, entry, true, cameraX, cameraY, cameraZ, cameraChunkX, cameraChunkZ, radius);
        }
        listsValid = true;
        listsRechosen = false;
        listsX = cameraX;
        listsY = cameraY;
        listsZ = cameraZ;
        listsView.set(camera.viewProjection());
        listsSeamVersion = seam.version();
        listsSwitches = switches;
        listsFadingUntil = fadingUntil;
    }

    /**
     * What a walk of the tile tree found (FarSelection, on the chooser's thread): the tiles chosen,
     * with their distances, and the tiles wanted to mesh (with whether each is a stand-in's child).
     */
    private record Choice(double cameraX, double cameraY, double cameraZ, long[] chosenKeys, double[] distances, long[] wantedKeys,
                          boolean[] wantedNext, int standIns, int standInsAwaitingData, long[] nearPendingKeys, long startedAt, double millis) {
    }

    /**
     * Starts a walk of the tile tree on the chooser's thread (far-batch-121: it was a third of far
     * terrain's time on the render thread). It reads the store's metas, safe from any thread, and a
     * copy of which tiles have meshes and their heights taken here, so the meshes map stays the
     * render thread's own. Meshes arriving meanwhile mark the next walk due.
     */
    private void startChoice(FarLandSettings settings, NearTerrain near, double cameraX, double cameraY, double cameraZ, long now) {
        Long2LongOpenHashMap meshed = new Long2LongOpenHashMap(meshes.size());
        var entries = meshes.long2ObjectEntrySet().fastIterator();
        while (entries.hasNext()) {
            var next = entries.next();
            MeshEntry entry = next.getValue();
            meshed.put(next.getLongKey(), (long) (entry.lowestY + HEIGHT_OFFSET) << 32 | (entry.highestY + HEIGHT_OFFSET) | (entry.slot != null ? 0L : NO_SLOT));
        }
        float farDistance = settings.distance.get().blocks;
        float levelDistance = drawnLevelDistance(settings);
        holdReach = near.renderDistanceChunks() * 16.0 + JumpHold.REACH_PAST_NEAR;
        selection.nearReach(holdReach);
        chosenDirty = false;
        chosenAt = now;
        chosenX = cameraX;
        chosenY = cameraY;
        chosenZ = cameraZ;
        if (LiteLightsApi.passes().abFlipped("farland.chooseinline")) {
            // A developer's A/B run: the walk on the render thread, as up to far-perf-120.
            choosing = CompletableFuture.completedFuture(walk(meshed, cameraX, cameraY, cameraZ, farDistance, levelDistance, now));
            return;
        }
        choosing = CompletableFuture.supplyAsync(() -> walk(meshed, cameraX, cameraY, cameraZ, farDistance, levelDistance, now), chooser);
    }

    /**
     * A mesh copied for the chooser: its lowest and highest heights, each raised by
     * {@link #HEIGHT_OFFSET} so it packs as a positive number, and this bit when it has no slot
     * (nothing to draw).
     */
    private static final long NO_SLOT = 1L << 62;
    private static final int HEIGHT_OFFSET = 1 << 20;

    /** The walk itself, on the chooser's thread. */
    private Choice walk(Long2LongOpenHashMap meshed, double cameraX, double cameraY, double cameraZ, float farDistance, float levelDistance,
                        long startedAt) {
        long started = System.nanoTime();
        LongArrayList chosenKeys = new LongArrayList();
        DoubleArrayList distances = new DoubleArrayList();
        LongArrayList wantedKeys = new LongArrayList();
        BooleanArrayList wantedNext = new BooleanArrayList();
        FarSelection.Tiles copied = new FarSelection.Tiles() {
            @Override
            public boolean present(long key) {
                return land.present(key);
            }

            @Override
            public boolean stored(long key) {
                return land.meta(key) != null;
            }

            @Override
            public boolean ready(long key) {
                TileMeta meta = land.meta(key);
                return meta != null && (meta.empty() || meshed.containsKey(key));
            }

            @Override
            public int lowestY(long key) {
                if (meshed.containsKey(key)) {
                    return (int) (meshed.get(key) >>> 32 & 0x3FFFFFFFL) - HEIGHT_OFFSET;
                }
                TileMeta meta = land.meta(key);
                return meta == null || meta.empty() ? minY : minY + (meta.lowestRow() << TileKey.level(key));
            }

            @Override
            public int highestY(long key) {
                if (meshed.containsKey(key)) {
                    return (int) (meshed.get(key) & 0xFFFFFFFFL) - HEIGHT_OFFSET;
                }
                TileMeta meta = land.meta(key);
                return meta == null || meta.empty() ? minY + worldHeight : minY + ((meta.highestRow() + 1) << TileKey.level(key));
            }

            @Override
            public boolean coversWhole(long key) {
                return land.coversWhole(key);
            }
        };
        selection.select(copied, (minX, minY, minZ, maxX, maxY, maxZ) -> true, cameraX, cameraY, cameraZ, farDistance, levelDistance,
            (key, visible) -> {
                if (meshed.containsKey(key) && (meshed.get(key) & NO_SLOT) == 0) {
                    chosenKeys.add(key);
                    distances.add(selection.distance(key));
                }
            },
            (FarSelection.Wanted) (key, next) -> {
                wantedKeys.add(key);
                wantedNext.add(next);
            });
        return new Choice(cameraX, cameraY, cameraZ, chosenKeys.toLongArray(), distances.toDoubleArray(), wantedKeys.toLongArray(),
            wantedNext.toBooleanArray(), selection.standIns(), selection.standInsAwaitingData(), selection.nearPendingKeys(), startedAt,
            (System.nanoTime() - started) / 1.0e6);
    }

    /**
     * Takes a walk's choice on the render thread: the tiles chosen (those whose mesh is still
     * there), the meshes wanted, and the swap fades of tiles taking over or giving up their ground.
     */
    private void applyChoice(Choice made, long now) {
        chosen.clear();
        chosenNow.clear();
        wanted.clear();
        wantedKeys.clear();
        for (int i = 0; i < made.chosenKeys().length; i++) {
            long key = made.chosenKeys()[i];
            MeshEntry entry = meshes.get(key);
            if (entry == null || entry.slot == null) {
                continue;
            }
            long since = chosenBefore.containsKey(key) ? chosenBefore.get(key) : -1L;
            if (since < 0) {
                since = now;
                writeFade(key, entry, FADE_IN, now);
            }
            chosenNow.put(key, since);
            chosen.add(new Chosen(key, entry, made.distances()[i]));
        }
        for (int i = 0; i < made.wantedKeys().length; i++) {
            want(made.wantedKeys()[i], made.wantedNext()[i], now, made.cameraX(), made.cameraY(), made.cameraZ());
        }
        standIns = made.standIns();
        standInsAwaitingData = made.standInsAwaitingData();
        // A tile the near terrain covers whole isn't drawn, and is meshed last (MeshOrder): a jump's
        // hold waiting for it ran out its whole time on joining a world (farrejoin135).
        nearPending = 0;
        heldFor.clear();
        for (long key : made.nearPendingKeys()) {
            if (!coveredByNear(key, made.cameraX(), made.cameraZ())) {
                nearPending++;
                heldFor.add(key);
            }
        }
        jumpHold.choiceMade(made.startedAt(), nearPending, now);
        submitWanted();
        chosen.sort((a, b) -> Double.compare(a.distance(), b.distance()));
        var before = chosenBefore.long2LongEntrySet().fastIterator();
        while (before.hasNext()) {
            long key = before.next().getLongKey();
            if (chosenNow.containsKey(key) || fadingOut.containsKey(key)) {
                continue;
            }
            MeshEntry entry = meshes.get(key);
            if (entry != null && entry.slot != null) {
                fadingOut.put(key, now);
                writeFade(key, entry, FADE_OUT, now);
            }
        }
        // A tile chosen again stops fading out: it faded in afresh.
        var fading = fadingOut.long2LongEntrySet().fastIterator();
        while (fading.hasNext()) {
            if (chosenNow.containsKey(fading.next().getLongKey())) {
                fading.remove();
            }
        }
        Long2LongOpenHashMap swap = chosenBefore;
        chosenBefore = chosenNow;
        chosenNow = swap;
        for (FarGpu.Slot slot : releaseAfterChoosing) {
            gpu.release(slot);
        }
        releaseAfterChoosing.clear();
    }

    /**
     * From the camera to the nearest point of a meshed tile's box, as the selection measures it;
     * here on the render thread, as the selection's own walk runs on the chooser's.
     */
    private static double tileDistance(long key, MeshEntry entry, double cameraX, double cameraY, double cameraZ) {
        int span = TileKey.span(TileKey.level(key));
        double dx = outside(cameraX, TileKey.originX(key), TileKey.originX(key) + span);
        double dy = outside(cameraY, entry.lowestY, entry.highestY);
        double dz = outside(cameraZ, TileKey.originZ(key), TileKey.originZ(key) + span);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    private static double outside(double camera, double low, double high) {
        return camera < low ? low - camera : camera > high ? camera - high : 0.0;
    }

    /** Adds a tile's draws, if the view can see it: the face directions that can face the camera. */
    private void draw(long key, MeshEntry entry, boolean fadingTile, double cameraX, double cameraY, double cameraZ,
                      int cameraChunkX, int cameraChunkZ, int radius) {
        int level = TileKey.level(key);
        int span = TileKey.span(level);
        int originX = TileKey.originX(key);
        int originZ = TileKey.originZ(key);
        float minX = (float) (originX - cameraX);
        float minZ = (float) (originZ - cameraZ);
        if (!frustum.testAab(minX, (float) (entry.lowestY - cameraY), minZ, minX + span, (float) (entry.highestY - cameraY), minZ + span)) {
            return;
        }
        int chunkMinX = originX >> 4;
        int chunkMinZ = originZ >> 4;
        int chunkMaxX = (originX + span - 1) >> 4;
        int chunkMaxZ = (originZ + span - 1) >> 4;
        boolean nearSeam = chunkMaxX >= cameraChunkX - radius - 1 && chunkMinX <= cameraChunkX + radius + 1
            && chunkMaxZ >= cameraChunkZ - radius - 1 && chunkMinZ <= cameraChunkZ + radius + 1;
        if (nearSeam && level <= 2 && wholeTileCovered(chunkMinX, chunkMinZ, chunkMaxX, chunkMaxZ)) {
            return;
        }
        int facing = FarSelection.facingDirections(cameraX, cameraY, cameraZ, originX, entry.lowestY, originZ,
            originX + span, entry.highestY, originZ + span);
        // Fading tiles go through the pipeline that can discard, as the seam's do.
        FarDrawList list = nearSeam || fadingTile ? seamDraws : openDraws;
        int page = entry.slot.page().index;
        int first = entry.slot.firstQuad();
        for (int face = 0; face < 6; face++) {
            if ((facing & 1 << face) != 0 && entry.quadCount[face] != 0) {
                list.add(page, (first + entry.firstQuad[face]) * 6, entry.quadCount[face] * 6);
            }
        }
        if (entry.quadCount[FarMesh.CARDS] != 0 && cardsShown && tileDistance(key, entry, cameraX, cameraY, cameraZ) < cardDistance) {
            cardDraws.add(page, (first + entry.firstQuad[FarMesh.CARDS]) * 6, entry.quadCount[FarMesh.CARDS] * 6);
        }
        if (entry.quadCount[FarMesh.WATER] != 0 && waterShown) {
            waterDraws.add(page, (first + entry.firstQuad[FarMesh.WATER]) * 6, entry.quadCount[FarMesh.WATER] * 6);
        }
        if (entry.quadCount[FarMesh.LIGHTS] != 0 && lightsShown) {
            lightDraws.add(page, (first + entry.firstQuad[FarMesh.LIGHTS]) * 6, entry.quadCount[FarMesh.LIGHTS] * 6);
        }
        animatedSprites.meshDrawn(entry.appearanceIds);
        drawnTiles++;
    }

    private boolean wholeTileCovered(int chunkMinX, int chunkMinZ, int chunkMaxX, int chunkMaxZ) {
        for (int z = chunkMinZ; z <= chunkMaxZ; z++) {
            for (int x = chunkMinX; x <= chunkMaxX; x++) {
                if (!seam.fullyCovered(x, z)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Marks a tile's node as fading in or out from now (FarGpu.writeNode). */
    private void writeFade(long key, MeshEntry entry, int fade, long now) {
        int start = (int) ((now - openedMillis) / 10L) & 0x3FFFFFF;
        gpu.writeNode(entry.slot.node(), TileKey.originX(key), minY, TileKey.originZ(key), TileKey.level(key) | fade << 4 | start << 6);
    }


    /**
     * A tile the selection wants: kept, and meshed if its mesh is missing or out of date, once its
     * changes have settled. Only noted here; {@link #submitWanted} sends the soonest to the workers.
     */
    private void want(long key, boolean next, long now, double cameraX, double cameraY, double cameraZ) {
        MeshEntry entry = meshes.get(key);
        TileMeta meta = land.meta(key);
        if (entry != null) {
            entry.wantedAt = now;
        }
        if (meta == null || meta.empty() || !wantedKeys.add(key)) {
            return;
        }
        if (meshCurrent(entry, meta) || inFlight.contains(key)) {
            return;
        }
        boolean covered = coveredByNear(key, cameraX, cameraZ);
        if (now - changedAt.getOrDefault(key, 0L) < (covered ? COVERED_SETTLE_MILLIS : REMESH_SETTLE_MILLIS)) {
            // Its land is still coming in: meshed once the changes settle (still drawn as it was, if it was).
            return;
        }
        if (entry == null && now - memoryFullAt < 1000L) {
            // The video memory budget is full: no new tiles until something is let go.
            return;
        }
        double distance = selection.distance(key);
        boolean holdWaitsForIt = !covered && distance < holdReach && jumpHold.holds(now);
        wanted.add(new Wanted(key, MeshOrder.priority(distance, inView(key, cameraX, cameraY, cameraZ), covered, next, holdWaitsForIt)));
    }

    private boolean meshCurrent(@Nullable MeshEntry entry, TileMeta meta) {
        return entry != null && entry.revision >= meta.revision() && !entry.stale && entry.generation == generation.get();
    }

    /** Sorts the wanted meshes, soonest first, and sends the workers as many as they take. */
    private void submitWanted() {
        meshRequests = wanted.size();
        wantedSent = 0;
        wanted.sort((a, b) -> Double.compare(a.priority(), b.priority()));
        topUpMeshes(System.currentTimeMillis());
    }

    /**
     * Every frame, not only when the tiles are chosen again (up to half a second apart): the next
     * of the last walk's wanted meshes, as many as the workers have room for, so they are never
     * left idle while land waits. Up to 1.3.4 they were sent only with a new choice, and on joining
     * a world the workers sat idle much of the time with a thousand tiles waiting.
     */
    private void topUpMeshes(long now) {
        int room = Math.min(MESH_REQUESTS_PER_FRAME, meshPool.getMaximumPoolSize() * 3 - inFlight.size());
        int meshGeneration = generation.get();
        while (room > 0 && wantedSent < wanted.size()) {
            Wanted next = wanted.get(wantedSent++);
            long key = next.key();
            MeshEntry entry = meshes.get(key);
            TileMeta meta = land.meta(key);
            if (meta == null || meta.empty() || inFlight.contains(key) || meshCurrent(entry, meta)) {
                continue;
            }
            if (entry == null && now - memoryFullAt < 1000L) {
                // The video memory budget filled since the walk: no new tiles until something is let go.
                continue;
            }
            if (entry != null) {
                entry.stale = false;
            }
            inFlight.add(key);
            meshPool.execute(new MeshTask(key, next.priority(), meshGeneration));
            room--;
        }
    }

    /** Whether the tile's box can be seen this frame. */
    private boolean inView(long key, double cameraX, double cameraY, double cameraZ) {
        int span = TileKey.span(TileKey.level(key));
        float minX = (float) (TileKey.originX(key) - cameraX);
        float minZ = (float) (TileKey.originZ(key) - cameraZ);
        return frustum.testAab(minX, (float) (tiles.lowestY(key) - cameraY), minZ, minX + span, (float) (tiles.highestY(key) - cameraY), minZ + span);
    }

    /** Whether the near terrain draws all of the tile's ground (small tiles only: a large one never is). */
    private boolean coveredByNear(long key, double cameraX, double cameraZ) {
        int level = TileKey.level(key);
        if (level > 2) {
            return false;
        }
        int span = TileKey.span(level);
        int originX = TileKey.originX(key);
        int originZ = TileKey.originZ(key);
        return wholeTileCovered(originX >> 4, originZ >> 4, (originX + span - 1) >> 4, (originZ + span - 1) >> 4);
    }

    /** A mesh to build, nearest first. */
    private final class MeshTask extends FarTask {
        private final long key;
        private final int meshGeneration;

        MeshTask(long key, double priority, int meshGeneration) {
            super(priority);
            this.key = key;
            this.meshGeneration = meshGeneration;
        }

        @Override
        public void run() {
            long started = System.nanoTime();
            try {
                TileMeta meta = land.meta(key);
                TileVoxels tile = meta == null ? null : land.read(key);
                if (tile == null) {
                    results.add(new MeshResult(key, 0, meshGeneration, null, minY));
                    return;
                }
                FarMesher mesher = MESHER.get();
                FarMesh mesh = mesher.mesh(tile, outside(key), across(key), looks, skyLight, lightFloorY, grassSides);
                knowHollows(key, meta.revision(), mesher.edgeHollows(tile, looks, skyLight));
                results.add(new MeshResult(key, meta.revision(), meshGeneration, mesh, tile.minY));
                meshesBuilt.incrementAndGet();
            } catch (Throwable failure) {
                meshProblem = failure.toString();
                LiteLightsMod.LOG.error("Couldn't mesh far terrain tile {}", TileKey.describe(key), failure);
                results.add(new MeshResult(key, 0, meshGeneration, null, minY));
            } finally {
                meshMillis.addAndGet((System.nanoTime() - started) / 1_000_000L);
            }
        }
    }

    private static final ThreadLocal<FarMesher> MESHER = ThreadLocal.withInitial(FarMesher::new);
    /**
     * Tiles whose edge hollows are kept (a few kilobytes for a fine tile with caves or trees at its
     * edges, nothing for most coarse ones); past it they are forgotten and worked out again as wanted.
     */
    private static final int MAX_KNOWN_HOLLOWS = 2_048;

    private record KnownHollows(long revision, EdgeHollows hollows) {
    }

    /** Each tile's edge hollows, by tile, as of the revision they were worked out from. */
    private final Map<Long, KnownHollows> hollows = new ConcurrentHashMap<>();

    /** The tops of the columns across each edge, from the neighbours' metas. */
    private EdgeTops outside(long key) {
        int[][] tops = new int[4][];
        tops[EdgeTops.NORTH] = edge(TileKey.neighbour(key, 0, -1), EdgeTops.SOUTH);
        tops[EdgeTops.SOUTH] = edge(TileKey.neighbour(key, 0, 1), EdgeTops.NORTH);
        tops[EdgeTops.WEST] = edge(TileKey.neighbour(key, -1, 0), EdgeTops.EAST);
        tops[EdgeTops.EAST] = edge(TileKey.neighbour(key, 1, 0), EdgeTops.WEST);
        return new EdgeTops(tops);
    }

    private int[] edge(long neighbour, int side) {
        TileMeta meta = land.meta(neighbour);
        return meta == null ? EdgeTops.UNKNOWN.tops()[side] : meta.edges().tops()[side];
    }

    /** The hollows along each edge of the four neighbours, facing the tile (EdgeHollows). */
    private EdgeHollows across(long key) {
        return EdgeHollows.across(hollowsOf(TileKey.neighbour(key, 0, -1)), hollowsOf(TileKey.neighbour(key, 0, 1)),
            hollowsOf(TileKey.neighbour(key, -1, 0)), hollowsOf(TileKey.neighbour(key, 1, 0)));
    }

    /** A tile's edge hollows, read once for each of its revisions; null where nothing is stored or it can't be read. */
    private @Nullable EdgeHollows hollowsOf(long key) {
        TileMeta meta = land.meta(key);
        if (meta == null) {
            return null;
        }
        KnownHollows known = hollows.get(key);
        if (known != null && known.revision() == meta.revision()) {
            return known.hollows();
        }
        try {
            TileVoxels tile = land.read(key);
            return tile == null ? null : knowHollows(key, meta.revision(), MESHER.get().edgeHollows(tile, looks, skyLight));
        } catch (IOException unreadable) {
            return null;
        }
    }

    private EdgeHollows knowHollows(long key, long revision, EdgeHollows found) {
        if (hollows.size() >= MAX_KNOWN_HOLLOWS) {
            hollows.clear();
        }
        hollows.put(key, new KnownHollows(revision, found));
        return found;
    }

    /** The block atlas was stitched again: sprites moved, models were made again. Everything is meshed again. */
    void atlasStitched() {
        atlasGeneration++;
        looks.reset();
        generation.incrementAndGet();
    }

    /** Draws this frame's far terrain into the main target (before translucent terrain). */
    void draw(RenderTarget mainTarget, FarLandPass pass, CameraView camera, NearTerrain near) {
        if (openDraws.isEmpty() && seamDraws.isEmpty() && cardDraws.isEmpty()) {
            return;
        }
        TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        GpuBuffer appearanceTable = gpu.appearances(appearances, atlas, atlasGeneration);
        markAnimatedSprites(atlas);
        pass.uploadSeam(seam);
        pass.draw(mainTarget, gpu, appearanceTable, openDraws, seamDraws, cardDraws, camera.drawViewProjection(),
            (System.currentTimeMillis() - openedMillis) / 10.0f,
            (int) Math.floor(camera.x()) >> 4, (int) Math.floor(camera.z()) >> 4, near.renderDistanceChunks());
    }

    /** With Sodium, the animated sprites of what far land draws this frame keep moving (AnimatedFarSprites); once a frame. */
    private void markAnimatedSprites(TextureAtlas atlas) {
        if (!spritesMarkedThisFrame && AnimatedFarSprites.wanted()) {
            spritesMarkedThisFrame = true;
            animatedSprites.markDrawn(appearances, atlas, atlasGeneration);
        }
    }

    /** Whether this frame has far water, lights or beacon beams to draw over the scene copy. */
    boolean drawsOverScene() {
        return !waterDraws.isEmpty() || !lightDraws.isEmpty() || storage.beacons().size() > 0;
    }

    /**
     * Draws this frame's far water over the copied scene, then the lights, then the beacons' beams
     * from where the game's own stop out to {@code farDistance} (just before translucent terrain).
     */
    void drawOverScene(RenderTarget mainTarget, FarLandPass pass, FarBeams beams, CameraView camera, NearTerrain near, boolean plainWater,
                       float farDistance) {
        if (!drawsOverScene()) {
            return;
        }
        TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.BLOCKS);
        GpuBuffer appearanceTable = gpu.appearances(appearances, atlas, atlasGeneration);
        markAnimatedSprites(atlas);
        pass.uploadSeam(seam);
        pass.drawOverScene(mainTarget, gpu, appearanceTable, waterDraws, lightDraws, plainWater, camera.drawViewProjection(),
            (System.currentTimeMillis() - openedMillis) / 10.0f,
            (int) Math.floor(camera.x()) >> 4, (int) Math.floor(camera.z()) >> 4, near.renderDistanceChunks());
        // The game draws a beam as far across from the camera as its effective render distance (BeaconRenderer).
        float nearBeams = Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0f;
        beams.draw(mainTarget, storage.beacons(), camera.drawViewProjection(), nearBeams, farDistance);
    }

    // --- Status ---

    String problem() {
        String problem = storage.problem();
        return problem != null ? problem : meshProblem;
    }

    long diskBytes() {
        return store.diskBytes();
    }

    long videoMemoryBytes() {
        return gpu.reservedBytes();
    }

    int tiles() {
        return store.tileCount();
    }

    /**
     * For the progress display (FarProgress): meshes the last walk wanted that aren't built yet,
     * those being built included. None while the video memory budget has just been found full:
     * then the same tiles are tried again and again without far land growing, which isn't progress.
     */
    int meshesToGo() {
        if (System.currentTimeMillis() - memoryFullAt < 2000L) {
            return 0;
        }
        return inFlight.size() + Math.max(0, wanted.size() - wantedSent);
    }

    long meshesBuilt() {
        return meshesBuilt.get();
    }

    /** The world's saved chunks being read into far land, null when not (single player only). */
    @Nullable SavedLand savedLand() {
        return savedLand;
    }

    /** Readings for QA and the status line. */
    /**
     * Once a frame in single player: reads the world's own saved chunks into far land
     * (SavedLand), following the camera, while {@code on}; off, or without the integrated server's
     * level, it stops. It starts once a session.
     */
    void readSavedLand(@Nullable ServerLevel level, boolean on, double cameraX, double cameraZ, float farDistance) {
        if (!on || level == null) {
            SavedLand reading = savedLand;
            if (reading != null) {
                savedLand = null;
                reading.close();
                savedLandStarted = false;
            }
            return;
        }
        if (!savedLandStarted) {
            savedLandStarted = true;
            savedLand = SavedLand.start(level, store, storage);
        }
        SavedLand reading = savedLand;
        if (reading != null) {
            reading.follow(cameraX, cameraZ, farDistance);
        }
    }

    Map<String, Object> describe() {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("world", world.key());
        state.put("dimension", world.dimension());
        state.put("folder", store.folder().toString());
        state.put("opened", storage.opened());
        state.put("tiles", store.tileCount());
        for (int level = 0; level <= TileKey.MAX_LEVEL; level++) {
            state.put("tilesL" + level, store.tileCount(level));
        }
        state.put("chunksStored", storage.chunksStored());
        state.put("chunksUnchanged", storage.chunksUnchanged());
        state.put("coarseBuilt", storage.coarseBuilt());
        state.put("storeMillis", storage.storeMillis());
        state.put("storeQueue", storage.queued());
        state.put("copiesHeldTicks", copiesHeldTicks);
        state.put("coarseDue", storage.coarseDue());
        state.put("copiesDue", copyDue.size());
        SavedLand reading = savedLand;
        if (reading != null) {
            state.put("savedLand", reading.describe());
        }
        state.put("meshes", meshes.size());
        state.put("meshesBuilt", meshesBuilt.get());
        state.put("tilesMeshed", meshedTiles.size());
        state.put("meshesPerTile", meshedTiles.isEmpty() ? 0.0 : meshesBuilt.get() / (double) meshedTiles.size());
        state.put("meshesWanted", meshRequests);
        state.put("standIns", standIns);
        state.put("jumpHeld", jumpHold.holds(System.currentTimeMillis()));
        state.put("jumpHeldMillis", jumpHold.lastHeldMillis());
        state.put("jumpHoldTimedOut", jumpHold.lastTimedOut());
        state.put("nearPending", nearPending);
        state.put("nearPendingTiles", describeHeldFor());
        state.put("beams", storage.beacons().size());
        state.put("meshMillis", meshMillis.get());
        state.put("meshesInFlight", inFlight.size());
        state.put("chosenTiles", chosen.size());
        state.put("drawnTiles", drawnTiles);
        state.put("drawCalls", openDraws.draws() + seamDraws.draws() + cardDraws.draws() + waterDraws.draws());
        state.put("drawnQuads", openDraws.quads() + seamDraws.quads() + cardDraws.quads() + waterDraws.quads());
        state.put("seamDraws", seamDraws.draws());
        state.put("cardQuads", cardDraws.quads());
        state.put("waterQuads", waterDraws.quads());
        state.put("lightPoints", lightDraws.quads());
        state.putAll(seamCounts());
        state.put("quadBytes", gpu.usedBytes());
        state.put("videoMemoryBytes", gpu.reservedBytes());
        state.put("pages", gpu.pages().size());
        state.put("appearances", gpu.appearanceCount());
        state.put("animatedSprites", animatedSprites.describe());
        state.put("memoryFull", memoryFull);
        state.put("meshesLetGo", meshesLetGo);
        state.put("diskBytes", store.diskBytes());
        state.put("heldBytes", store.heldBytes());
        state.put("firstDrawnSeconds", firstDrawnAt == 0 ? -1.0 : (firstDrawnAt - openedAt) / 1.0e9);
        state.put("settledSeconds", settledAt == 0 ? -1.0 : (settledAt - openedAt) / 1.0e9);
        state.put("completeSeconds", completeAt == 0 ? -1.0 : (completeAt - openedAt) / 1.0e9);
        state.put("problem", problem());
        state.put("showsPredictions", land.showsPredictions());
        PredictedLand guessing = predicted;
        if (guessing != null) {
            state.put("predicted", guessing.describe());
        }
        return state;
    }

    /**
     * For QA: how far land reaches in eight directions from the camera (FillShape), in the land
     * stored (visited and predicted together, as drawn), the predicted land alone, and the tiles
     * chosen to draw this frame.
     */
    Map<String, Object> shape(double cameraX, double cameraZ, float farDistance, float reach, float levelDistance) {
        Map<String, Object> shape = new LinkedHashMap<>();
        shape.put("stored", describeShape(FillShape.measure(key -> land.meta(key) != null, cameraX, cameraZ, farDistance, levelDistance)));
        PredictedLand guessing = predicted;
        if (guessing != null) {
            shape.put("predicted", describeShape(FillShape.measure(guessing::storedOrSeen, cameraX, cameraZ, Math.max(reach, farDistance), levelDistance)));
        }
        it.unimi.dsi.fastutil.longs.LongOpenHashSet drawn = new it.unimi.dsi.fastutil.longs.LongOpenHashSet(chosen.size());
        for (Chosen tile : chosen) {
            drawn.add(tile.key());
        }
        shape.put("drawn", describeShape(FillShape.measure(drawn::contains, cameraX, cameraZ, farDistance, levelDistance)));
        return shape;
    }

    private static Map<String, Object> describeShape(FillShape.Reading reading) {
        Map<String, Object> described = new LinkedHashMap<>();
        described.put("reach", java.util.Arrays.stream(reading.reach()).boxed().toList());
        described.put("reachSpread", reading.reachSpread());
        described.put("detail", java.util.Arrays.stream(reading.detail()).boxed().toList());
        described.put("detailSpread", reading.detailSpread());
        return described;
    }

    /** For QA: every stored tile's revision, visited and predicted, to tell land kept from land lost or written again. */
    Map<String, Map<Long, Long>> revisions() {
        Map<String, Map<Long, Long>> revisions = new LinkedHashMap<>();
        revisions.put("visited", store.revisions());
        PredictedLand guessing = predicted;
        if (guessing != null) {
            revisions.put("predicted", guessing.revisions());
        }
        return revisions;
    }

    /**
     * The seam over the square of chunks round the camera it follows: how many chunks that is, and
     * in how many far land and far water are wholly gone.
     */
    private Map<String, Object> seamCounts() {
        int land = 0;
        int water = 0;
        int radius = Math.max(seamRadius, 0);
        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                land += seam.fullyCovered(seamCentreX + dx, seamCentreZ + dz) ? 1 : 0;
                water += seam.waterCovered(seamCentreX + dx, seamCentreZ + dz) ? 1 : 0;
            }
        }
        Map<String, Object> counts = new LinkedHashMap<>();
        counts.put("seamChunks", (radius * 2 + 1) * (radius * 2 + 1));
        counts.put("seamLandCovered", land);
        counts.put("seamWaterCovered", water);
        return counts;
    }

    /**
     * For QA: the seam over the square round the camera, a row of characters per chunk row from
     * north to south. '.' the chunk isn't loaded, ' ' the near renderer's rule leaves it out, 't'
     * its top section isn't drawn yet, 'w' far water is gone but far land stays, 'L' both are gone,
     * and in lower case the same while still fading.
     */
    List<String> seamPicture(NearTerrain near, ClientLevel level, CameraView camera) {
        List<String> rows = new ArrayList<>();
        int radius = near.renderDistanceChunks();
        int centreX = (int) Math.floor(camera.x()) >> 4;
        int centreZ = (int) Math.floor(camera.z()) >> 4;
        for (int dz = -radius; dz <= radius; dz++) {
            StringBuilder row = new StringBuilder();
            for (int dx = -radius; dx <= radius; dx++) {
                int chunkX = centreX + dx;
                int chunkZ = centreZ + dz;
                char mark;
                if (level.getChunkSource().getChunk(chunkX, chunkZ, ChunkStatus.FULL, false) == null) {
                    mark = '.';
                } else if (!nearDrawsChunk(nearReach(near, radius), camera, chunkX, chunkZ, radius)) {
                    mark = ' ';
                } else if (seam.fullyCovered(chunkX, chunkZ)) {
                    mark = 'L';
                } else if (seam.value(chunkX, chunkZ) > 0) {
                    mark = 'l';
                } else if (seam.waterCovered(chunkX, chunkZ)) {
                    mark = 'w';
                } else if (seam.waterValue(chunkX, chunkZ) > 0) {
                    mark = 'v';
                } else {
                    mark = 't';
                }
                row.append(dx == 0 && dz == 0 ? '@' : mark);
            }
            rows.add(row.toString());
        }
        return rows;
    }

    /** For QA: the first few tiles a jump's hold waits for, with what each of their children lacks. */
    private List<String> describeHeldFor() {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < heldFor.size() && i < 8; i++) {
            long key = heldFor.getLong(i);
            StringBuilder line = new StringBuilder(TileKey.describe(key));
            line.append(meshes.containsKey(key) ? " meshed" : " unmeshed").append(land.coversWhole(key) ? " whole" : "");
            if (TileKey.level(key) > 0) {
                for (int quadrant = 0; quadrant < 4; quadrant++) {
                    long child = TileKey.child(key, quadrant);
                    TileMeta meta = land.meta(child);
                    line.append(" | ").append(!land.present(child) ? "absent" : meta == null ? "unstored" : meta.empty() ? "empty"
                        : meshes.containsKey(child) ? "meshed" : inFlight.contains(child) ? "inflight" : "waiting");
                }
            }
            lines.add(line.toString());
        }
        return lines;
    }

    /** Deletes what is stored for this dimension when the session closes (Clear far terrain). */
    void deleteOnClose() {
        deleteOnClose = true;
    }

    @Override
    public void close() {
        SavedLand reading = savedLand;
        if (reading != null) {
            savedLand = null;
            reading.close();
        }
        storage.stop();
        PredictedLand guessing = predicted;
        if (guessing != null) {
            guessing.stop();
        }
        // Tasks not started are dropped (meshes and predictions are made again next time; nothing
        // in them is stored yet). Those running are let finish, not interrupted: an interrupt
        // closes the file a task is reading and loses what it was about to write.
        meshPool.getQueue().clear();
        meshPool.shutdown();
        chooser.shutdownNow();
        try {
            storageThread.join(10_000L);
            if (!meshPool.awaitTermination(CLOSE_WAIT_SECONDS, TimeUnit.SECONDS)) {
                LiteLightsMod.LOG.warn("Far terrain's workers were still busy as it closed");
            }
            if (!closer.finish(CLOSE_WAIT_SECONDS)) {
                LiteLightsMod.LOG.warn("Far terrain was still closing earlier predictions as it closed");
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        if (guessing != null) {
            guessing.close();
        }
        if (deleteOnClose) {
            try {
                store.delete();
            } catch (IOException failure) {
                LiteLightsMod.LOG.error("Couldn't delete far terrain in {}", store.folder(), failure);
            }
        }
        gpu.close();
        openDraws.close();
        seamDraws.close();
        cardDraws.close();
        waterDraws.close();
        lightDraws.close();
        meshes.clear();
        results.clear();
    }
}
