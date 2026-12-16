package com.thenathe.litelights.render.feature.farterrain.land;

import com.thenathe.litelights.api.LiteLightsApi;
import com.thenathe.litelights.api.LiteLightsMod;
import com.thenathe.litelights.render.feature.farterrain.seed.Canopies;
import com.thenathe.litelights.render.feature.farterrain.seed.Decorations;
import com.thenathe.litelights.render.feature.farterrain.seed.PredictionInputs;
import com.thenathe.litelights.render.feature.farterrain.seed.TerrainSampler;
import com.thenathe.litelights.render.feature.farterrain.seed.TileIds;
import it.unimi.dsi.fastutil.HashCommon;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReferenceArray;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Seed generation's land for one world and dimension (docs/FAR-TERRAIN.md, "Seed generation"):
 * tiles predicted from the seed ({@link TerrainSampler}) on far terrain's background threads, kept
 * in a store of their own beside the visited one, under a folder named for what they were made
 * with (the seed and the generation's fingerprint), so a new seed or new mods start a new
 * prediction and never mix with an old one. {@link LandView} puts the two together for drawing.
 *
 * <p><b>What is predicted, in what order.</b> Wherever the selection will split a tile (closer
 * than {@code levelDistance << level}), its four children are predicted together, so a tile never
 * splits into a part predicted and three parts missing. The fill goes in three steps, in the
 * owner's order (DECISIONS, seedgen-speed-115), worked out afresh round the camera at every plan, so
 * they follow the player: first the land near the camera, out to {@link #NEAR_RING_BLOCKS} past the
 * render distance, to its own detail; then one coarse pass over all the rest, the whole far distance
 * at a coarse level and then as finely as Detail Low draws it; then the rest refined to the chosen
 * Detail. Within a step the coarse cover comes first, nearest first, and then the tile drawn most
 * coarsely for its distance. A tile whose every column the player has already seen isn't predicted.
 *
 * <p><b>Refining past Detail.</b> With Keep refining on (FarLandSettings.refining), once the fill
 * is done the planner goes on in passes, each predicting land as a Detail twice as fine as the
 * last would want it ({@link #refinedDistance}), and far land is drawn at the passes' detail. Its
 * tasks come after all of the fill's, as many at once as its impact allows, and none while the
 * frame rate or the integrated server's tick is low ({@link Refining}). Before its passes, with
 * Features on, it puts the game's own features on the full-detail land drawn round the camera
 * ({@link Decorations}): each level-1 tile there predicted again, with its four children, with real
 * trees, ice spikes, boulders and plants in place of the stand-in trees; which are done is kept
 * in {@link #DECORATED_FILE}.
 *
 * <p><b>Cost.</b> Tasks go on the mesh pool behind every mesh, at most {@link #allowed} at a time;
 * in single player that falls by half while the integrated server's mean tick is over
 * {@link #BUSY_TICK_MILLIS} and rises by one while it is under {@link #EASY_TICK_MILLIS}, so the
 * game's own server keeps its 20 ticks.
 *
 * <p><b>Accuracy.</b> As visited land arrives, its columns are compared with what was predicted
 * for them (the ground's top, trees left out on both sides); far off is counted, and if most of
 * it is (a wrong seed, other world-generation mods) the predictions are flagged as not matching.
 *
 * <p><b>Progress and the first fill.</b> Each plan also walks the whole fill round the camera
 * ({@link FillProgress}) for the page's status, and the speed is the tiles predicted over the last
 * ten seconds. A prediction that starts empty is a first fill: a marker file in its folder says so
 * until the first two steps are done ({@link #firstSetBuilt}), so far terrain can hold its land back
 * meanwhile (FarLandSettings.waitForDetail), across a restart too.
 */
final class PredictedLand implements LandView.Predictions, AutoCloseable {
    /** The game's tick, 20 a second: the budget the integrated server's mean tick is measured against. */
    private static final double TICK_MILLIS = 50.0;
    /**
     * The server is under pressure once its mean tick takes 60 % of the tick, and easy again under
     * 30 %: halving the work can bring it from one to the other, and every reading taken while
     * predicting stayed under the lower one (DECISIONS, tidy-up for 1.0.14).
     */
    static final double BUSY_TICK_MILLIS = 0.6 * TICK_MILLIS;
    static final double EASY_TICK_MILLIS = 0.3 * TICK_MILLIS;
    /** Half the 100 ticks the server's mean is taken over, so each step shows in the mean before the next. */
    private static final long PRESSURE_STEP_MILLIS = 2_500L;
    private static final long PLAN_MILLIS = 500L;
    /** How often the plan runs while the camera stays and nothing is wanted. */
    private static final long IDLE_PLAN_MILLIS = 5_000L;
    private static final long FLUSH_MILLIS = 10_000L;
    private static final long HELD_BYTES = 24L << 20;
    /** The children of a parent are one task: this bit on the parent's key. */
    private static final long CHILDREN = 1L << 62;
    /** A level-1 tile and its children predicted again with the game's features: this bit on its key. */
    private static final long DECORATE = 1L << 61;
    /** In a prediction's folder: the level-1 tiles with the game's features on them, their keys one after another. */
    static final String DECORATED_FILE = "features-placed.bin";
    /** How far out features are placed at most, whatever the detail: past it a level-1 voxel is under a pixel or two. */
    private static final double MAX_FEATURE_DISTANCE = 2048.0;
    /** Visited tiles compared with a prediction made just for the comparison, in one session at most... */
    private static final int MAX_SAMPLED_COMPARISONS = 200;
    /** ...and with a prediction already stored, at most. */
    private static final int MAX_COMPARISONS = 4000;
    /** Columns compared before a verdict on whether predictions match (about twelve tiles of visited land). */
    private static final int VERDICT_COLUMNS = 12_000;
    /** In a prediction's folder while its first fill isn't built yet. */
    static final String FIRST_FILL_MARKER = "first-fill-pending";
    /** The fill's steps (FillPlan): the land near the camera, coarsest first, to its own detail... */
    static final int STEP_NEAR = 0;
    /** ...the coarsest pass alone over all the rest out to the Distance (Detail Low's levels)... */
    static final int STEP_COARSE = 1;
    /** ...far land shown, then the rest out to the Distance refined to the chosen Detail... */
    static final int STEP_REFINE = 2;
    /** ...and the land past the Distance, out to the First fill reach. */
    static final int STEP_BEYOND = 3;
    /** The fill's own steps, of those above. */
    static final int FILL_STEPS = 4;
    /** Then, with Keep refining on, the game's features on the land drawn at full detail... */
    static final int STEP_FEATURES = 4;
    /** ...and the passes past Detail. */
    static final int STEP_PASSES = 5;
    /**
     * Where the land past the Distance (STEP_BEYOND) is ordered: after Keep refining's features and
     * passes, so refining the land drawn never waits for land that isn't (seedgen-124: the land past
     * the Distance took minutes at 64k, which held refining back as long).
     */
    static final int BEYOND_RANK = STEP_PASSES + 1;
    /** More than this share of a second's frames slow, and the fill's workers halve. */
    static final double STUTTER_SHARE = 0.03;
    /** A frame slower than this isn't slow, however short the median. */
    static final double STUTTER_MIN_MILLIS = 8.0;
    /** How long refining stays paused after the frame rate or the server's tick was last low. */
    private static final long REFINE_RESUME_MILLIS = 3_000L;
    /**
     * How far past the render distance the first step reaches. There Detail Low draws land with
     * voxels two blocks wide, a few pixels from the ground; nearer it would show as blocky
     * (DECISIONS, seedgen-speed-115).
     */
    static final int NEAR_RING_BLOCKS = 256;
    /** The coarse pass's levels: as Detail Low draws land, a level coarser than Medium everywhere. */
    static final float COARSE_LEVEL_DISTANCE = FarLandSettings.Detail.LOW.levelDistance;
    /** The speed is the tiles predicted over this long. */
    private static final long SPEED_WINDOW_NANOS = 10_000_000_000L;

    private final FarStore store;
    private final FarStore visited;
    private final BlockPalette palette;
    private final BlockPalette sessionPalette;
    private final BlockLooks looks;
    private final PredictionInputs inputs;
    private final Canopies canopies;
    private final @Nullable Decorations decorations;
    /** Level-1 tiles with the game's features on them, by key mixed. */
    private final Set<Long> decorated = ConcurrentHashMap.newKeySet();
    private volatile boolean decoratedChanged;
    /** Level-1 tiles round the camera still waiting for the game's features, at the last plan. */
    private volatile int featuresWanted;
    private final AtomicLong tilesDecorated = new AtomicLong();
    private final ThreadPoolExecutor pool;
    /** Works out the plan, one at a time, off the render thread; its thread ends when idle. */
    private final ThreadPoolExecutor planner;
    private final AtomicBoolean planning = new AtomicBoolean();
    private final int minY;
    private final int worldHeight;
    private final int maxWorkers;
    private final ThreadLocal<TerrainSampler> samplers;
    private final PredictedIds ids = new PredictedIds();
    private final Object writeLock = new Object();
    private final Set<Long> inFlight = ConcurrentHashMap.newKeySet();
    /** Of those, the refining passes' tasks. */
    private final Set<Long> refiningInFlight = ConcurrentHashMap.newKeySet();
    /** Tiles seen whole, by key mixed (as FarStore keeps its metas). */
    private final Set<Long> fullySeen = ConcurrentHashMap.newKeySet();
    /** Predicted tiles to predict again (invalidate), by key mixed, until written again. */
    private final Set<Long> stale = ConcurrentHashMap.newKeySet();
    private final ConcurrentLinkedQueue<Long> changed = new ConcurrentLinkedQueue<>();
    private final ConcurrentLinkedQueue<Long> toCompare = new ConcurrentLinkedQueue<>();
    private final Set<Long> compared = ConcurrentHashMap.newKeySet();
    private final AtomicInteger sampledComparisons = new AtomicInteger();
    private final AtomicInteger running = new AtomicInteger();
    private final AtomicLong tilesPredicted = new AtomicLong();
    private final AtomicLong sampleNanos = new AtomicLong();
    private final AtomicLong groundPredicted = new AtomicLong();
    private final long[] perLevel = new long[TileKey.MAX_LEVEL + 1];
    private final Accuracy accuracy = new Accuracy();
    /** Stored tiles predicted again other than for the game's features, in every prediction since the game started (QA: should stay 0). */
    private static final AtomicLong PREDICTED_AGAIN = new AtomicLong();
    private volatile boolean opened;
    private volatile boolean stopped;
    /** Written to disk for the last time (close); set under {@link #writeLock}, after which nothing is written. */
    private boolean closed;
    /** Tiles finished after {@link #close} and so not kept, in every prediction since the game started (QA: should stay 0). */
    private static final AtomicLong WRITTEN_AFTER_CLOSE = new AtomicLong();
    /** How long {@link #close} waits for the tiles being predicted to be written. */
    private static final long CLOSE_WAIT_MILLIS = 10_000L;
    private volatile @Nullable String problem;
    private volatile int allowed;
    /** The fill's workers allowed by the frames (stepFrames), with the server's tick's {@link #allowed}. */
    private volatile int frameAllowed;
    /** The frame back-off on for whole fills, every prediction's: off by default (far-122), on through FarLand.fillBackOffForQa. */
    private static volatile boolean frameBackOff;
    private volatile boolean lastStutter;
    private final long[] frameNanos = new long[2048];
    private int frameCount;
    private long lastFrameNanos;
    private long frameWindowStart;
    private long lastFrameStep;
    private long lastPlan;
    private long lastPressureStep;
    private long lastFlush = System.currentTimeMillis();
    private double planX = Double.NaN;
    private double planZ = Double.NaN;
    private volatile int wantedLast;
    private double lastTickMillis = -1.0;
    private double worstTickMillis;
    private final long openedAt = System.nanoTime();
    private long coverAt;
    private volatile FillProgress.Reading progress = FillProgress.Reading.empty();
    /** The refining pass being predicted (0 while the fill is still going or Keep refining is off). */
    private volatile int refinePass;
    /** The passes there can be for the last plan's Detail and choice. */
    private volatile int refinePasses;
    /** The current pass's walk of the fill, null without one. */
    private volatile FillProgress.@Nullable Reading passProgress;
    private long refinePausedUntil;
    /** Why refining is paused: "frames" or "server", or null while it isn't. */
    private volatile @Nullable String refinePausedBy;
    /** Tiles predicted at each of the last plans, for the speed: [nanos, count] pairs, oldest first. */
    private final ArrayDeque<long[]> speedSamples = new ArrayDeque<>();
    private volatile double tilesPerSecond = -1.0;
    /** The share of the first two steps' tiles done over the same window, for the first fill's time left. */
    private final ArrayDeque<double[]> shareSamples = new ArrayDeque<>();
    private volatile double sharePerSecond = -1.0;
    private volatile boolean firstFillPending;
    private volatile long firstSetAt;
    /** When the ground past the render distance was first all drawn within 0, 1, 2 and 3 levels of its detail (QA). */
    private final long[] withinExcessAt = new long[4];
    /** When each step of the fill was first done (QA). */
    private final long[] stepsDoneAt = new long[FILL_STEPS];

    /**
     * Opens the prediction in {@code folder} once {@code after} is done: the session's last closing
     * or deleting of predictions (FarLandSession.onCloser), so no earlier store of the same folder
     * still writes its regions while this one reads them.
     */
    PredictedLand(Path folder, FarStore visited, BlockPalette sessionPalette, BlockLooks looks, ClientLevel level, PredictionInputs inputs,
                  ThreadPoolExecutor pool, int minY, int worldHeight, CompletableFuture<?> after) {
        this.store = new FarStore(folder);
        this.visited = visited;
        this.palette = new BlockPalette(store.blocks(), store.biomes(), level);
        this.sessionPalette = sessionPalette;
        this.looks = looks;
        this.inputs = inputs;
        this.canopies = new Canopies(inputs.seed());
        this.decorations = Decorations.of(inputs, level.dimensionType());
        this.pool = pool;
        this.planner = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), runnable -> {
            Thread thread = new Thread(runnable, "LiteLights seed generation planner");
            thread.setDaemon(true);
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            return thread;
        });
        planner.allowCoreThreadTimeOut(true);
        this.minY = minY;
        this.worldHeight = worldHeight;
        this.maxWorkers = pool.getMaximumPoolSize();
        this.allowed = maxWorkers;
        this.frameAllowed = maxWorkers;
        boolean caveCulling = level.dimensionType().hasSkyLight();
        this.samplers = ThreadLocal.withInitial(() -> new TerrainSampler(inputs, minY, worldHeight, ids, canopies, caveCulling));
        Task open = new Task(-1.0, () -> {
            try {
                store.open();
                readDecorated();
                firstFillPending = firstFill(store);
                opened = true;
            } catch (IOException | RuntimeException failure) {
                problem = "Couldn't open seed generation's store: " + failure.getMessage();
                LiteLightsMod.LOG.error("Couldn't open seed generation's store in {}", store.folder(), failure);
            }
        });
        after.whenComplete((ignored, failure) -> {
            try {
                pool.execute(open);
            } catch (RejectedExecutionException closing) {
                // The session closed before this prediction could open: nothing to open for.
            }
        });
    }

    Path folder() {
        return store.folder();
    }

    /**
     * Whether this prediction's first fill is still to be built: its marker is there (a first fill
     * cut short), or nothing is stored yet, in which case the marker is written now. A prediction
     * already holding land without a marker (an earlier session's, or 1.1.1's) is shown as it is.
     */
    private static boolean firstFill(FarStore store) throws IOException {
        Path marker = store.folder().resolve(FIRST_FILL_MARKER);
        if (Files.exists(marker)) {
            return true;
        }
        if (store.tileCount() > 0) {
            return false;
        }
        Files.createDirectories(store.folder());
        Files.writeString(marker, "The first fill from the seed isn't built yet: far terrain waits for it.\n");
        return true;
    }

    /** Where the first step ends, from the camera: {@link #NEAR_RING_BLOCKS} past the near terrain. */
    static double nearRing(double nearDistance) {
        return nearDistance + NEAR_RING_BLOCKS;
    }

    /**
     * The step a task belongs to, by its tile's nearest distance: a tile of the coarse cover
     * ({@code cover}) or the splitting of a tile at this level. Near the camera everything is the
     * first step; past it the cover and every split Detail Low makes too are the second.
     */
    static int stepOf(int level, double distance, boolean cover, double nearRing) {
        if (distance < nearRing) {
            return STEP_NEAR;
        }
        if (cover || distance < COARSE_LEVEL_DISTANCE * (1 << level)) {
            return STEP_COARSE;
        }
        return STEP_REFINE;
    }

    /**
     * The first set of levels that Wait for detail waits for: the first two steps done, the
     * ground near the camera at its own detail and all the rest at least as fine as Detail Low draws
     * it. With no ground past the near terrain there is nothing to wait for.
     */
    static boolean firstSetBuilt(FillProgress.Reading reading) {
        return reading.areaNotDrawn() == 0.0 && reading.steps().firstTwoDone();
    }

    @Nullable String problem() {
        return problem;
    }

    // --- The view's side (any thread) ---

    @Override
    public boolean present(long key) {
        return opened && store.present(key);
    }

    @Override
    public @Nullable TileMeta meta(long key) {
        return opened ? store.meta(key) : null;
    }

    /** The predicted tile in the visited store's ids, so the mesher and the looks read it as they read visited land. */
    @Override
    public @Nullable TileVoxels read(long key) throws IOException {
        TileVoxels tile = opened ? store.read(key) : null;
        if (tile == null) {
            return null;
        }
        for (int i = 0; i < tile.states.length; i++) {
            int state = tile.states[i];
            if (state != 0) {
                tile.states[i] = ids.toSession(state);
            }
        }
        for (int i = 0; i < tile.biomes.length; i++) {
            tile.biomes[i] = ids.biomeToSession(tile.biomes[i]);
        }
        return tile;
    }

    /** A tile predicted, or one whose neighbour's edge changed with it; null when there is none. */
    @Nullable Long pollChanged() {
        return changed.poll();
    }

    /** A visited tile was written: compare it with the prediction for its ground, now and then. */
    void visitedChanged(long key) {
        if (TileKey.level(key) <= Accuracy.COMPARED_LEVELS && compared.size() < MAX_COMPARISONS && compared.add(key)) {
            toCompare.add(key);
        }
    }

    boolean matches() {
        return accuracy.verdict() != Boolean.FALSE;
    }

    /** The comparison's readings, for the status and QA. */
    Map<String, Object> accuracy() {
        return accuracy.describe();
    }

    // --- Planning (client thread, then the planner's) ---

    /**
     * Once a frame: steps the back-off by the integrated server's tick, and every half a second
     * (or when the camera has moved 32 blocks) has the planner work out what to predict next and
     * hand the most urgent to the workers, as many as are allowed to run.
     */
    void plan(double cameraX, double cameraZ, float farDistance, float reach, float levelDistance, double nearDistance, double serverTickMillis,
              long now, @Nullable Refining refining) {
        stepPressure(serverTickMillis, now);
        stepFrames(now);
        stepRefiningPause(refining, serverTickMillis, now);
        if (!opened || stopped) {
            return;
        }
        if (now - lastFlush > FLUSH_MILLIS) {
            lastFlush = now;
            pool.execute(new Task(FarTask.PREDICTIONS, 0.0, this::flush));
        }
        double moved = Double.isNaN(planX) ? Double.MAX_VALUE : Math.abs(cameraX - planX) + Math.abs(cameraZ - planZ);
        // With the fill round the camera done, the walks find nothing new until the camera moves:
        // planned only now and then (far-perf-120; they were most of seed generation's time on the render thread).
        boolean idle = wantedLast == 0 && inFlight.isEmpty() && toCompare.isEmpty();
        if (now - lastPlan < (idle ? IDLE_PLAN_MILLIS : PLAN_MILLIS) && moved < 32.0) {
            return;
        }
        if (!planning.compareAndSet(false, true)) {
            // The last plan is still being worked out.
            return;
        }
        lastPlan = now;
        planX = cameraX;
        planZ = cameraZ;
        try {
            planner.execute(() -> {
                try {
                    planAround(cameraX, cameraZ, farDistance, reach, levelDistance, nearDistance, refining);
                } catch (RuntimeException failure) {
                    problem = "Seed generation failed: " + failure;
                    LiteLightsMod.LOG.error("Seed generation's plan failed", failure);
                } finally {
                    planning.set(false);
                }
            });
        } catch (RejectedExecutionException closing) {
            planning.set(false);
        }
    }

    /**
     * Works out what to predict next round the camera and hands the most urgent to the workers:
     * on the planner thread, off the render thread (far-perf-120: at Ultra its two walks of the
     * fill took a few milliseconds each half second, on top of a frame).
     */
    private void planAround(double cameraX, double cameraZ, float farDistance, float reach, float levelDistance, double nearDistance,
                            @Nullable Refining refining) {
        measure(cameraX, cameraZ, farDistance, reach, levelDistance, nearDistance);
        float plannedDistance = measurePass(cameraX, cameraZ, farDistance, levelDistance, nearDistance, refining);
        FillPlan.Result plan = FillPlan.plan(this::done, cameraX, cameraZ, farDistance, reach, levelDistance, plannedDistance, nearDistance);
        List<Wanted> wanted = new ArrayList<>();
        for (FillPlan.Task task : plan.tasks()) {
            wanted.add(new Wanted(task.children() ? task.key() | CHILDREN : task.key(), task.priority(), task.withChildren(), task.refining(),
                task.step() == STEP_BEYOND));
        }
        if (plan.covered() && coverAt == 0) {
            coverAt = System.nanoTime();
        }
        int before = wanted.size();
        if (refining != null && refining.features() && decorations != null && progress.drawnComplete()) {
            planFeatures(cameraX, cameraZ, reach, Math.min(MAX_FEATURE_DISTANCE, plannedDistance * 4.0), wanted);
        }
        featuresWanted = wanted.size() - before;
        wantedLast = wanted.size();
        if (featuresWanted > 0) {
            wanted.sort((a, b) -> Double.compare(a.priority, b.priority));
        }
        // Only as many handed over as may run, the rest waiting here where the next plan can
        // reorder them; twice as many while nothing holds the workers back, so each has its next
        // task queued through the half second between plans rather than waiting for the next one
        // (DECISIONS, seedgen-speed-115). The pool's size keeps how many run.
        int workers = Math.min(allowed, frameAllowed);
        int handOver = workers >= maxWorkers ? workers * 2 : workers;
        // Refining waits for the fill out to the Distance, and runs only as widely as its impact allows.
        boolean fillWanted = false;
        for (Wanted next : wanted) {
            if (!next.refining && !next.beyond) {
                fillWanted = true;
                break;
            }
        }
        int refiningSlots = refining == null || fillWanted || refinePausedBy != null ? 0 : refining.workers();
        for (Wanted next : wanted) {
            if (inFlight.size() >= handOver) {
                break;
            }
            if (next.refining && refiningInFlight.size() >= refiningSlots) {
                continue;
            }
            if (inFlight.add(next.key)) {
                if (next.refining) {
                    refiningInFlight.add(next.key);
                }
                Runnable work = (next.key & DECORATE) != 0 ? () -> decorate(next.key) : () -> predict(next.key, next.withChildren);
                pool.execute(new Task(FarTask.PREDICTIONS, next.priority, work));
            }
        }
        if (!toCompare.isEmpty() && running.get() < allowed) {
            pool.execute(new Task(FarTask.PREDICTIONS, 1.0e6, this::compareSome));
        }
    }

    /** The fill's progress, its speed, and whether the first set of levels is built yet. */
    private void measure(double cameraX, double cameraZ, float farDistance, float reach, float levelDistance, double nearDistance) {
        FillProgress.Reading reading = FillProgress.measure(this::done, cameraX, cameraZ, farDistance, reach, levelDistance, nearDistance);
        progress = reading;
        long nanos = System.nanoTime();
        speedSamples.addLast(new long[] {nanos, tilesPredicted.get()});
        while (speedSamples.size() > 2 && nanos - speedSamples.peekFirst()[0] > SPEED_WINDOW_NANOS) {
            speedSamples.removeFirst();
        }
        long[] oldest = speedSamples.peekFirst();
        // Only once the window is mostly full: the first seconds' rate says little.
        tilesPerSecond = nanos - oldest[0] < SPEED_WINDOW_NANOS / 2 ? -1.0 : (tilesPredicted.get() - oldest[1]) / ((nanos - oldest[0]) / 1.0e9);
        double share = reading.steps().firstTwoShare();
        shareSamples.addLast(new double[] {nanos, share});
        while (shareSamples.size() > 2 && nanos - shareSamples.peekFirst()[0] > SPEED_WINDOW_NANOS) {
            shareSamples.removeFirst();
        }
        double[] first = shareSamples.peekFirst();
        sharePerSecond = nanos - first[0] < SPEED_WINDOW_NANOS / 2 ? -1.0 : (share - first[1]) / ((nanos - first[0]) / 1.0e9);
        for (int excess = 0; excess < withinExcessAt.length; excess++) {
            if (withinExcessAt[excess] == 0 && reading.area() > 0.0 && reading.areaNotDrawn() == 0.0 && reading.worstExcess() <= excess) {
                withinExcessAt[excess] = nanos;
            }
        }
        if (stepsDoneAt[STEP_NEAR] == 0 && reading.area() > 0.0 && reading.steps().nearWorstExcess() <= 0) {
            stepsDoneAt[STEP_NEAR] = nanos;
        }
        if (stepsDoneAt[STEP_COARSE] == 0 && reading.area() > 0.0 && firstSetBuilt(reading)) {
            stepsDoneAt[STEP_COARSE] = nanos;
        }
        if (stepsDoneAt[STEP_REFINE] == 0 && reading.wanted() > 0 && reading.steps().doneThrough(STEP_REFINE)) {
            stepsDoneAt[STEP_REFINE] = nanos;
        }
        if (stepsDoneAt[STEP_BEYOND] == 0 && reading.wanted() > 0 && reading.complete()) {
            stepsDoneAt[STEP_BEYOND] = nanos;
        }
        if (firstFillPending && firstSetBuilt(reading)) {
            firstFillPending = false;
            firstSetAt = nanos;
            Path marker = store.folder().resolve(FIRST_FILL_MARKER);
            pool.execute(new Task(-1.0, () -> {
                try {
                    Files.deleteIfExists(marker);
                } catch (IOException failure) {
                    LiteLightsMod.LOG.warn("Couldn't remove seed generation's first fill marker in {}: {}", store.folder(), failure.toString());
                }
            }));
        }
    }

    /**
     * With Keep refining on and the fill done, the refining pass's walk: once a pass is all
     * predicted round the camera the next one starts, up to the passes chosen. Returns the level
     * distance the plan wants land at: Detail's, or the current pass's.
     */
    private float measurePass(double cameraX, double cameraZ, float farDistance, float levelDistance, double nearDistance, @Nullable Refining refining) {
        if (refining == null) {
            refinePass = 0;
            refinePasses = 0;
            passProgress = null;
            return levelDistance;
        }
        int most = passesPossible(levelDistance, refining.passes());
        refinePasses = most;
        refinePass = Math.min(refinePass, most);
        if (most == 0 || !progress.drawnComplete()) {
            // The fill comes first; a pass already reached stays, so far land doesn't coarsen while it catches up.
            return refinedDistance(levelDistance, refinePass);
        }
        if (refinePass == 0) {
            refinePass = 1;
        }
        FillProgress.Reading pass = FillProgress.measure(this::done, cameraX, cameraZ, farDistance, farDistance, refinedDistance(levelDistance, refinePass),
            nearDistance);
        if (pass.complete() && refinePass < most) {
            refinePass++;
            pass = FillProgress.measure(this::done, cameraX, cameraZ, farDistance, farDistance, refinedDistance(levelDistance, refinePass), nearDistance);
        }
        passProgress = pass;
        return refinedDistance(levelDistance, refinePass);
    }

    /**
     * The level-1 tiles drawn round the camera (closer than {@code reach}) still without the game's
     * features, nearest first, ahead of the refining passes: each predicted already, so this only
     * replaces stand-in trees with real ones.
     */
    private void planFeatures(double cameraX, double cameraZ, float fillReach, double reach, List<Wanted> wanted) {
        int span = TileKey.span(1);
        int minX = (int) Math.floor((cameraX - reach) / span);
        int maxX = (int) Math.floor((cameraX + reach) / span);
        int minZ = (int) Math.floor((cameraZ - reach) / span);
        int maxZ = (int) Math.floor((cameraZ + reach) / span);
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                long key = TileKey.of(1, x, z);
                double distance = distance(key, cameraX, cameraZ);
                if (distance >= reach || decorated.contains(HashCommon.mix(key)) || store.meta(key) == null) {
                    continue;
                }
                wanted.add(new Wanted(key | DECORATE, FillPlan.priority(STEP_FEATURES, 1, distance, fillReach), 0, true, false));
            }
        }
    }

    /** Detail's level distance doubled for each pass, no further than FarLandSettings.MAX_REFINED_LEVEL_DISTANCE. */
    static float refinedDistance(float levelDistance, int pass) {
        float distance = levelDistance;
        for (int i = 0; i < pass && distance * 2 <= FarLandSettings.MAX_REFINED_LEVEL_DISTANCE; i++) {
            distance *= 2;
        }
        return distance;
    }

    /** The passes that can be made from this level distance, of those chosen: each doubles it, up to the furthest. */
    static int passesPossible(float levelDistance, int chosen) {
        int passes = 0;
        float distance = levelDistance;
        while (passes < chosen && distance * 2 <= FarLandSettings.MAX_REFINED_LEVEL_DISTANCE) {
            distance *= 2;
            passes++;
        }
        return passes;
    }

    /**
     * Pauses refining while the frame rate is under its floor or the integrated server's tick is
     * busy, and for {@link #REFINE_RESUME_MILLIS} after, so it doesn't start and stop with every
     * reading. The fill itself goes on as before.
     */
    private void stepRefiningPause(@Nullable Refining refining, double serverTickMillis, long now) {
        if (refining == null) {
            refinePausedUntil = 0;
            refinePausedBy = null;
            return;
        }
        if (serverTickMillis > BUSY_TICK_MILLIS) {
            refinePausedUntil = now + REFINE_RESUME_MILLIS;
            refinePausedBy = "server";
        } else if (refining.slowFrames()) {
            refinePausedUntil = now + REFINE_RESUME_MILLIS;
            refinePausedBy = "frames";
        } else if (now >= refinePausedUntil) {
            refinePausedBy = null;
        }
    }

    /** For QA: whether a tile is predicted and stored, or seen whole by the player so it needs no prediction. */
    boolean storedOrSeen(long key) {
        return opened && (store.meta(key) != null || fullySeen.contains(HashCommon.mix(key)));
    }

    /** For QA: every predicted tile's key with its revision. */
    Map<Long, Long> revisions() {
        return opened ? store.revisions() : Map.of();
    }

    private boolean done(long key) {
        if (!stale.isEmpty() && stale.contains(HashCommon.mix(key))) {
            return false;
        }
        return store.meta(key) != null || fullySeen.contains(HashCommon.mix(key));
    }

    /**
     * Land in a rectangle of block columns to predict again (far terrain's API, invalidate): every
     * predicted tile over it, at every level, counts as not done until it is written again, and its
     * features are placed again.
     */
    void invalidate(int minX, int minZ, int maxX, int maxZ) {
        for (int level = 0; level <= TileKey.MAX_LEVEL; level++) {
            int span = TileKey.span(level);
            for (int x = Math.floorDiv(minX, span); x <= Math.floorDiv(maxX, span); x++) {
                for (int z = Math.floorDiv(minZ, span); z <= Math.floorDiv(maxZ, span); z++) {
                    long key = TileKey.of(level, x, z);
                    if (store.meta(key) != null) {
                        stale.add(HashCommon.mix(key));
                    }
                    if (level == 1 && decorated.remove(HashCommon.mix(key))) {
                        decoratedChanged = true;
                    }
                }
            }
        }
        wantedLast = Math.max(wantedLast, 1);
    }

    /**
     * The level the whole far distance is first covered at: tiles about a quarter of the distance
     * across (level 5, 1,024 blocks, at 4 km), a few dozen tiles that take seconds.
     */
    static int topLevel(float farDistance) {
        int level = 0;
        while (level < TileKey.MAX_LEVEL && TileKey.span(level) * 4 < farDistance) {
            level++;
        }
        return Math.max(level, TerrainSampler.GRID_LEVEL);
    }

    private static double distance(long key, double cameraX, double cameraZ) {
        return FillPlan.nearest(key, cameraX, cameraZ);
    }

    /**
     * The fill's back-off on stuttering frames (far-batch-121, far-122): the frames of each second
     * against their own median; when more than {@link #STUTTER_SHARE} of them take over half as
     * long again as the median (and {@link #STUTTER_MIN_MILLIS} at least, so a fast game's jitter
     * doesn't count), the fill's workers halve, a step every {@link #PRESSURE_STEP_MILLIS} at most,
     * and grow back by one a step while frames are even. Never below one worker: a first fill only
     * slows, it never stops. Off until a fair A/B shows it helps (far-122): the A/B switch
     * {@code farland.fillbackoff} turns it on frame by frame, FarLand's QA hook for whole fills.
     */
    private void stepFrames(long now) {
        long nanos = System.nanoTime();
        if (lastFrameNanos != 0 && frameCount < frameNanos.length) {
            frameNanos[frameCount++] = nanos - lastFrameNanos;
        }
        lastFrameNanos = nanos;
        if (now - frameWindowStart < 1000L) {
            return;
        }
        frameWindowStart = now;
        boolean stuttering = stutters(frameNanos, frameCount);
        frameCount = 0;
        lastStutter = stuttering;
        if (!frameBackOff && !LiteLightsApi.passes().abFlipped("farland.fillbackoff")) {
            frameAllowed = maxWorkers;
            return;
        }
        if (now - lastFrameStep < PRESSURE_STEP_MILLIS) {
            return;
        }
        if (stuttering && frameAllowed > 1) {
            frameAllowed = Math.max(1, frameAllowed / 2);
            lastFrameStep = now;
        } else if (!stuttering && frameAllowed < maxWorkers) {
            frameAllowed++;
            lastFrameStep = now;
        }
    }

    /** Whether more than STUTTER_SHARE of these frame times are over half as long again as their median (and STUTTER_MIN_MILLIS). */
    static boolean stutters(long[] frameNanos, int count) {
        if (count < 10) {
            return false;
        }
        long[] sorted = java.util.Arrays.copyOf(frameNanos, count);
        java.util.Arrays.sort(sorted);
        long median = sorted[count / 2];
        long limit = Math.max(median + median / 2, (long) (STUTTER_MIN_MILLIS * 1.0e6));
        int slow = 0;
        for (int i = 0; i < count; i++) {
            if (sorted[i] > limit) {
                slow++;
            }
        }
        return slow > count * STUTTER_SHARE;
    }

    /** For QA: the fill's frame back-off on or held off, for this prediction and any made after. */
    static void frameBackOff(boolean on) {
        frameBackOff = on;
    }

    /** The integrated server's tick against the thresholds, a step every two and a half seconds at most. */
    private void stepPressure(double tickMillis, long now) {
        lastTickMillis = tickMillis;
        if (tickMillis < 0) {
            allowed = maxWorkers;
            return;
        }
        worstTickMillis = Math.max(worstTickMillis, tickMillis);
        if (now - lastPressureStep < PRESSURE_STEP_MILLIS) {
            return;
        }
        if (tickMillis > BUSY_TICK_MILLIS && allowed > 0) {
            allowed /= 2;
            lastPressureStep = now;
        } else if (tickMillis < EASY_TICK_MILLIS && allowed < maxWorkers) {
            allowed++;
            lastPressureStep = now;
        }
    }

    // --- The work (background threads) ---

    /**
     * A task to hand over: a tile, or a parent's children ({@link #CHILDREN}), with those of them
     * made with their own children, and whether it is a refining pass's.
     */
    private record Wanted(long key, double priority, int withChildren, boolean refining, boolean beyond) {
    }

    /**
     * Keep refining's choices for a plan (FarLandSettings.refining): the passes past Detail, how
     * many of its tasks may run at once, whether the frame rate is under its pause floor now, and
     * whether the game's features are put on the land drawn at full detail first.
     */
    record Refining(int passes, int workers, boolean slowFrames, boolean features) {
        /** Under the floor, or the frame rate limit if that is lower, less a tenth; 0 frames a second isn't a reading yet. */
        static boolean framesSlow(int framesPerSecond, int limit, int floor) {
            return framesPerSecond > 0 && framesPerSecond < Math.min(floor, limit) * 0.9;
        }
    }

    private final class Task extends FarTask {
        private final Runnable work;

        /** Work ahead of every mesh (opening the store), at a priority below any mesh's. */
        Task(double priority, Runnable work) {
            this(FarTask.MESHES, priority, work);
        }

        Task(int rank, double priority, Runnable work) {
            super(rank, priority);
            this.work = work;
        }

        @Override
        public void run() {
            if (stopped) {
                return;
            }
            running.incrementAndGet();
            try {
                work.run();
            } catch (Throwable failure) {
                problem = "Seed generation failed: " + failure;
                LiteLightsMod.LOG.error("Seed generation failed", failure);
            } finally {
                running.decrementAndGet();
            }
        }
    }

    /**
     * Predicts a tile, or the four children of a parent, and writes them together; children marked
     * in {@code withChildren} (a level-1 tile's quadrants, madeWithChildren) with their own children.
     */
    private void predict(long work, int withChildren) {
        try {
            boolean children = (work & CHILDREN) != 0;
            long key = work & ~CHILDREN;
            List<Long> keys = new ArrayList<>(4);
            if (children) {
                for (int quadrant = 0; quadrant < 4; quadrant++) {
                    keys.add(TileKey.child(key, quadrant));
                }
            } else {
                keys.add(key);
            }
            Map<Long, TileVoxels> made = new LinkedHashMap<>();
            for (int i = 0; i < keys.size(); i++) {
                long tile = keys.get(i);
                if (stopped || done(tile)) {
                    continue;
                }
                if (seenWhole(tile)) {
                    fullySeen.add(HashCommon.mix(tile));
                    continue;
                }
                long started = System.nanoTime();
                if (children && (withChildren & 1 << i) != 0) {
                    TileVoxels[] family = samplers.get().sampleWithChildren(tile);
                    made.put(tile, family[0]);
                    for (int quadrant = 0; quadrant < 4; quadrant++) {
                        long child = TileKey.child(tile, quadrant);
                        if (done(child)) {
                            continue;
                        }
                        if (seenWhole(child)) {
                            fullySeen.add(HashCommon.mix(child));
                            continue;
                        }
                        made.put(child, family[quadrant + 1]);
                    }
                } else {
                    made.put(tile, samplers.get().sample(tile));
                }
                sampleNanos.addAndGet(System.nanoTime() - started);
            }
            if (made.isEmpty()) {
                return;
            }
            // Written even if the prediction stopped meanwhile: the work is done, and close waits for it.
            write(made, false);
        } finally {
            inFlight.remove(work);
            refiningInFlight.remove(work);
        }
    }

    /**
     * Stores tiles just predicted. {@code withFeatures} marks the game's features put on land
     * already predicted (decorate), the one way a stored tile is meant to be made again; any
     * other tile found already stored is counted as predicted twice.
     */
    private boolean write(Map<Long, TileVoxels> made, boolean withFeatures) {
        synchronized (writeLock) {
            if (closed) {
                WRITTEN_AFTER_CLOSE.addAndGet(made.size());
                return false;
            }
            for (Map.Entry<Long, TileVoxels> entry : made.entrySet()) {
                long tile = entry.getKey();
                if (!withFeatures && store.meta(tile) != null && !stale.contains(HashCommon.mix(tile))) {
                    PREDICTED_AGAIN.incrementAndGet();
                }
                store.write(tile, entry.getValue(), ids);
                stale.remove(HashCommon.mix(tile));
                int level = TileKey.level(tile);
                synchronized (perLevel) {
                    perLevel[level]++;
                }
                tilesPredicted.incrementAndGet();
                groundPredicted.addAndGet((long) TileKey.span(level) * TileKey.span(level));
                changed.add(tile);
                changed.add(TileKey.neighbour(tile, 0, -1));
                changed.add(TileKey.neighbour(tile, 0, 1));
                changed.add(TileKey.neighbour(tile, -1, 0));
                changed.add(TileKey.neighbour(tile, 1, 0));
            }
            return true;
        }
    }

    /**
     * A level-1 tile and its children predicted again with the game's features on them
     * (TerrainSampler.sampleDecorated); children the player has seen whole are left as they are.
     */
    private void decorate(long work) {
        long key = work & ~DECORATE;
        try {
            if (stopped || decorations == null || seenWhole(key)) {
                decorated.add(HashCommon.mix(key));
                return;
            }
            long started = System.nanoTime();
            TileVoxels[] family = samplers.get().sampleDecorated(key, decorations);
            sampleNanos.addAndGet(System.nanoTime() - started);
            Map<Long, TileVoxels> made = new LinkedHashMap<>();
            made.put(key, family[0]);
            for (int quadrant = 0; quadrant < 4; quadrant++) {
                long child = TileKey.child(key, quadrant);
                if (!seenWhole(child)) {
                    made.put(child, family[quadrant + 1]);
                }
            }
            if (write(made, true)) {
                decorated.add(HashCommon.mix(key));
                decoratedChanged = true;
                tilesDecorated.incrementAndGet();
            }
        } finally {
            inFlight.remove(work);
            refiningInFlight.remove(work);
        }
    }

    /** The level-1 tiles with features already, from {@link #DECORATED_FILE}: none where there is no file (a prediction from before). */
    private void readDecorated() {
        Path file = store.folder().resolve(DECORATED_FILE);
        if (!Files.exists(file)) {
            return;
        }
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
            long count = Files.size(file) / Long.BYTES;
            for (long i = 0; i < count; i++) {
                decorated.add(HashCommon.mix(in.readLong()));
            }
        } catch (IOException failure) {
            // Unreadable: the features are placed again, nothing else is lost.
            decorated.clear();
            LiteLightsMod.LOG.warn("Couldn't read which predicted land has features in {}: {}", store.folder(), failure.toString());
        }
    }

    private void writeDecorated() throws IOException {
        if (!decoratedChanged) {
            return;
        }
        decoratedChanged = false;
        Path file = store.folder().resolve(DECORATED_FILE);
        Path written = store.folder().resolve(DECORATED_FILE + ".new");
        Files.createDirectories(store.folder());
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(written)))) {
            for (long mixed : decorated) {
                out.writeLong(HashCommon.invMix(mixed));
            }
        }
        Files.move(written, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
    }

    /** Whether the player has seen every column of a tile already, so predicting it is wasted. */
    private boolean seenWhole(long key) {
        if (visited.meta(key) == null) {
            return false;
        }
        try {
            TileVoxels seen = visited.read(key);
            if (seen == null) {
                return false;
            }
            for (long word : seen.known) {
                if (word != -1L) {
                    return false;
                }
            }
            return true;
        } catch (IOException unreadable) {
            return false;
        }
    }

    private void flush() {
        synchronized (writeLock) {
            try {
                store.flush();
                store.trim(HELD_BYTES);
                writeDecorated();
            } catch (IOException | RuntimeException failure) {
                problem = "Couldn't write seed generation's land to disk: " + failure.getMessage();
                LiteLightsMod.LOG.error("Couldn't write seed generation's land to {}", store.folder(), failure);
            }
        }
    }

    /** Compares a few visited tiles with the prediction for their ground. */
    private void compareSome() {
        for (int i = 0; i < 4; i++) {
            Long key = toCompare.poll();
            if (key == null || stopped) {
                return;
            }
            try {
                TileVoxels seen = visited.read(key);
                if (seen == null || !seen.anyKnown()) {
                    continue;
                }
                if (TileKey.level(key) > 0 && knownColumns(seen) * 4 < TileVoxels.COLUMNS * 3) {
                    // A coarse tile fills in as the chunks under it arrive: compared once most of it is known.
                    compared.remove(key);
                    continue;
                }
                TileVoxels guessed;
                if (store.meta(key) != null) {
                    guessed = read(key);
                } else if (TileKey.level(key) > 0) {
                    // The coarse levels are compared for the readings alone: only against land already
                    // predicted, never sampled afresh (a coarse tile costs several level-0 ones), so
                    // they don't spend the samples level 0's verdict draws on.
                    continue;
                } else if (sampledComparisons.incrementAndGet() <= MAX_SAMPLED_COMPARISONS) {
                    guessed = toSession(samplers.get().sample(key));
                } else {
                    continue;
                }
                accuracy.add(seen, guessed, sessionPalette, looks, decorated.contains(HashCommon.mix(TileKey.parent(key))), inputs.seaLevel());
            } catch (IOException | RuntimeException failure) {
                LiteLightsMod.LOG.warn("Couldn't compare far terrain tile {} with its prediction: {}", TileKey.describe(key), failure.toString());
            }
        }
    }

    private static int knownColumns(TileVoxels tile) {
        int known = 0;
        for (long word : tile.known) {
            known += Long.bitCount(word);
        }
        return known;
    }

    private TileVoxels toSession(TileVoxels tile) {
        for (int i = 0; i < tile.states.length; i++) {
            if (tile.states[i] != 0) {
                tile.states[i] = ids.toSession(tile.states[i]);
            }
        }
        for (int i = 0; i < tile.biomes.length; i++) {
            tile.biomes[i] = ids.biomeToSession(tile.biomes[i]);
        }
        return tile;
    }

    // --- Ids ---

    /**
     * The predicted store's ids. Its name tables are its own (it can be cleared or replaced
     * without touching the visited store's), so reads go through a table from its ids to the
     * visited store's, made once per id from the names.
     */
    private final class PredictedIds implements TileIds {
        private final AtomicReferenceArray<Integer> blocks = new AtomicReferenceArray<>(1 << 20);
        private final AtomicReferenceArray<Short> biomes = new AtomicReferenceArray<>(1 << 15);

        @Override
        public int idOf(BlockState state) {
            return palette.idOf(state);
        }

        @Override
        public short biomeIdOf(Holder<Biome> biome) {
            return palette.biomeIdOf(biome);
        }

        @Override
        public int kind(int state) {
            return state == 0 ? AIR : looks.kind(toSession(state));
        }

        int toSession(int id) {
            if (id <= 0 || id >= blocks.length()) {
                return 0;
            }
            Integer known = blocks.get(id);
            if (known == null) {
                String name = store.blocks().nameOf(id);
                known = name == null ? 0 : visited.blocks().idOf(name);
                blocks.set(id, known);
            }
            return known;
        }

        short biomeToSession(short id) {
            if (id < 0) {
                return 0;
            }
            Short known = biomes.get(id);
            if (known == null) {
                String name = store.biomes().nameOf(id);
                known = (short) (name == null ? 0 : Math.min(visited.biomes().idOf(name), Short.MAX_VALUE));
                biomes.set(id, known);
            }
            return known;
        }
    }

    /**
     * How close predictions came to the land as it was really generated: each visited column's
     * ground (its highest solid or water voxel, trees and their trunks left out) against the
     * prediction's for the same column, and whether its biome is the same. Level 0 decides the
     * verdict; the coarser levels (1 to {@link #COMPARED_LEVELS}) are compared too, as the store built
     * them from the chunks against the tile predicted at that level, only in columns well inside
     * the land visited ({@link #wellInside}), for the readings alone (T1, seedspeed-137).
     */
    static final class Accuracy {
        /** The coarsest level whose visited tiles are compared; coarser ones hold too little visited land. */
        static final int COMPARED_LEVELS = 4;

        private final Reading[] levels = new Reading[COMPARED_LEVELS + 1];
        /**
         * Columns whose top is a tree (leaves or a log), seen and predicted, and both, for tiles
         * with the game's features ([1]) and with stand-in trees ([0]): how well the trees stand
         * where the real ones do.
         */
        private final long[] treesSeen = new long[2];
        private final long[] treesPredicted = new long[2];
        private final long[] treesBoth = new long[2];
        private final long[] treeColumns = new long[2];

        Accuracy() {
            for (int level = 0; level < levels.length; level++) {
                levels[level] = new Reading();
            }
        }

        synchronized void add(TileVoxels seen, TileVoxels guessed, BlockPalette palette, BlockKinds kinds, boolean withFeatures) {
            add(seen, guessed, palette, kinds, withFeatures, Integer.MIN_VALUE);
        }

        /** As above; {@code seaLevel} (a world height) splits the land above the sea from the rest, unknown as Integer.MIN_VALUE. */
        synchronized void add(TileVoxels seen, TileVoxels guessed, BlockPalette palette, BlockKinds kinds, boolean withFeatures, int seaLevel) {
            int level = seen.level;
            if (level > COMPARED_LEVELS || guessed.level != level) {
                return;
            }
            Reading reading = levels[level];
            int kind = withFeatures ? 1 : 0;
            for (int z = 0; z < TileVoxels.SIZE; z++) {
                for (int x = 0; x < TileVoxels.SIZE; x++) {
                    if (!seen.known(x, z) || level > 0 && !wellInside(seen, x, z)) {
                        continue;
                    }
                    int real = ground(seen, x, z, palette, kinds);
                    int predicted = ground(guessed, x, z, palette, kinds);
                    if (real < 0 || predicted < 0) {
                        continue;
                    }
                    int realTop = groundTop(seen, x, real, z);
                    int column = TileVoxels.column(x, z);
                    BlockState realBlock = palette.stateOf(seen.states[TileVoxels.index(x, real, z)]);
                    BlockState predictedBlock = palette.stateOf(guessed.states[TileVoxels.index(x, predicted, z)]);
                    reading.add(groundTop(guessed, x, predicted, z) - realTop, realTop + seen.minY, seaLevel,
                        seen.biomes[column] == guessed.biomes[column], realBlock, predictedBlock);
                    if (level > 0) {
                        continue;
                    }
                    boolean realTree = treeAbove(seen, x, z, real, palette, kinds);
                    boolean predictedTree = treeAbove(guessed, x, z, predicted, palette, kinds);
                    treeColumns[kind]++;
                    treesSeen[kind] += realTree ? 1 : 0;
                    treesPredicted[kind] += predictedTree ? 1 : 0;
                    treesBoth[kind] += realTree && predictedTree ? 1 : 0;
                }
            }
        }

        /**
         * A coarse visited column and the eight round it all known: a visited coarse column is known
         * where any of the columns under it was, so on the edge of the land visited its blocks come
         * from part of it only.
         */
        static boolean wellInside(TileVoxels tile, int x, int z) {
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    int nx = x + dx;
                    int nz = z + dz;
                    if (nx < 0 || nz < 0 || nx >= TileVoxels.SIZE || nz >= TileVoxels.SIZE || !tile.known(nx, nz)) {
                        return false;
                    }
                }
            }
            return true;
        }

        /** The ground's height in blocks over the tile's floor: where its land ends in its top voxel, at coarse levels. */
        private static int groundTop(TileVoxels tile, int x, int row, int z) {
            int voxel = 1 << tile.level;
            if (tile.level == 0) {
                return row;
            }
            return row * voxel + voxel - TileVoxels.inset(tile, TileVoxels.index(x, row, z));
        }

        /**
         * Whether the column holds a tree's leaves or log anywhere over its ground: snow lying on
         * a tree's top (a snow layer, or one folded into the leaves under it) doesn't hide it.
         */
        static boolean treeAbove(TileVoxels tile, int x, int z, int ground, BlockPalette palette, BlockKinds kinds) {
            for (int y = tile.height - 1; y > ground; y--) {
                int state = tile.states[TileVoxels.index(x, y, z)];
                if (state == 0 || kinds.kind(state) == BlockKinds.AIR) {
                    continue;
                }
                BlockState block = palette.stateOf(state);
                if (block.is(BlockTags.LEAVES) || block.is(BlockTags.LOGS)) {
                    return true;
                }
            }
            return false;
        }

        /** The ground's top row: trees, trunks and anything not a whole voxel left out. */
        static int ground(TileVoxels tile, int x, int z, BlockPalette palette, BlockKinds kinds) {
            for (int y = tile.height - 1; y >= 0; y--) {
                int state = tile.states[TileVoxels.index(x, y, z)];
                if (state == 0 || kinds.kind(state) == BlockKinds.AIR) {
                    continue;
                }
                BlockState block = palette.stateOf(state);
                if (block.is(BlockTags.LEAVES) || block.is(BlockTags.LOGS)) {
                    continue;
                }
                return y;
            }
            return -1;
        }

        /**
         * True when they match, false when under two in five columns have the predicted biome,
         * null before enough are compared. Biomes, not heights: the right seed gives every column
         * its biome but features the prediction leaves out (ice spikes, boulders) stand tall over
         * the ground, and a wrong seed's sea lies at the same height as the real one. Level 0 only.
         */
        synchronized @Nullable Boolean verdict() {
            Reading full = levels[0];
            if (full.columns < VERDICT_COLUMNS) {
                return null;
            }
            return full.sameBiome * 5 >= full.columns * 2;
        }

        synchronized Map<String, Object> describe() {
            Map<String, Object> state = levels[0].describe();
            String[] names = {"standIns", "features"};
            for (int kind = 0; kind < 2; kind++) {
                Map<String, Object> trees = new LinkedHashMap<>();
                trees.put("columns", treeColumns[kind]);
                trees.put("treeColumnsSeen", treesSeen[kind]);
                trees.put("treeColumnsPredicted", treesPredicted[kind]);
                trees.put("treeColumnsBoth", treesBoth[kind]);
                state.put("trees_" + names[kind], trees);
            }
            Map<String, Object> coarse = new LinkedHashMap<>();
            for (int level = 1; level < levels.length; level++) {
                if (levels[level].columns > 0) {
                    coarse.put("L" + level, levels[level].describe());
                }
            }
            state.put("coarse", coarse);
            return state;
        }
    }

    /**
     * One level's readings: heights (in blocks, a coarse voxel's top where its land ends), the land
     * above the sea on its own (sea columns are right nearly by themselves), the signed error in
     * bands of the real ground's height, the top block, snow on top, and the biome.
     */
    static final class Reading {
        /** Bands of the real ground over the sea level: under it, up to 32 over, up to 96 over, higher. */
        private static final int[] BAND_TOPS = {0, 32, 96, Integer.MAX_VALUE};
        private static final String[] BAND_NAMES = {"underSea", "to32", "to96", "higher"};

        long columns;
        long sameBiome;
        private long withinOne;
        private long withinFour;
        private int worst;
        private long absoluteSum;
        private long sameTop;
        private long land;
        private long landWithinOne;
        private long landWithinFour;
        private long snowSeen;
        private long snowPredicted;
        private long snowBoth;
        private final long[] bandColumns = new long[BAND_TOPS.length];
        private final long[] bandSigned = new long[BAND_TOPS.length];
        private final long[] bandHigher = new long[BAND_TOPS.length];
        private final long[] bandLower = new long[BAND_TOPS.length];

        void add(int signedOff, int realY, int seaLevel, boolean biomeSame, BlockState realBlock, BlockState predictedBlock) {
            int off = Math.abs(signedOff);
            columns++;
            if (biomeSame) {
                sameBiome++;
            }
            absoluteSum += off;
            if (off <= 1) {
                withinOne++;
            }
            if (off <= 4) {
                withinFour++;
            }
            worst = Math.max(worst, off);
            if (realBlock.getBlock() == predictedBlock.getBlock()) {
                sameTop++;
            }
            boolean realSnow = snowy(realBlock);
            boolean predictedSnow = snowy(predictedBlock);
            snowSeen += realSnow ? 1 : 0;
            snowPredicted += predictedSnow ? 1 : 0;
            snowBoth += realSnow && predictedSnow ? 1 : 0;
            if (seaLevel == Integer.MIN_VALUE) {
                return;
            }
            if (realY >= seaLevel) {
                land++;
                landWithinOne += off <= 1 ? 1 : 0;
                landWithinFour += off <= 4 ? 1 : 0;
            }
            int over = realY - seaLevel;
            int band = 0;
            while (over >= BAND_TOPS[band]) {
                band++;
            }
            bandColumns[band]++;
            bandSigned[band] += signedOff;
            bandHigher[band] += signedOff > 0 ? 1 : 0;
            bandLower[band] += signedOff < 0 ? 1 : 0;
        }

        private static boolean snowy(BlockState block) {
            return block.is(net.minecraft.world.level.block.Blocks.SNOW) || block.is(net.minecraft.world.level.block.Blocks.SNOW_BLOCK)
                || block.is(net.minecraft.world.level.block.Blocks.POWDER_SNOW);
        }

        Map<String, Object> describe() {
            Map<String, Object> state = new LinkedHashMap<>();
            state.put("columns", columns);
            state.put("sameBiome", share(sameBiome, columns));
            state.put("sameBiomeColumns", sameBiome);
            state.put("withinOneColumns", withinOne);
            state.put("withinFourColumns", withinFour);
            state.put("withinOne", share(withinOne, columns));
            state.put("withinFour", share(withinFour, columns));
            state.put("meanOff", columns == 0 ? 0.0 : absoluteSum / (double) columns);
            state.put("worst", worst);
            state.put("sameTopBlock", share(sameTop, columns));
            state.put("landColumns", land);
            state.put("landWithinOne", share(landWithinOne, land));
            state.put("landWithinFour", share(landWithinFour, land));
            Map<String, Object> bands = new LinkedHashMap<>();
            for (int band = 0; band < BAND_TOPS.length; band++) {
                if (bandColumns[band] == 0) {
                    continue;
                }
                Map<String, Object> reading = new LinkedHashMap<>();
                reading.put("columns", bandColumns[band]);
                reading.put("meanSigned", bandSigned[band] / (double) bandColumns[band]);
                reading.put("higher", share(bandHigher[band], bandColumns[band]));
                reading.put("lower", share(bandLower[band], bandColumns[band]));
                bands.put(BAND_NAMES[band], reading);
            }
            state.put("signedByBand", bands);
            state.put("snowSeen", snowSeen);
            state.put("snowPredicted", snowPredicted);
            state.put("snowBoth", snowBoth);
            return state;
        }

        private static double share(long part, long whole) {
            return whole == 0 ? 0.0 : part / (double) whole;
        }
    }

    // --- Status ---

    long tiles() {
        return store.tileCount();
    }

    long diskBytes() {
        return store.diskBytes();
    }

    /** Square kilometres of ground predicted this session, at any level. */
    double squareKilometres() {
        return groundPredicted.get() / 1.0e6;
    }

    int working() {
        return running.get() + inFlight.size();
    }

    boolean opened() {
        return opened;
    }

    /** The last plan's walk of the fill round the camera. */
    FillProgress.Reading progress() {
        return progress;
    }

    /** Tiles predicted a second over the last ten seconds, or -1 while that isn't known yet. */
    double tilesPerSecond() {
        return tilesPerSecond;
    }

    /** How fast the share of ground at its first-set detail grows, a second; -1 while not known. */
    double firstSetSharePerSecond() {
        return sharePerSecond;
    }

    /** Whether this is a first fill whose first set of levels isn't built yet. */
    boolean firstFillPending() {
        return opened && firstFillPending;
    }

    /** Workers allowed now, of the most there may be (fewer while the integrated server is busy). */
    int allowedWorkers() {
        return allowed;
    }

    /** Workers the fill's frame back-off allows now, of the most there may be. */
    int frameAllowedWorkers() {
        return frameAllowed;
    }

    int maxWorkers() {
        return maxWorkers;
    }

    double serverTickMillis() {
        return lastTickMillis;
    }

    /**
     * The level distance far land is drawn at: Detail's, or with Keep refining on the pass being
     * predicted's (its finer tiles show as they arrive, the coarser ones until then).
     */
    float drawnLevelDistance(float levelDistance, boolean refiningOn) {
        return refiningOn ? refinedDistance(levelDistance, refinePass) : levelDistance;
    }

    /** The game's features and structures on predicted land, or null where they can't be placed. */
    @Nullable Decorations decorations() {
        return decorations;
    }

    /** Level-1 tiles round the camera still waiting for the game's features. */
    int featuresWanted() {
        return featuresWanted;
    }

    /** The game's features left out because they can't be placed on predicted land (their biomes keep the stand-in trees). */
    int featuresLeftOut() {
        return decorations == null ? 0 : decorations.failures();
    }

    /** How far along placing the features round the camera is: the tiles given them this session, of those and the ones still wanted. */
    double featuresShare() {
        long placed = tilesDecorated.get();
        long all = placed + featuresWanted;
        return all == 0 ? 1.0 : placed / (double) all;
    }

    /** The refining pass being predicted, 0 before the first. */
    int refinePass() {
        return refinePass;
    }

    /** The passes there can be, for the Detail and choice of the last plan. */
    int refinePasses() {
        return refinePasses;
    }

    /** The current pass's walk of the fill, null without one. */
    FillProgress.@Nullable Reading passProgress() {
        return passProgress;
    }

    /** Why refining is paused now: "frames" or "server"; null while it isn't. */
    @Nullable String refinePausedBy() {
        return refinePausedBy;
    }

    /** Refining tasks handed to the workers and not done yet. */
    int refiningInFlight() {
        return refiningInFlight.size();
    }

    /** Prediction work is waiting while nothing of it runs: the workers are building meshes, which go first. */
    boolean waitingBehindMeshes() {
        return running.get() == 0 && !inFlight.isEmpty();
    }

    Map<String, Object> describe() {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("folder", store.folder().toString());
        state.put("opened", opened);
        state.put("fromWorld", inputs.fromWorld());
        state.put("seaLevel", inputs.seaLevel());
        state.put("tiles", store.tileCount());
        synchronized (perLevel) {
            for (int level = 0; level <= TileKey.MAX_LEVEL; level++) {
                state.put("predictedL" + level, perLevel[level]);
            }
        }
        state.put("tilesPredicted", tilesPredicted.get());
        state.put("predictedAgain", PREDICTED_AGAIN.get());
        state.put("sampleMillis", sampleNanos.get() / 1_000_000L);
        state.put("groundKm2", squareKilometres());
        state.put("wanted", wantedLast);
        state.put("inFlight", inFlight.size());
        state.put("tilesDecorated", tilesDecorated.get());
        state.put("openings", com.thenathe.litelights.render.feature.farterrain.seed.TerrainSampler.openings());
        state.put("featuresWanted", featuresWanted);
        state.put("decoratedKnown", decorated.size());
        Decorations placing = decorations;
        if (placing != null) {
            state.put("featureChunks", placing.chunks());
            state.put("featuresPlaced", placing.placed());
            state.put("featuresFailing", placing.failures());
            state.put("featuresFailingNames", placing.failingNames());
            state.put("structuresStarted", placing.structuresStarted());
            state.put("structurePiecesBuilt", placing.piecesBuilt());
        } else {
            state.put("featuresUnavailable", true);
        }
        state.put("refinePass", refinePass);
        state.put("refinePasses", refinePasses);
        state.put("refiningInFlight", refiningInFlight.size());
        state.put("refinePausedBy", refinePausedBy);
        FillProgress.Reading pass = passProgress;
        if (pass != null) {
            state.put("passWanted", pass.wanted());
            state.put("passDone", pass.done());
        }
        state.put("running", running.get());
        state.put("allowed", allowed);
        state.put("frameAllowed", frameAllowed);
        state.put("stuttering", lastStutter);
        state.put("frameBackOff", frameBackOff);
        state.put("maxWorkers", maxWorkers);
        state.put("serverTickMillis", lastTickMillis);
        state.put("worstServerTickMillis", worstTickMillis);
        state.put("coverSeconds", coverAt == 0 ? -1.0 : (coverAt - openedAt) / 1.0e9);
        FillProgress.Reading reading = progress;
        state.put("fillWanted", reading.wanted());
        state.put("fillDone", reading.done());
        state.put("fillNextLevel", reading.nextLevel());
        state.put("fillWorstExcess", reading.worstExcess());
        state.put("fillShareAtDetail", reading.shareWithin(0));
        state.put("fillShareWithinOne", reading.shareWithin(1));
        state.put("fillShareNotDrawn", reading.area() <= 0.0 ? 0.0 : reading.areaNotDrawn() / reading.area());
        state.put("tilesPerSecond", tilesPerSecond);
        state.put("firstFillPending", firstFillPending);
        state.put("firstSetSeconds", firstSetAt == 0 ? -1.0 : (firstSetAt - openedAt) / 1.0e9);
        for (int excess = 0; excess < withinExcessAt.length; excess++) {
            state.put("withinExcess" + excess + "Seconds", withinExcessAt[excess] == 0 ? -1.0 : (withinExcessAt[excess] - openedAt) / 1.0e9);
        }
        FillProgress.Steps steps = reading.steps();
        state.put("fillNextStep", steps.nextStep() + 1);
        state.put("fillNearShareAtDetail", steps.nearArea() <= 0.0 ? 1.0 : steps.nearAreaAtDetail() / steps.nearArea());
        state.put("fillRestShareAtCoarse", steps.restArea() <= 0.0 ? 1.0 : steps.restAreaAtCoarse() / steps.restArea());
        state.put("fillFirstTwoShare", steps.firstTwoShare());
        for (int step = 0; step < stepsDoneAt.length; step++) {
            state.put("step" + (step + 1) + "DoneSeconds", stepsDoneAt[step] == 0 ? -1.0 : (stepsDoneAt[step] - openedAt) / 1.0e9);
        }
        state.put("fullySeen", fullySeen.size());
        state.put("diskBytes", store.diskBytes());
        state.put("heldBytes", store.heldBytes());
        state.put("accuracy", accuracy.describe());
        state.put("matches", accuracy.verdict());
        state.put("problem", problem);
        return state;
    }

    /**
     * Stops planning, waits for the tiles being predicted to be written (up to
     * {@link #CLOSE_WAIT_MILLIS}), and writes the store to disk for the last time. Tasks still
     * queued return at once. Never on one of the pool's own threads while its tasks run there.
     * Closing twice does nothing more.
     */
    @Override
    public void close() {
        stopped = true;
        planner.shutdown();
        long deadline = System.currentTimeMillis() + CLOSE_WAIT_MILLIS;
        while (running.get() > 0 && System.currentTimeMillis() < deadline) {
            try {
                Thread.sleep(5L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (running.get() > 0) {
            LiteLightsMod.LOG.warn("Seed generation closed with {} tiles still being predicted; they are predicted again next time", running.get());
        }
        synchronized (writeLock) {
            if (closed) {
                return;
            }
            closed = true;
            if (opened) {
                try {
                    store.flush();
                    writeDecorated();
                } catch (IOException | RuntimeException failure) {
                    LiteLightsMod.LOG.error("Couldn't write seed generation's land to {}", store.folder(), failure);
                }
            }
        }
    }

    /** Stops and deletes this prediction (Clear predicted land). */
    void delete() {
        stopped = true;
        planner.shutdown();
        synchronized (writeLock) {
            closed = true;
            try {
                store.delete();
            } catch (IOException failure) {
                LiteLightsMod.LOG.error("Couldn't delete seed generation's land in {}", store.folder(), failure);
            }
        }
    }

    /** For a stop that keeps the session: no more tasks are started; those running still write what they make until {@link #close}. */
    void stop() {
        stopped = true;
        planner.shutdown();
    }

    int minY() {
        return minY;
    }

    int worldHeight() {
        return worldHeight;
    }
}
