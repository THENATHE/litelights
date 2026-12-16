package com.thenathe.litelights.render.feature.farterrain.land;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import com.thenathe.litelights.api.CameraView;
import com.thenathe.litelights.api.LiteLightsApi;
import com.thenathe.litelights.api.LiteLightsMod;
import com.thenathe.litelights.api.ModuleSettings.Fact;
import com.thenathe.litelights.api.ModuleSettings.FactTone;
import com.thenathe.litelights.api.ModuleSettings.Readout;
import com.thenathe.litelights.api.ModuleSettings.Step;
import com.thenathe.litelights.api.ModuleSettings.StepState;
import com.thenathe.litelights.api.WorldIdentity;
import com.thenathe.litelights.render.feature.farterrain.seed.GenerationFingerprint;
import com.thenathe.litelights.render.feature.farterrain.seed.InstalledGenerationData;
import com.thenathe.litelights.render.feature.farterrain.seed.NoticeAnswers;
import com.thenathe.litelights.render.feature.farterrain.seed.PredictionInputs;
import com.thenathe.litelights.render.feature.farterrain.seed.SeedEntryScreen;
import com.thenathe.litelights.render.feature.farterrain.seed.SelfCheck;
import com.thenathe.litelights.render.feature.farterrain.seed.SeedNoticeScreen;
import com.thenathe.litelights.render.feature.farterrain.seed.ServerSeeds;
import com.thenathe.litelights.render.feature.farterrain.seed.UnreadableData;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import org.jspecify.annotations.Nullable;

/**
 * Seed generation's coordinator (docs/FAR-TERRAIN.md, "Seed generation"): where the seed and the
 * world's generation come from, whether they can be trusted to match the server, the notice when
 * they may not, and starting and stopping predictions in the open far terrain session.
 *
 * <ul>
 *   <li><b>Single player and the LAN host:</b> the integrated server's own generator, random
 *   state and seed, taken on the server thread: no notice, nothing to check.</li>
 *   <li><b>A server with LiteLights' seed helper:</b> the seed and the server's world-generation
 *   fingerprint from the helper; no notice when the fingerprints agree, else one naming what differs.</li>
 *   <li><b>Another server:</b> a seed the player typed on the Far Terrain page, or the game's own
 *   {@code /seed} reply (its structured message, within 30 seconds of the player running it),
 *   kept per server. The client's own data is generated with; the notice says the server's mods
 *   can't be checked, whether the seed is the world's (against the seed hash every server sends),
 *   and which biomes the server has that this game hasn't.</li>
 * </ul>
 * The notice never blocks: Generate or No, remembered for the server (NoticeAnswers), and the
 * Far Terrain page can ask again.
 */
final class SeedGeneration {
    /**
     * Raised whenever the sampler's output changes, so predictions made before are made again (the
     * land visited, kept apart, stays). Kept at 1 by seedgen-speed-115: the rules it stopped running
     * reached only rock no face shows, so 1.1.4's predictions draw the same land and are kept. 2 for
     * 26.4, whose terrain step is new (carving and materials in one pass, per-block biomes).
     */
    static final int SAMPLER_VERSION = 2;
    private static final long CAPTURE_NANOS = 30_000_000_000L;
    /** The Doing now row is worked out again at most this often. */
    private static final long ACTIVITY_NANOS = 250_000_000L;
    static final String NOW = "litelights.option.far_terrain.seed_now.";
    /** For QA (FarLand.slowFramesForQa): the frame rate taken as under Keep refining's floor. */
    volatile boolean slowFramesForQa;
    /** The fill's steps in plain words, by PredictedLand.STEP_NEAR to STEP_BEYOND. */
    private static final String[] STEP_KEYS = {"step_near", "step_coarse", "step_refine", "step_beyond"};
    /** The Doing now picture's stages: the fill's four steps and, between the second and third, far land shown. */
    private static final String[] STAGE_KEYS = {"near", "coarse", "shown", "detail", "further"};

    /** OTHER_LAND: in single player, the world's generator made other land than predicted before anything was predicted ({@link SelfCheck}). */
    enum Phase { OFF, WAITING_FOR_HELPER, WAITING_FOR_SEED, PREPARING, ASKING, DECLINED, RUNNING, UNSUPPORTED, OTHER_LAND, MISMATCH, FAILED }

    /** What predictions start from, worked out away from the client thread; {@code notice} is null in single player. */
    private record Prepared(@Nullable PredictionInputs inputs, @Nullable String identity, @Nullable Notice notice,
                            @Nullable String unsupported) {
    }

    /**
     * What the notice would say on a server, and whether any of it is a warning (the seed or the
     * world generation can't be checked, or differs); {@code parts} the server's world-generation
     * mods and data packs as they stand here, null without the server's helper.
     */
    record Notice(List<Component> lines, boolean warns, @Nullable List<GenerationFingerprint.Part> parts) {
    }

    private final FarLandSettings settings;
    private @Nullable ServerSeeds seeds;
    private @Nullable ThreadPoolExecutor loader;
    private @Nullable FarLandSession session;
    private Phase phase = Phase.OFF;
    private @Nullable CompletableFuture<Prepared> preparing;
    private @Nullable Component problem;
    /** The connection the player answered the notice for, and the answer: Generate, or closed with Escape, hold until they leave. */
    private @Nullable Object answeredConnection;
    private boolean answeredGenerate;
    /** The connection No was answered on: the No isn't asked about again before the player leaves. */
    private @Nullable Object declinedConnection;
    private SeedNoticeScreen.@Nullable Answer pendingAnswer;
    private @Nullable List<Component> pendingNotice;
    /** The server's world-generation mods and data packs, for the page, from the last notice worked out on this connection. */
    private @Nullable List<GenerationFingerprint.Part> serverParts;
    private @Nullable Object serverPartsConnection;
    private @Nullable Prepared ready;
    private @Nullable Object installedDataConnection;
    private @Nullable CompletableFuture<InstalledGenerationData> installedData;
    private long captureUntil;
    private boolean mismatchSaid;
    private SeedHelperClient.@Nullable Reply helperReply;
    private @Nullable SeedActivity activity;
    private long activityAt;
    private @Nullable Object helperConnection;
    private long helperWaitUntil;
    private @Nullable Map<String, Object> mismatchReading;
    /** The last start-up check's answer (single player only), for QA. */
    private volatile SelfCheck.@Nullable Result selfCheck;

    SeedGeneration(FarLandSettings settings) {
        this.settings = settings;
    }

    Phase phase() {
        return phase;
    }

    // --- Each frame, with far terrain's session open ---

    void frame(FarLandSession open, ClientLevel level, CameraView camera) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!settings.seedGeneration.on()) {
            if (phase != Phase.OFF) {
                off();
            }
            return;
        }
        if (open != session) {
            // A new world or dimension: whatever was prepared was for the last one.
            reset();
            session = open;
        }
        if (phase == Phase.WAITING_FOR_HELPER && System.nanoTime() - helperWaitUntil > 0) {
            // No reply in time: go on with a seed the player gave, if any.
            phase = Phase.OFF;
        }
        if (phase == Phase.OFF && !open.clearingPredictions()) {
            begin(open.world(), level, minecraft);
        }
        if (phase == Phase.PREPARING && preparing != null && preparing.isDone()) {
            finishPreparing(minecraft);
        }
        if (phase == Phase.ASKING) {
            ask(minecraft);
        }
        if (phase == Phase.RUNNING) {
            PredictedLand predicted = open.predictions();
            if (predicted != null && !predicted.matches()) {
                mismatchReading = predicted.accuracy();
                open.stopPredictions();
                phase = Phase.MISMATCH;
                if (!mismatchSaid) {
                    mismatchSaid = true;
                    say(minecraft, Component.translatable("litelights.seed_generation.mismatch_chat"));
                }
                return;
            }
            open.planPredictions(camera, settings, minecraft.options.getEffectiveRenderDistance() * 16.0, serverTickMillis(minecraft),
                slowFramesForQa || framesSlow(minecraft, settings.refinePause.get()));
        }
    }

    private void begin(WorldIdentity world, ClientLevel level, Minecraft minecraft) {
        problem = null;
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server != null) {
            String dimension = world.dimension();
            int aroundX = minecraft.player == null ? 0 : minecraft.player.getBlockX();
            int aroundZ = minecraft.player == null ? 0 : minecraft.player.getBlockZ();
            preparing = server.submit(() -> fromServer(server, dimension))
                .thenApplyAsync(inputs -> {
                    if (inputs == null) {
                        return new Prepared(null, null, null, "noise");
                    }
                    if (!passesSelfCheck(inputs, aroundX, aroundZ)) {
                        return new Prepared(null, null, null, "self-check");
                    }
                    return new Prepared(inputs, identity(inputs, GenerationFingerprint.of(inputs.registries(), server.getPackRepository().getSelectedIds())),
                        null, null);
                }, loader());
            phase = Phase.PREPARING;
            return;
        }
        if (helperReply() == null && SeedHelperClient.ask(world.dimension())) {
            helperWaitUntil = System.nanoTime() + SeedHelperClient.WAIT_NANOS;
            phase = Phase.WAITING_FOR_HELPER;
            return;
        }
        OptionalLong seed = serverSeed(minecraft);
        if (seed.isEmpty()) {
            phase = Phase.WAITING_FOR_SEED;
            return;
        }
        long chosen = seed.getAsLong();
        String dimension = world.dimension();
        long hashed = seedHash(chosen);
        TreeSet<String> serverBiomes = new TreeSet<>();
        level.registryAccess().lookupOrThrow(Registries.BIOME).listElementIds().forEach(key -> serverBiomes.add(key.identifier().toString()));
        SeedHelperClient.Reply helper = helperReply();
        preparing = installedData(minecraft).thenApplyAsync(data -> {
            Optional<PredictionInputs> made = data.inputsFor(dimension, chosen);
            if (made.isEmpty()) {
                return new Prepared(null, null, null, "noise");
            }
            PredictionInputs inputs = made.get();
            GenerationFingerprint fingerprint = GenerationFingerprint.of(inputs.registries(), data.packs());
            Notice notice = notice(inputs, fingerprint, chosen, hashed, serverBiomes, helper);
            return new Prepared(inputs, identity(inputs, fingerprint), notice, null);
        }, loader());
        phase = Phase.PREPARING;
    }

    private void finishPreparing(Minecraft minecraft) {
        CompletableFuture<Prepared> done = preparing;
        preparing = null;
        Prepared prepared;
        try {
            prepared = done.join();
        } catch (RuntimeException failure) {
            Throwable cause = failure.getCause() != null ? failure.getCause() : failure;
            if (cause instanceof UnreadableData unreadable) {
                // The game has logged every entry that failed, and why, just before.
                problem = Component.translatable(NOW + "unreadable", modNames(unreadable.namespaces()));
                LiteLightsMod.LOG.error("Seed generation couldn't read this game's world-generation data from {}; the entries and why are in the "
                    + "registry loading errors above", unreadable.namespaces());
            } else {
                problem = Component.translatable(NOW + "failed.detail",
                    cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage());
                LiteLightsMod.LOG.error("Seed generation couldn't get ready", cause);
            }
            phase = Phase.FAILED;
            return;
        }
        if (prepared.inputs() == null) {
            phase = "self-check".equals(prepared.unsupported()) ? Phase.OTHER_LAND : Phase.UNSUPPORTED;
            return;
        }
        ready = prepared;
        Notice notice = prepared.notice();
        Object connection = minecraft.getConnection();
        if (notice != null) {
            serverParts = notice.parts();
            serverPartsConnection = connection;
        }
        if (notice == null || (answeredConnection == connection && answeredGenerate)) {
            start(minecraft);
            return;
        }
        if (answeredConnection == connection) {
            // Closed with Escape: not asked again until the player rejoins.
            phase = Phase.DECLINED;
            return;
        }
        SeedHelperClient.Reply helper = helperReply();
        switch (NoticeAnswers.next(remembered(minecraft), notice.warns(), helper != null && helper.seed() != null, declinedConnection == connection)) {
            case START -> start(minecraft);
            case DECLINE -> phase = Phase.DECLINED;
            case ASK -> {
                pendingNotice = notice.lines();
                phase = Phase.ASKING;
            }
        }
    }

    private void start(Minecraft minecraft) {
        Prepared prepared = ready;
        FarLandSession open = session;
        if (prepared == null || open == null || minecraft.level == null) {
            return;
        }
        open.startPredictions(prepared.inputs(), prepared.identity(), minecraft.level);
        phase = Phase.RUNNING;
        // Never the seed: where it came from and what predictions are kept under.
        LiteLightsMod.LOG.info("LiteLights: seed generation predicting {} from {}, kept as {}", prepared.inputs().dimension(),
            prepared.inputs().fromWorld() ? "the world's own generator" : "this game's own world-generation data", prepared.identity());
    }

    /** Shows the notice once nothing else is on screen, and acts on the answer when it comes. */
    private void ask(Minecraft minecraft) {
        SeedNoticeScreen.Answer answer = pendingAnswer;
        if (answer != null) {
            pendingAnswer = null;
            String address = address(minecraft);
            if (address != null && answer != SeedNoticeScreen.Answer.CLOSED) {
                ServerSeeds.Choice remembered = NoticeAnswers.remember(remembered(minecraft), answer);
                seeds().setChoice(address, remembered);
                LiteLightsMod.LOG.info("LiteLights: seed generation's notice answered {} for this server, remembered as {}", answer, remembered);
            }
            answeredGenerate = answer == SeedNoticeScreen.Answer.GENERATE;
            if (answer == SeedNoticeScreen.Answer.NO) {
                declinedConnection = minecraft.getConnection();
            } else {
                answeredConnection = minecraft.getConnection();
            }
            if (answeredGenerate) {
                start(minecraft);
            } else {
                phase = Phase.DECLINED;
            }
            return;
        }
        List<Component> notice = pendingNotice;
        if (notice != null && minecraft.gui.screen() == null && minecraft.player != null) {
            pendingNotice = null;
            minecraft.gui.setScreen(new SeedNoticeScreen(null, notice, chosen -> pendingAnswer = chosen));
        }
    }

    /** Seed generation switched off: predictions stop and stop showing; what was visited stays. */
    void off() {
        FarLandSession open = session;
        if (open != null) {
            open.stopPredictions();
        }
        reset();
    }

    /** The session closed (a new world, dimension, or far terrain off). */
    void sessionClosed() {
        reset();
        session = null;
    }

    private void reset() {
        phase = Phase.OFF;
        preparing = null;
        ready = null;
        pendingNotice = null;
        pendingAnswer = null;
        mismatchSaid = false;
    }

    /** Something about the seed changed (typed, captured, the helper replied): prepare again. */
    void seedChanged() {
        FarLandSession open = session;
        if (open != null) {
            open.stopPredictions();
        }
        answeredConnection = null;
        reset();
    }

    /** Deletes every prediction for this world and dimension and starts again. */
    void clear() {
        FarLandSession open = session;
        if (open != null) {
            open.clearPredictions();
        }
        reset();
    }

    // --- Where things come from ---

    /**
     * Off the client thread: a dozen columns predicted as the coarse tiles predict them against the
     * world's own generator (SelfCheck). The answer is logged either way and kept for QA.
     */
    private boolean passesSelfCheck(PredictionInputs inputs, int aroundX, int aroundZ) {
        SelfCheck.Result result = SelfCheck.run(inputs, aroundX, aroundZ);
        selfCheck = result;
        if (result.passed()) {
            LiteLightsMod.LOG.info("LiteLights: seed generation's start-up check: {} of {} columns as the world's generator makes them (worst {} off)",
                result.checked() - result.otherwise(), result.checked(), result.worstOff());
            return true;
        }
        LiteLightsMod.LOG.warn("LiteLights: seed generation stands down in {}: the world's generator made other land than predicted in {} of {} columns "
            + "(worst {} blocks off, {} blocks from the player); a mod is likely changing the land through the generator's own code",
            inputs.dimension(), result.otherwise(), result.checked(), result.worstOff(), result.worstAt());
        return false;
    }

    /** On the server thread: the dimension's own generator and random state, if made by the noise generator. */
    private static @Nullable PredictionInputs fromServer(IntegratedServer server, String dimension) {
        Identifier id = Identifier.tryParse(dimension);
        ServerLevel serverLevel = id == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, id));
        if (serverLevel == null) {
            return null;
        }
        ChunkGenerator generator = serverLevel.getChunkSource().getGenerator();
        if (!(generator instanceof NoiseBasedChunkGenerator noise)) {
            return null;
        }
        return new PredictionInputs(serverLevel.getSeed(), dimension, noise, serverLevel.getChunkSource().randomState(), server.registryAccess(),
            true, server.registryAccess(), server.getStructureTemplateManager(), serverLevel);
    }

    /** This client's own world generation, loaded once a connection, off the client thread. */
    private CompletableFuture<InstalledGenerationData> installedData(Minecraft minecraft) {
        Object connection = minecraft.getConnection();
        if (installedData == null || installedDataConnection != connection) {
            installedDataConnection = connection;
            Path datapacks = InstalledGenerationData.datapackFolder(FabricLoader.getInstance().getGameDir());
            installedData = CompletableFuture.supplyAsync(() -> InstalledGenerationData.load(datapacks, Runnable::run), loader());
        }
        return installedData;
    }

    /** The seed for this server: the helper's, else the one the player gave. */
    private OptionalLong serverSeed(Minecraft minecraft) {
        SeedHelperClient.Reply helper = helperReply();
        if (helper != null && helper.seed() != null) {
            return OptionalLong.of(helper.seed());
        }
        String address = address(minecraft);
        ServerSeeds.Entry entry = address == null ? null : seeds().get(address);
        return entry == null || entry.seed() == null ? OptionalLong.empty() : OptionalLong.of(entry.seed());
    }

    private SeedHelperClient.@Nullable Reply helperReply() {
        Minecraft minecraft = Minecraft.getInstance();
        return helperConnection == minecraft.getConnection() ? helperReply : null;
    }

    /** The helper's reply for this connection. */
    void helperReplied(SeedHelperClient.Reply reply) {
        Minecraft minecraft = Minecraft.getInstance();
        helperConnection = minecraft.getConnection();
        helperReply = reply;
        seedChanged();
    }

    /** What the player answered at the notice for this server: ASK when never, or not on a server. */
    private ServerSeeds.Choice remembered(Minecraft minecraft) {
        String address = address(minecraft);
        ServerSeeds.Entry entry = address == null ? null : seeds().get(address);
        return entry == null ? ServerSeeds.Choice.ASK : entry.choice();
    }

    /** The Far Terrain page's Ask again: the notice's answer for this server forgotten, and asked for afresh. */
    void askAgain() {
        String address = address(Minecraft.getInstance());
        if (address == null) {
            return;
        }
        seeds().setChoice(address, ServerSeeds.Choice.ASK);
        declinedConnection = null;
        seedChanged();
    }

    /**
     * Whether far land is held back now: Wait for detail is on, and this world's first fill from
     * the seed is running and hasn't built its first set of levels yet (PredictedLand.firstSetBuilt).
     */
    boolean holdsFarLand() {
        FarLandSession open = session;
        PredictedLand predicted = open == null ? null : open.predictions();
        return settings.seedGeneration.on() && settings.waitForDetail.on() && phase == Phase.RUNNING && predicted != null
            && predicted.firstFillPending();
    }

    /**
     * What the notice says on a server: the server's world-generation mods and data packs when its
     * helper says (missing ones and other versions marked), anything else that differs or can't be
     * checked, whether the seed is the world's, and the question. It warns unless the helper's
     * fingerprint agrees and the seed is the world's. Never the seed itself.
     */
    static Notice notice(PredictionInputs inputs, GenerationFingerprint mine, long seed, long serverSeedHash, TreeSet<String> serverBiomes,
                         SeedHelperClient.@Nullable Reply helper) {
        List<Component> lines = new ArrayList<>();
        boolean seedRight = BiomeManager.obfuscateSeed(seed) == serverSeedHash;
        TreeSet<String> missing = new TreeSet<>();
        inputs.registries().lookup(Registries.BIOME).ifPresent(mineBiomes -> {
            TreeSet<String> here = new TreeSet<>();
            mineBiomes.listElementIds().forEach(key -> here.add(key.identifier().toString()));
            for (String biome : serverBiomes) {
                if (!here.contains(biome)) {
                    missing.add(Identifier.parse(biome).getNamespace());
                }
            }
        });
        boolean warns = true;
        List<GenerationFingerprint.Part> parts = null;
        if (helper != null && helper.fingerprint() != null) {
            GenerationFingerprint theirs = GenerationFingerprint.of(helper.fingerprint());
            parts = mine.partsOf(theirs);
            if (!parts.isEmpty()) {
                lines.add(Component.translatable("litelights.seed_notice.mods", partsList(parts)));
            }
            List<GenerationFingerprint.Difference> differences = mine.differences(theirs);
            warns = !differences.isEmpty() || !seedRight || !missing.isEmpty();
            List<String> named = new ArrayList<>();
            for (GenerationFingerprint.Difference difference : differences) {
                // The server's own mods and packs are in the list above, marked.
                if ((difference.kind() == GenerationFingerprint.Difference.Kind.MOD || difference.kind() == GenerationFingerprint.Difference.Kind.PACK)
                    && difference.there() != null) {
                    continue;
                }
                named.add(difference.describe());
                if (named.size() == 8) {
                    named.add("and " + (differences.size() - 8) + " more");
                    break;
                }
            }
            if (!named.isEmpty()) {
                lines.add(Component.translatable("litelights.seed_notice.differs", String.join(", ", named)));
            } else if (!warns) {
                lines.add(Component.translatable("litelights.seed_notice.matches"));
            }
        } else {
            lines.add(Component.translatable("litelights.seed_notice.unchecked"));
        }
        lines.add(Component.translatable(seedRight ? "litelights.seed_notice.seed_right" : "litelights.seed_notice.seed_wrong"));
        if (!missing.isEmpty()) {
            lines.add(Component.translatable("litelights.seed_notice.biomes_missing", String.join(", ", missing)));
        }
        lines.add(Component.translatable("litelights.seed_notice.ask"));
        return new Notice(lines, warns, parts);
    }

    /** Matching the page's error and accent colours, for the mods missing here and those at another version. */
    private static final int MISSING_COLOUR = 0xFFEF7B62;
    private static final int OTHER_VERSION_COLOUR = 0xFFE8A33D;

    /**
     * The server's world-generation mods and data packs in one line, comma separated: each by the
     * name it has here (its id when it isn't installed) and the server's version; one missing here
     * in red with "(missing here)", one at another version in amber with the version here.
     */
    static Component partsList(List<GenerationFingerprint.Part> parts) {
        MutableComponent list = Component.empty();
        for (int i = 0; i < parts.size(); i++) {
            GenerationFingerprint.Part part = parts.get(i);
            if (i > 0) {
                list.append(", ");
            }
            Component name = part.pack() ? Component.translatable("litelights.seed_notice.part_pack", part.id())
                : Component.literal(modName(part.id()) + " " + part.there());
            list.append(switch (part.standing()) {
                case SAME -> name;
                case MISSING -> Component.translatable("litelights.seed_notice.part_missing", name).withColor(MISSING_COLOUR);
                case OTHER_VERSION -> Component.translatable("litelights.seed_notice.part_other", name, part.here()).withColor(OTHER_VERSION_COLOUR);
            });
        }
        return list;
    }

    private static String modName(String id) {
        return FabricLoader.getInstance().getModContainer(id).map(mod -> mod.getMetadata().getName()).orElse(id);
    }

    /** The folder name predictions are kept under: the dimension, the seed, the fingerprint and the sampler, hashed. */
    static String identity(PredictionInputs inputs, GenerationFingerprint fingerprint) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String text = inputs.dimension() + "\n" + inputs.seed() + "\n" + fingerprint.hash() + "\n" + SAMPLER_VERSION;
            return HexFormat.of().formatHex(digest.digest(text.getBytes(StandardCharsets.UTF_8))).substring(0, 16);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /**
     * The world's seed hash (vanilla's own, from BiomeManager.obfuscateSeed) when this client knows it. 26.4's servers no
     * longer send it, so without the seed helper the typed seed can't be checked and counts as the world's (PORT-26.4).
     */
    static long seedHash(long chosen) {
        return LiteLightsApi.world().seedHash().orElse(BiomeManager.obfuscateSeed(chosen));
    }

    /** Namespaces as the player knows them: a mod's name where a mod has that id, else the data pack namespace itself. */
    static Component modNames(List<String> namespaces) {
        if (namespaces.isEmpty()) {
            return Component.translatable(NOW + "unnamed_data");
        }
        List<String> named = new ArrayList<>();
        for (String namespace : namespaces) {
            named.add(FabricLoader.getInstance().getModContainer(namespace).map(mod -> mod.getMetadata().getName()).orElse(namespace));
        }
        return Component.literal(String.join(", ", named));
    }

    /**
     * Whether the frame rate is under Keep refining's pause floor: the game's frames a second (the
     * last whole second's), against the floor or the frame rate limit if that is lower, less a
     * tenth so a game held at its limit doesn't stop and start. While the game slows itself down
     * (away from the keyboard, minimised, in a menu out of a world) its frame rate says nothing
     * about the load, and refining goes on.
     */
    static boolean framesSlow(Minecraft minecraft, FarLandSettings.RefinePause pause) {
        if (pause.framesPerSecond <= 0) {
            return false;
        }
        FramerateLimitTracker limits = minecraft.getFramerateLimitTracker();
        if (limits.getThrottleReason() != FramerateLimitTracker.FramerateThrottleReason.NONE) {
            return false;
        }
        return PredictedLand.Refining.framesSlow(minecraft.getFps(), limits.getFramerateLimit(), pause.framesPerSecond);
    }

    private static double serverTickMillis(Minecraft minecraft) {
        IntegratedServer server = minecraft.getSingleplayerServer();
        return server == null ? -1.0 : server.getAverageTickTimeNanos() / 1.0e6;
    }

    private ThreadPoolExecutor loader() {
        if (loader == null) {
            ThreadPoolExecutor made = new ThreadPoolExecutor(1, 1, 20, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), runnable -> {
                Thread thread = new Thread(runnable, "LiteLights seed generation loader");
                thread.setDaemon(true);
                thread.setPriority(Thread.NORM_PRIORITY - 2);
                return thread;
            });
            // No thread is kept once nothing is being loaded.
            made.allowCoreThreadTimeOut(true);
            loader = made;
        }
        return loader;
    }

    ServerSeeds seeds() {
        if (seeds == null) {
            seeds = new ServerSeeds(FabricLoader.getInstance().getGameDir().resolve("litelights").resolve("server-seeds.json"));
        }
        return seeds;
    }

    private static @Nullable String address(Minecraft minecraft) {
        if (minecraft.getSingleplayerServer() != null || minecraft.getCurrentServer() == null) {
            return null;
        }
        return ServerSeeds.normalize(minecraft.getCurrentServer().ip);
    }

    // --- Typed seeds and the /seed reply ---

    /** The Far Terrain page's Server seed button. */
    void openSeedEntry() {
        Minecraft minecraft = Minecraft.getInstance();
        String address = address(minecraft);
        if (address == null) {
            return;
        }
        ServerSeeds.Entry entry = seeds().get(address);
        minecraft.gui.setScreen(new SeedEntryScreen(minecraft.gui.screen(), entry != null && entry.seed() != null,
            typed -> {
                seeds().putSeed(address, typed, ServerSeeds.Source.TYPED);
                seedChanged();
            },
            () -> {
                seeds().forget(address);
                seedChanged();
            }));
    }

    /** The player ran {@code /seed} on a server: its reply is listened for for 30 seconds. */
    void commandSent(String command) {
        if (settings.seedGeneration.on() && address(Minecraft.getInstance()) != null && command.trim().equals("seed")) {
            captureUntil = System.nanoTime() + CAPTURE_NANOS;
        }
    }

    /** A system message: if it is the game's own {@code /seed} reply while one is awaited, its seed is kept for this server. */
    void messageReceived(Component message) {
        if (captureUntil == 0 || System.nanoTime() - captureUntil > 0) {
            return;
        }
        OptionalLong seed = seedReply(message, 0);
        String address = address(Minecraft.getInstance());
        if (seed.isPresent() && address != null) {
            captureUntil = 0;
            seeds().putSeed(address, seed.getAsLong(), ServerSeeds.Source.SEED_COMMAND);
            say(Minecraft.getInstance(), Component.translatable("litelights.seed_generation.captured"));
            seedChanged();
        }
    }

    /**
     * The seed in the game's {@code commands.seed.success} message: its argument's copy-to-clipboard
     * value or its text. Only that structured message counts; plain text from a plugin is never parsed.
     */
    static OptionalLong seedReply(Component component, int depth) {
        if (depth > 16) {
            return OptionalLong.empty();
        }
        if (component.getContents() instanceof TranslatableContents translated) {
            if (translated.getKey().equals("commands.seed.success") && translated.getArgs().length == 1) {
                Object argument = translated.getArgs()[0];
                if (argument instanceof Component value) {
                    if (value.getStyle().getClickEvent() instanceof ClickEvent.CopyToClipboard copy) {
                        OptionalLong copied = ServerSeeds.parse(copy.value());
                        if (copied.isPresent()) {
                            return copied;
                        }
                    }
                    return ServerSeeds.parse(value.getString().replace("[", "").replace("]", ""));
                }
                return ServerSeeds.parse(String.valueOf(argument));
            }
        }
        for (Component sibling : component.getSiblings()) {
            OptionalLong found = seedReply(sibling, depth + 1);
            if (found.isPresent()) {
                return found;
            }
        }
        return OptionalLong.empty();
    }

    private static void say(Minecraft minecraft, Component text) {
        if (minecraft.player != null) {
            minecraft.gui.hud.getChat().addClientSystemMessage(text);
        }
    }

    // --- Status ---

    /** The Seed row: where the seed comes from, never the seed itself. */
    Component seedStatus() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return Component.translatable("litelights.option.far_terrain.seed.none_world");
        }
        if (minecraft.getSingleplayerServer() != null) {
            return Component.translatable("litelights.option.far_terrain.seed.world");
        }
        SeedHelperClient.Reply helper = helperReply();
        if (helper != null && helper.seed() != null) {
            return Component.translatable("litelights.option.far_terrain.seed.helper");
        }
        if (helper != null && !helper.refusal().isEmpty()) {
            return Component.translatable("litelights.option.far_terrain.seed.helper_refused",
                Component.translatable("litelights.option.far_terrain.seed.refusal." + helper.refusal()));
        }
        String address = address(minecraft);
        ServerSeeds.Entry entry = address == null ? null : seeds().get(address);
        if (entry == null || entry.seed() == null) {
            return Component.translatable("litelights.option.far_terrain.seed.none");
        }
        return Component.translatable(entry.source() == ServerSeeds.Source.SEED_COMMAND ? "litelights.option.far_terrain.seed.captured"
            : "litelights.option.far_terrain.seed.typed");
    }

    /** The server's world-generation mods and data packs as they stand here, or null (single player, no helper, not worked out yet). */
    @Nullable List<GenerationFingerprint.Part> serverParts() {
        return serverPartsConnection == Minecraft.getInstance().getConnection() ? serverParts : null;
    }

    /** The page's row for the notice's answer on this server. */
    Component answerStatus() {
        if (address(Minecraft.getInstance()) == null) {
            return Component.translatable("litelights.option.far_terrain.seed_answer.not_server");
        }
        return Component.translatable("litelights.option.far_terrain.seed_answer." + remembered(Minecraft.getInstance()).name().toLowerCase(Locale.ROOT));
    }

    /** Whether Generate is this server's remembered answer, for the page's tick. */
    boolean answeredGenerate() {
        Minecraft minecraft = Minecraft.getInstance();
        return address(minecraft) != null && remembered(minecraft) == ServerSeeds.Choice.ALWAYS;
    }

    /** The page's row for the server's world generation: how many mods and packs, and how many are missing or differ here. */
    Component serverGenerationStatus() {
        Minecraft minecraft = Minecraft.getInstance();
        if (address(minecraft) == null) {
            return Component.translatable("litelights.option.far_terrain.server_generation.not_server");
        }
        List<GenerationFingerprint.Part> parts = serverParts();
        if (parts == null) {
            SeedHelperClient.Reply helper = helperReply();
            return Component.translatable("litelights.option.far_terrain.server_generation." + (helper != null && helper.fingerprint() != null
                ? "checking" : "unknown"));
        }
        long missing = parts.stream().filter(part -> part.standing() == GenerationFingerprint.Part.Standing.MISSING).count();
        long other = parts.stream().filter(part -> part.standing() == GenerationFingerprint.Part.Standing.OTHER_VERSION).count();
        if (missing == 0 && other == 0) {
            return Component.translatable("litelights.option.far_terrain.server_generation.all_here", parts.size());
        }
        return Component.translatable("litelights.option.far_terrain.server_generation.differ", parts.size(), missing, other);
    }

    /** The line under it: the list, as the notice shows it. */
    @Nullable Component serverGenerationDetail() {
        List<GenerationFingerprint.Part> parts = serverParts();
        return parts == null || parts.isEmpty() ? null : partsList(parts);
    }

    /** Whether every one of the server's world-generation mods and packs is here, at the same version. */
    boolean serverGenerationMatches() {
        List<GenerationFingerprint.Part> parts = serverParts();
        return parts != null && parts.stream().allMatch(part -> part.standing() == GenerationFingerprint.Part.Standing.SAME);
    }

    /** Whether predictions are open for this world and dimension. */
    boolean predicting() {
        FarLandSession open = session;
        return settings.seedGeneration.on() && open != null && open.predictions() != null;
    }

    /** The Predicted here row: how much is predicted for this world and dimension. */
    Component predictedStatus() {
        FarLandSession open = session;
        PredictedLand predicted = open == null ? null : open.predictions();
        if (!settings.seedGeneration.on() || predicted == null) {
            return Component.translatable("litelights.option.far_terrain.predicted.none");
        }
        return Component.translatable("litelights.option.far_terrain.predicted.value",
            String.format(Locale.ROOT, "%.1f", predicted.squareKilometres()),
            String.format(Locale.ROOT, "%.1f", predicted.diskBytes() / 1048576.0));
    }

    /**
     * The Doing now row: a short status, the line under it, and whether it is good news. Worked
     * out at most four times a second from counters the workers keep anyway; the page asks every
     * frame.
     */
    SeedActivity activity() {
        long now = System.nanoTime();
        if (activity == null || now - activityAt > ACTIVITY_NANOS) {
            activity = workOutActivity();
            activityAt = now;
        }
        return activity;
    }

    private SeedActivity workOutActivity() {
        if (!settings.seedGeneration.on()) {
            return SeedActivity.of("off", null, false);
        }
        return switch (phase) {
            case OFF -> SeedActivity.of("starting", null, false);
            case WAITING_FOR_HELPER -> SeedActivity.of("asking_server", Component.translatable(NOW + "asking_server.detail"), false);
            case WAITING_FOR_SEED -> SeedActivity.of("no_seed", Component.translatable(NOW + "no_seed.detail"), false);
            case PREPARING -> SeedActivity.of("checking", Component.translatable(NOW + (Minecraft.getInstance().getSingleplayerServer() != null
                ? "checking.world" : "checking.installed")), false);
            case ASKING -> SeedActivity.of("asking", Component.translatable(NOW + "asking.detail"), false);
            case DECLINED -> SeedActivity.of("declined", Component.translatable(NOW + "declined.detail." + switch (remembered(Minecraft.getInstance())) {
                case NO -> "no";
                case NO_FINAL -> "no_final";
                default -> "closed";
            }), false);
            case UNSUPPORTED -> SeedActivity.of("unsupported", Component.translatable(NOW + "unsupported.detail"), false);
            case OTHER_LAND -> SeedActivity.of("other_land", Component.translatable(NOW + "other_land.detail"), false);
            case MISMATCH -> SeedActivity.of("mismatch", Component.translatable(NOW + "mismatch.detail"), false);
            case FAILED -> SeedActivity.of("failed", problem, false);
            case RUNNING -> running();
        };
    }

    /** Predicting: how far along, at which detail, how fast, and anything holding it back. */
    private SeedActivity running() {
        FarLandSession open = session;
        PredictedLand predicted = open == null ? null : open.predictions();
        if (predicted == null || !predicted.opened()) {
            return SeedActivity.of("starting", Component.translatable(NOW + "opening.detail"), true);
        }
        if (predicted.problem() != null) {
            return SeedActivity.of("stopped", Component.literal(predicted.problem()), false);
        }
        FillProgress.Reading progress = predicted.progress();
        // Refining comes once the land out to the Distance is done; once it has finished, the fill
        // past the Distance shows again until that is done too.
        if (progress.drawnComplete() && settings.refining.on() && predicted.refinePasses() > 0
            && (progress.complete() || !refiningFinished(predicted))) {
            return refining(predicted);
        }
        if (progress.complete() && predicted.working() == 0) {
            return SeedActivity.of("done", Component.translatable(NOW + "done.detail", settings.distance.get().blocks / 1024), true)
                .withReadout(new Readout(fillStages(progress, false), List.of(new Fact(Component.translatable(NOW + "fact.done",
                    settings.distance.get().blocks / 1024, reachLabel(settings.firstFill.get())), FactTone.GOOD))))
                .withWork(new SeedActivity.Work("done", 1.0, false));
        }
        List<Component> lines = new ArrayList<>();
        List<Fact> facts = new ArrayList<>();
        boolean held = holdsFarLand();
        int heldPercent = 0;
        if (held) {
            heldPercent = percent(progress.steps().firstTwoShare());
            double rate = predicted.firstSetSharePerSecond();
            double share = heldPercent / 100.0;
            boolean timed = rate > 0.0 && share < 1.0;
            lines.add(timed ? Component.translatable(NOW + "held.detail_left", heldPercent, duration((1.0 - share) / rate))
                : Component.translatable(NOW + "held.detail", heldPercent));
            facts.add(new Fact(timed ? Component.translatable(NOW + "fact.held_left", heldPercent, duration((1.0 - share) / rate))
                : Component.translatable(NOW + "fact.held", heldPercent), FactTone.HELD));
        }
        lines.add(Component.translatable(NOW + STEP_KEYS[progress.steps().nextStep()]));
        Component detail = progress.nextLevel() <= 0 ? Component.translatable(NOW + "detail_full")
            : Component.translatable(NOW + "detail_blocks", 1 << progress.nextLevel());
        lines.add(Component.translatable(NOW + "progress", number(progress.done()), number(progress.wanted()), detail));
        facts.add(new Fact(Component.translatable(NOW + "fact.tiles", number(progress.done()), number(progress.wanted())), FactTone.PLAIN));
        facts.add(new Fact(progress.nextLevel() <= 0 ? Component.translatable(NOW + "fact.detail_full")
            : Component.translatable(NOW + "fact.detail_blocks", 1 << progress.nextLevel()), FactTone.PLAIN));
        double tilesPerSecond = predicted.tilesPerSecond();
        if (tilesPerSecond < 0.0) {
            lines.add(Component.translatable(NOW + "measuring"));
            facts.add(new Fact(Component.translatable(NOW + "fact.measuring"), FactTone.PLAIN));
        } else {
            String tilesSecond = String.format(Locale.ROOT, "%.1f", tilesPerSecond);
            Component speed = Component.translatable(NOW + "speed", tilesSecond, number(Math.round(tilesPerSecond * TileVoxels.SIZE * TileVoxels.SIZE)));
            int left = progress.wanted() - progress.done();
            boolean timed = tilesPerSecond > 0.0 && left > 0;
            lines.add(timed ? Component.translatable(NOW + "speed_left", speed, duration(left / tilesPerSecond)) : speed);
            facts.add(new Fact(Component.translatable(NOW + "fact.speed", tilesSecond), FactTone.PLAIN));
            if (timed) {
                facts.add(new Fact(Component.translatable(NOW + "fact.left", duration(left / tilesPerSecond)), FactTone.PLAIN));
            }
        }
        if (predicted.allowedWorkers() < predicted.maxWorkers()) {
            String tick = String.format(Locale.ROOT, "%.0f", predicted.serverTickMillis());
            lines.add(Component.translatable(NOW + "server_busy", tick, predicted.allowedWorkers(), predicted.maxWorkers()));
            facts.add(new Fact(Component.translatable(NOW + "fact.server_busy", tick, predicted.allowedWorkers(), predicted.maxWorkers()), FactTone.HELD));
        } else if (predicted.frameAllowedWorkers() < predicted.maxWorkers()) {
            lines.add(Component.translatable(NOW + "frames_stutter", predicted.frameAllowedWorkers(), predicted.maxWorkers()));
            facts.add(new Fact(Component.translatable(NOW + "fact.frames_stutter", predicted.frameAllowedWorkers(), predicted.maxWorkers()),
                FactTone.HELD));
        } else if (predicted.waitingBehindMeshes()) {
            lines.add(Component.translatable(NOW + "behind_meshes"));
            facts.add(new Fact(Component.translatable(NOW + "fact.behind_meshes"), FactTone.HELD));
        }
        SeedActivity.Work work = held ? new SeedActivity.Work("held", progress.steps().firstTwoShare(), true)
            : new SeedActivity.Work("predicting", progress.wanted() == 0 ? 1.0 : progress.done() / (double) progress.wanted(), true);
        return new SeedActivity(work.status(), join(lines), true, new Readout(fillStages(progress, held), facts), work);
    }

    /**
     * The fill's five stages as the Doing now picture shows them (FillPlan): its four steps by
     * their tiles done, and far land shown between the second and the third.
     */
    static List<Step> fillStages(FillProgress.Reading progress, boolean held) {
        FillProgress.Steps steps = progress.steps();
        int next = progress.complete() ? -1 : steps.nextStep();
        List<Step> stages = new ArrayList<>();
        int[] fillStep = {PredictedLand.STEP_NEAR, PredictedLand.STEP_COARSE, -1, PredictedLand.STEP_REFINE, PredictedLand.STEP_BEYOND};
        for (int stage = 0; stage < STAGE_KEYS.length; stage++) {
            Component name = Component.translatable(NOW + "stage." + STAGE_KEYS[stage]);
            int step = fillStep[stage];
            if (step < 0) {
                stages.add(new Step(name, held ? 0.0 : 1.0, held ? StepState.WAITING : StepState.DONE));
                continue;
            }
            double share = steps.share(step);
            StepState state = share >= 1.0 ? StepState.DONE : step == next ? StepState.NOW : StepState.WAITING;
            stages.add(new Step(name, share, state));
        }
        return stages;
    }

    /** The First fill row's reach as the picture shows it: "64k", or "far" for as far as it wants. */
    private static Component reachLabel(FarLandSettings.FirstFill reach) {
        return reach == FarLandSettings.FirstFill.AS_FAR_AS_IT_WANTS ? Component.translatable(NOW + "fact.reach_farthest")
            : Component.translatable(NOW + "fact.reach", reach.blocks / 1024);
    }

    /** Keep refining has nothing left to do round the camera: every pass made, and the features. */
    private boolean refiningFinished(PredictedLand predicted) {
        FillProgress.Reading reading = predicted.passProgress();
        boolean passDone = reading != null && reading.complete() && predicted.refiningInFlight() == 0;
        int featuresToGo = settings.refineFeatures.on() ? predicted.featuresWanted() : 0;
        return passDone && Math.max(1, predicted.refinePass()) >= predicted.refinePasses() && featuresToGo == 0;
    }

    /** The fill out to the Distance done, Keep refining on: which pass, how far along, and whether it is paused. */
    private SeedActivity refining(PredictedLand predicted) {
        int pass = Math.max(1, predicted.refinePass());
        int passes = predicted.refinePasses();
        int fullDetail = Math.round(predicted.drawnLevelDistance(settings.detail.get().levelDistance, true));
        FillProgress.Reading reading = predicted.passProgress();
        int featuresToGo = settings.refineFeatures.on() ? predicted.featuresWanted() : 0;
        boolean features = settings.refineFeatures.on();
        if (refiningFinished(predicted)) {
            return SeedActivity.of("refined", Component.translatable(NOW + "refined.detail", passes, number(fullDetail)), true)
                .withReadout(new Readout(refiningStages(features, 1.0, passes, passes, 1.0),
                    List.of(new Fact(Component.translatable(NOW + "fact.refined", FarLandSettings.refinedDistanceLabel(settings.detail.get(),
                        settings.refinePasses.get())), FactTone.GOOD))))
                .withWork(new SeedActivity.Work("refined", 1.0, false));
        }
        List<Component> lines = new ArrayList<>();
        List<Fact> facts = new ArrayList<>();
        if (featuresToGo > 0) {
            lines.add(Component.translatable(NOW + "refining.features", number(featuresToGo)));
            facts.add(new Fact(Component.translatable(NOW + "fact.features_left", number(featuresToGo)), FactTone.PLAIN));
        }
        int leftOut = features ? predicted.featuresLeftOut() : 0;
        if (leftOut > 0) {
            lines.add(Component.translatable(NOW + "refining.features_left_out", number(leftOut)));
            facts.add(new Fact(Component.translatable(NOW + "fact.features_left_out", number(leftOut)), FactTone.HELD));
        }
        lines.add(Component.translatable(NOW + "refining.pass", pass, passes, number(fullDetail)));
        double passShare = 0.0;
        if (reading != null) {
            passShare = reading.wanted() == 0 ? 1.0 : reading.done() / (double) reading.wanted();
            lines.add(Component.translatable(NOW + "refining.progress", number(reading.done()), number(reading.wanted())));
            facts.add(new Fact(Component.translatable(NOW + "fact.tiles", number(reading.done()), number(reading.wanted())), FactTone.PLAIN));
        }
        String pausedBy = predicted.refinePausedBy();
        if ("frames".equals(pausedBy)) {
            lines.add(Component.translatable(NOW + "refining.paused_frames", settings.refinePause.get().framesPerSecond));
            facts.add(new Fact(Component.translatable(NOW + "fact.paused_frames", settings.refinePause.get().framesPerSecond), FactTone.HELD));
        } else if ("server".equals(pausedBy)) {
            String tick = String.format(Locale.ROOT, "%.0f", predicted.serverTickMillis());
            lines.add(Component.translatable(NOW + "refining.paused_server", tick));
            facts.add(new Fact(Component.translatable(NOW + "fact.paused_server", tick), FactTone.HELD));
        } else {
            double tilesPerSecond = predicted.tilesPerSecond();
            if (tilesPerSecond >= 0.0) {
                String tilesSecond = String.format(Locale.ROOT, "%.1f", tilesPerSecond);
                lines.add(Component.translatable(NOW + "speed", tilesSecond, number(Math.round(tilesPerSecond * TileVoxels.SIZE * TileVoxels.SIZE))));
                facts.add(new Fact(Component.translatable(NOW + "fact.speed", tilesSecond), FactTone.PLAIN));
            }
        }
        SeedActivity.Work work = new SeedActivity.Work(pausedBy != null ? "refining_paused" : "refining", passShare, pausedBy == null);
        double featuresShare = featuresToGo == 0 ? 1.0 : predicted.featuresShare();
        return new SeedActivity(work.status(), join(lines), true, new Readout(refiningStages(features, featuresShare, pass, passes,
            featuresToGo > 0 ? 0.0 : passShare), facts), work);
    }

    /**
     * Keep refining's stages for the picture: the game's features first when they are on, then
     * each pass by the distance it draws full detail out to; {@code pass} is the one under way.
     */
    private List<Step> refiningStages(boolean features, double featuresShare, int pass, int passes, double passShare) {
        List<Step> stages = new ArrayList<>();
        if (features) {
            stages.add(new Step(Component.translatable(NOW + "stage.features"), featuresShare,
                featuresShare >= 1.0 ? StepState.DONE : StepState.NOW));
        }
        boolean featuresDone = !features || featuresShare >= 1.0;
        float detail = settings.detail.get().levelDistance;
        for (int stage = 1; stage <= passes; stage++) {
            int blocks = Math.round(PredictedLand.refinedDistance(detail, stage));
            Component name = Component.translatable(NOW + "stage.pass", blocks < 1024 ? Component.translatable(NOW + "blocks", blocks)
                : Component.translatable(NOW + "km", blocks / 1024));
            if (stage < pass || (stage == pass && passShare >= 1.0)) {
                stages.add(new Step(name, 1.0, StepState.DONE));
            } else if (stage == pass && featuresDone) {
                stages.add(new Step(name, passShare, StepState.NOW));
            } else {
                stages.add(new Step(name, 0.0, StepState.WAITING));
            }
        }
        return stages;
    }

    static int percent(double share) {
        return (int) Math.floor(Math.clamp(share, 0.0, 1.0) * 100.0);
    }

    private static String number(long value) {
        return String.format(Locale.ROOT, "%,d", value);
    }

    /** A rough time: seconds to the nearest five under two minutes, then whole minutes, then hours. */
    static Component duration(double seconds) {
        if (seconds < 120.0) {
            return Component.translatable(NOW + "seconds", Math.max(5, (int) (Math.round(seconds / 5.0) * 5)));
        }
        if (seconds < 7200.0) {
            return Component.translatable(NOW + "minutes", Math.round(seconds / 60.0));
        }
        return Component.translatable(NOW + "hours", Math.round(seconds / 3600.0));
    }

    private static Component join(List<Component> lines) {
        MutableComponent joined = Component.empty();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) {
                joined.append(". ");
            }
            joined.append(lines.get(i));
        }
        return joined.append(".");
    }

    /** For QA. */
    Map<String, Object> describe() {
        Map<String, Object> state = new java.util.LinkedHashMap<>();
        state.put("phase", phase.name());
        state.put("problem", problem == null ? null : problem.getString());
        state.put("holdsFarLand", holdsFarLand());
        SeedActivity now = workOutActivity();
        state.put("activity", now.status().getString());
        state.put("activityDetail", now.detail() == null ? null : now.detail().getString());
        state.put("mismatchReading", mismatchReading);
        SelfCheck.Result checked = selfCheck;
        state.put("selfCheck", checked == null ? null : checked.toString());
        SeedHelperClient.Reply helper = helperReply();
        state.put("helper", helper == null ? null : helper.toString());
        state.put("notice", ready != null && ready.notice() != null ? ready.notice().lines().stream().map(Component::getString).toList() : null);
        state.put("noticeWarns", ready != null && ready.notice() != null ? ready.notice().warns() : null);
        state.put("remembered", remembered(Minecraft.getInstance()).name());
        List<GenerationFingerprint.Part> parts = serverParts();
        state.put("serverParts", parts == null ? null : parts.stream().map(part -> part.id() + ":" + part.standing()).toList());
        return state;
    }
}
