package com.thenathe.litelights.render.feature.farterrain.land;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.thenathe.litelights.api.FarTerrainState;
import com.thenathe.litelights.api.FeatureStates;
import com.thenathe.litelights.api.FrameAccess;
import com.thenathe.litelights.api.FrameBits;
import com.thenathe.litelights.api.LiteLightsApi;
import com.thenathe.litelights.farterrain.api.FarTerrainApi;
import com.thenathe.litelights.farterrain.api.LiteLightsFarTerrain;
import com.thenathe.litelights.api.LiteLightsMod;
import com.thenathe.litelights.api.ModuleEvents;
import com.thenathe.litelights.api.ModuleFeature;
import com.thenathe.litelights.api.ModuleSettings;
import com.thenathe.litelights.api.NearTerrain;
import com.thenathe.litelights.api.RenderPasses;
import com.thenathe.litelights.api.WorkProgress;
import com.thenathe.litelights.api.WorldIdentity;
import com.thenathe.litelights.render.feature.farterrain.FarLandSnow;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * LiteLights' own far terrain (docs/FAR-TERRAIN.md): the land a player has visited, drawn far past
 * the render distance. Chunks the client receives are stored per world and per server as tiles at
 * eight levels of detail, meshed on worker threads with the game's own block textures, and drawn
 * inside the level just before translucent terrain, lit and hazed as the near land is.
 *
 * <p>Off by default. While off nothing runs: no thread, no file, no video memory, no draw, no
 * frame bit; the chunk and block listeners return at once. Turning it off stops the drawing at
 * once and lets go of everything a minute later (SessionRule), or at once on leaving the world.
 */
public final class FarLand implements FarTerrainState {
    private static final FarLand INSTANCE = new FarLand();
    /** The far plane reaches a little past the far land, so its last tiles are never clipped. */
    private static final float FAR_PLANE_MARGIN = 512.0f;
    /** Far land held back for a first fill eases in over this long once it shows: the fog moves out from the render distance. */
    private static final long EASE_IN_NANOS = 1_500_000_000L;

    private @Nullable FarLandSettings settings;
    private @Nullable SeedGeneration seedGeneration;
    private final FarLandPass pass = new FarLandPass();
    private final FarBeams beams = new FarBeams();
    /** The visual snow's Snow on far terrain. */
    private final FarLandSnow snow = new FarLandSnow();
    private @Nullable FarLandSession session;
    private boolean drawn;
    private boolean clearRequested;
    private long sessionsOpened;
    private long passes;
    private @Nullable String lastProblem;
    /** Far land is held back this frame (Wait for detail, a first fill from the seed; or a jump). */
    private boolean heldBack;
    /** Of that, held back for the seed's first fill (what QA reads as heldBack). */
    private boolean heldForSeed;
    /** When held-back far land was let show, for its ease in; 0 when it isn't easing. */
    private long shownAt;
    private long heldFrames;
    /** Frames far terrain was kept from running by a failure's retry delay, and failures caught here (QA). */
    private long retryFrames;
    private long failures;
    /** The last frame's fog ends as Sodium copies them (FogRendererFarLandMixin), for where its near terrain stops. */
    private volatile FogEnds frameFog = new FogEnds(Float.MAX_VALUE, Float.MAX_VALUE, 1.0f);
    /** Failures since far land last drew (SessionRule). */
    private int failuresInARow;
    /** When far terrain was switched off, 0 while it is on (SessionRule keeps the session a while). */
    private long switchedOffAt;
    private final DrawLog drawLog = new DrawLog();
    /** The progress display on the screen while far terrain works (Progress on screen). */
    private final FarProgress onScreen = new FarProgress();
    /** The display threw once, so it stays off: this runs every frame, outside update's guard. */
    private boolean progressFailed;

    private FarLand() {
    }

    public static FarLand get() {
        return INSTANCE;
    }

    /** Declares the rows and listens to the world. Called once, as the far terrain module starts. */
    public static void register() {
        FarLand land = INSTANCE;
        land.settings = FarLandSettings.declare();
        land.seedGeneration = new SeedGeneration(land.settings);
        FeatureStates features = LiteLightsApi.features();
        features.claimPipelines(ModuleFeature.FAR_TERRAIN, FarLandPass.OPEN, FarLandPass.SEAM, FarLandPass.CARDS, FarLandPass.WATER, FarLandPass.WATER_PLAIN,
            FarLandPass.LIGHTS, FarLandPass.OPEN_SNOW, FarLandPass.SEAM_SNOW, FarLandPass.CARDS_SNOW, FarBeams.PIPELINE);
        LiteLightsApi.provideFarTerrain(land);
        // Other mods' hooks (far terrain's API), and the API they read far terrain through.
        FarTerrainExtensions.load();
        LiteLightsFarTerrain.install(new FarTerrainApi() {
            @Override
            public boolean drawn() {
                return land.farTerrainDrawn();
            }

            @Override
            public float distance() {
                return land.farDistance();
            }

            @Override
            public int highestLand(int minX, int minZ, int maxX, int maxZ) {
                return land.highestLand(minX, minZ, maxX, maxZ);
            }

            @Override
            public void invalidate(int minX, int minZ, int maxX, int maxZ) {
                FarLandSession open = land.session;
                PredictedLand predicted = open == null ? null : open.predictions();
                if (predicted != null) {
                    predicted.invalidate(minX, minZ, maxX, maxZ);
                }
            }
        });
        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
            FarLandSession open = land.session;
            if (open != null) {
                open.chunkLoaded(chunk.getPos().x(), chunk.getPos().z());
            }
        });
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            FarLandSession open = land.session;
            if (open != null) {
                open.chunkUnloading(level, chunk);
            }
        });
        ModuleEvents.BLOCK_CHANGED.register((level, pos, oldState, newState) -> {
            FarLandSession open = land.session;
            if (open != null) {
                open.blockChanged(pos.getX() >> 4, pos.getZ() >> 4);
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            FarLandSession open = land.session;
            if (open != null && client.level != null) {
                open.tick(client.level);
            }
        });
        ModuleEvents.LEVEL_CHANGED.register(level -> land.closeSession("the level changed"));
        ModuleEvents.WORLD_LEFT.register(() -> land.closeSession("the world was left"));
        ModuleEvents.BLOCK_ATLAS_STITCHED.register(atlas -> {
            FarLandSession open = land.session;
            if (open != null) {
                open.atlasStitched();
            }
        });
        ModuleEvents.AFTER_SCENE_COPY.register(new ModuleEvents.AfterSceneCopy() {
            @Override
            public boolean wantsPassAfterSceneCopy() {
                return land.wantsPassOverScene();
            }

            @Override
            public boolean wantsSceneCopy() {
                // The Plain look needs no copy; where near water takes one anyway, its hand-over uses it.
                return land.settings.waterLook.get() == FarLandSettings.WaterLook.FULL;
            }

            @Override
            public void afterSceneCopy(RenderTarget mainTarget) {
                land.drawOverScene(mainTarget);
            }
        });
        // LiteLights' seed helper on a server: its reply, asked for by seed generation.
        SeedHelperClient.register(reply -> {
            if (land.seedGeneration != null) {
                land.seedGeneration.helperReplied(reply);
            }
        });
        // The game's own /seed reply on a server, read only while the player is waiting for one.
        ClientSendMessageEvents.COMMAND.register(command -> {
            if (land.session != null && land.seedGeneration != null) {
                land.seedGeneration.commandSent(command);
            }
        });
        ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (!overlay && land.session != null && land.seedGeneration != null) {
                land.seedGeneration.messageReceived(message);
            }
        });
        LiteLightsApi.rows().contribute(ModuleSettings.FAR_TERRAIN_PAGE, land::statusRows);
    }

    public FarLandSettings settings() {
        return settings;
    }

    /**
     * Once a frame, before the LiteFrame block is uploaded: opens or closes the world's far terrain
     * as the switch and the level say (SessionRule), and picks the frame's draws. Whenever far land
     * starts or stops being drawn, one log line says why.
     */
    public void frameUpdate(FrameAccess frame) {
        String notDrawnBecause = update(frame);
        drawLog.frame(drawn, notDrawnBecause);
        if (!progressFailed) {
            try {
                onScreen.frame(settings, session, seedGeneration);
            } catch (RuntimeException failure) {
                // Only the display: far terrain carries on, without it for the rest of the game.
                progressFailed = true;
                onScreen.clear();
                LiteLightsMod.LOG.error("LiteLights: the far terrain progress display failed and is left off", failure);
            }
        }
        ClientLevel level = Minecraft.getInstance().level;
        int lowestSection = level != null ? level.getMinSectionY() : 0;
        NearHeightLimit.update(drawn, LiteLightsApi.nearTerrain().sodium(), lowestSection);
    }

    /** The frame's work; returns why far land isn't drawn, or null when it is. */
    private @Nullable String update(FrameAccess frame) {
        drawn = false;
        if (LiteLightsApi.passes().abFlipped("farland.absent")) {
            // A developer's A/B run timing the module's off path against no path at all.
            return "an A/B run leaves far terrain out";
        }
        FeatureStates features = LiteLightsApi.features();
        ClientLevel level = Minecraft.getInstance().level;
        boolean switchedOn = settings != null && settings.enabled.on();
        long now = System.currentTimeMillis();
        if (switchedOn) {
            switchedOffAt = 0L;
        } else if (switchedOffAt == 0L) {
            switchedOffAt = now;
        }
        boolean mayRun = features.mayRun(ModuleFeature.FAR_TERRAIN);
        switch (SessionRule.step(switchedOn, now - switchedOffAt, level != null, mayRun, failuresInARow)) {
            case CLOSE -> {
                String reason = level == null ? "no world is open" : !switchedOn ? "far terrain is switched off"
                    : "it failed " + failuresInARow + " times in a row";
                failuresInARow = 0;
                closeSession(reason);
                return reason;
            }
            case WAIT -> {
                if (!switchedOn) {
                    return "far terrain is switched off (its land is kept for a minute in case it is switched back on)";
                }
                retryFrames++;
                return "it is waiting to retry after a failure";
            }
            case RUN -> {
            }
        }
        try {
            WorldIdentity world = LiteLightsApi.world().current();
            if (world == null) {
                closeSession("the world isn't known yet");
                return "the world isn't known yet";
            }
            if (clearRequested) {
                clearRequested = false;
                if (session != null) {
                    session.deleteOnClose();
                }
                closeSession("Clear far terrain was pressed");
            }
            if (session != null && (!session.dimension().equals(world.dimension()) || !session.world().key().equals(world.key()))) {
                closeSession("the world or dimension changed");
            }
            NearTerrain near = LiteLightsApi.nearTerrain();
            if (session == null) {
                session = new FarLandSession(world, level, settings.meshThreads());
                sessionsOpened++;
                LiteLightsMod.LOG.info("LiteLights: far terrain opened for {} (session {} this game)", world.dimension(), sessionsOpened);
                var camera = frame.camera();
                session.noticeLoadedChunks(level, (int) Math.floor(camera.x()) >> 4, (int) Math.floor(camera.z()) >> 4,
                    near.renderDistanceChunks() + 2);
            }
            long started = System.nanoTime();
            drawn = session.frame(frame.camera(), near, settings, level);
            IntegratedServer server = Minecraft.getInstance().getSingleplayerServer();
            session.readSavedLand(server == null ? null : server.getLevel(level.dimension()), settings.fromSaves.on(), frame.camera().x(),
                frame.camera().z(), settings.distance.get().blocks);
            try {
                seedGeneration.frame(session, level, frame.camera());
            } catch (RuntimeException failure) {
                // Seed generation going wrong never takes the visited land with it.
                LiteLightsMod.LOG.error("Seed generation failed; far terrain carries on with visited land", failure);
                seedGeneration.off();
            }
            heldForSeed = seedGeneration.holdsFarLand();
            boolean afterJump = session.heldAfterJump();
            String notDrawnBecause = drawn ? null : "nothing is ready to draw yet";
            holdBack(heldForSeed, afterJump);
            if (heldForSeed) {
                notDrawnBecause = "the first fill from the seed is still building";
            } else if (afterJump) {
                notDrawnBecause = "it waits for the land round the camera after a jump";
            }
            LiteLightsApi.passes().addCpuTiming("farland.cpu", (System.nanoTime() - started) / 1.0e6);
            if (LiteLightsApi.passes().abFlipped("farland.hide")) {
                drawn = false;
                notDrawnBecause = "an A/B run hides it";
            }
            if (drawn) {
                failuresInARow = 0;
                frame.addFeatureFlags(FrameBits.FAR_TERRAIN);
                if (!settings.fogBlend.on()) {
                    frame.addFeatureFlags(FrameBits.FAR_LAND_CRISP);
                }
            }
            snow.frame(level, frame.camera(), drawn);
            String problem = session.problem();
            if (problem != null && !problem.equals(lastProblem)) {
                lastProblem = problem;
                features.failed(ModuleFeature.FAR_TERRAIN, new IllegalStateException(problem));
            }
            return notDrawnBecause;
        } catch (RuntimeException failure) {
            // The session is kept: far land stops drawing for the retry delay and then carries on
            // with everything it holds (SessionRule).
            failures++;
            failuresInARow++;
            drawn = false;
            features.failed(ModuleFeature.FAR_TERRAIN, failure);
            return "it failed: " + failure;
        }
    }

    /**
     * While a first fill from the seed builds its first set of levels, or for a moment after a jump
     * until the land round the camera is meshed at its level (JumpHold), nothing of far land is
     * drawn, visited land included, so the view isn't half there and the fog stays the game's own
     * at the render distance. Meshes are still built meanwhile, so the land is ready when it
     * shows; then every tile fades in and the fog eases out to the far land's end.
     */
    private void holdBack(boolean forSeed, boolean afterJump) {
        if (forSeed || afterJump) {
            heldBack = true;
            if (forSeed) {
                heldFrames++;
            }
            drawn = false;
            shownAt = 0;
            return;
        }
        if (heldBack) {
            heldBack = false;
            shownAt = System.nanoTime();
            session.fadeInAgain();
        }
    }

    /** The ends of a frame's fog, in blocks, and its colour's opacity. */
    public record FogEnds(float renderDistanceEnd, float environmentalEnd, float alpha) {
    }

    /** Notes the frame's fog as vanilla's fog setup leaves it, far land's own change included. */
    public void noteFrameFog(float renderDistanceEnd, float environmentalEnd, float alpha) {
        frameFog = new FogEnds(renderDistanceEnd, environmentalEnd, alpha);
    }

    FogEnds frameFog() {
        return frameFog;
    }

    /** Whether far land is drawn this frame. */
    public boolean wantsPass() {
        return drawn && session != null;
    }

    /**
     * Where ambient occlusion on far land starts, in blocks across from the camera (the render
     * distance's edge), or 0 when it is off or no far land is drawn.
     */
    public float ambientOcclusionFrom() {
        if (!wantsPass() || settings == null || !settings.ambientOcclusion.on()) {
            return 0.0f;
        }
        return Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0f;
    }

    /** Draws the far land into the main target, just before translucent terrain. */
    public void draw(RenderTarget mainTarget) {
        FarLandSession open = session;
        if (!drawn || open == null) {
            return;
        }
        RenderPasses timings = LiteLightsApi.passes();
        try {
            timings.beginTiming(RenderPasses.TimedSection.FAR_LAND);
            pass.useSnow(snow);
            open.draw(mainTarget, pass, LiteLightsApi.frame().camera(), LiteLightsApi.nearTerrain());
            timings.endTiming(RenderPasses.TimedSection.FAR_LAND);
            passes++;
            LiteLightsApi.features().succeeded(ModuleFeature.FAR_TERRAIN);
        } catch (RuntimeException failure) {
            LiteLightsApi.features().failed(ModuleFeature.FAR_TERRAIN, failure);
            drawn = false;
        }
    }

    /** Whether far water, lights or beacon beams are drawn this frame, over water's scene copy. */
    public boolean wantsPassOverScene() {
        FarLandSession open = session;
        return drawn && open != null && open.drawsOverScene();
    }

    /** Draws the far water over the copied scene, then the lights and beacon beams, just before translucent terrain. */
    public void drawOverScene(RenderTarget mainTarget) {
        FarLandSession open = session;
        if (!drawn || open == null) {
            return;
        }
        // Not timed as a section of its own: FAR_LAND's timestamps belong to the opaque draw, and
        // the A/B tool's GPU frame time covers both.
        try {
            boolean plain = settings != null && settings.waterLook.get() == FarLandSettings.WaterLook.PLAIN;
            open.drawOverScene(mainTarget, pass, beams, LiteLightsApi.frame().camera(), LiteLightsApi.nearTerrain(), plain, farDistance());
        } catch (RuntimeException failure) {
            LiteLightsApi.features().failed(ModuleFeature.FAR_TERRAIN, failure);
        }
    }

    /** The level's far plane: out past the far land while it is on. */
    public float farPlane(float vanillaFarPlane) {
        if (session == null || settings == null || !settings.enabled.on() || heldBack) {
            return vanillaFarPlane;
        }
        return Math.max(vanillaFarPlane, settings.distance.get().blocks + FAR_PLANE_MARGIN);
    }

    @Override
    public boolean farTerrainDrawn() {
        return drawn;
    }

    @Override
    public float farDistance() {
        if (!drawn || settings == null) {
            return 0.0f;
        }
        float full = settings.distance.get().blocks;
        if (shownAt == 0) {
            return full;
        }
        double eased = (System.nanoTime() - shownAt) / (double) EASE_IN_NANOS;
        if (eased >= 1.0) {
            shownAt = 0;
            return full;
        }
        // From where the game's own fog ends to the far land's end, smoothly.
        float renderDistance = Minecraft.getInstance().options.getEffectiveRenderDistance() * 16.0f;
        float step = (float) (eased * eased * (3.0 - 2.0 * eased));
        return renderDistance + (full - renderDistance) * step;
    }

    @Override
    public int highestLand(int minX, int minZ, int maxX, int maxZ) {
        FarLandSession open = session;
        return drawn && open != null ? open.highestLand(minX, minZ, maxX, maxZ) : Integer.MIN_VALUE;
    }

    @Override
    public @Nullable WorkProgress progress() {
        return onScreen.shown();
    }

    /** Writes everything to disk, stops the threads and frees the video memory. */
    public void closeSession(String reason) {
        FarLandSession open = session;
        if (open == null) {
            return;
        }
        LiteLightsMod.LOG.info("LiteLights: far terrain closed for {}: {}", open.dimension(), reason);
        session = null;
        onScreen.clear();
        drawn = false;
        heldBack = false;
        heldForSeed = false;
        shownAt = 0;
        if (seedGeneration != null) {
            seedGeneration.sessionClosed();
        }
        snow.close();
        try {
            open.close();
        } catch (RuntimeException failure) {
            LiteLightsMod.LOG.error("Couldn't close far terrain cleanly", failure);
        }
        pass.close();
        beams.close();
    }

    /**
     * The status rows and Clear button on the Far Terrain page. The status is asked for each time
     * the page is drawn, so it follows the switch, the land coming in and a Clear while the page
     * is open.
     */
    private void statusRows(ModuleSettings.PageRows rows) {
        rows.section("far_land");
        rows.status(Component.translatable("litelights.option.far_terrain.stored"),
            Component.translatable("litelights.option.far_terrain.stored.description"), this::storedStatus);
        rows.status(Component.translatable("litelights.option.far_terrain.video_in_use"),
            Component.translatable("litelights.option.far_terrain.video_in_use.description"), this::videoStatus);
        rows.confirmedAction(Component.translatable("litelights.option.far_terrain.clear"),
            Component.translatable("litelights.option.far_terrain.clear.description"),
            Component.translatable("litelights.option.far_terrain.clear.button"),
            () -> clearRequested = session != null);
        rows.section(FarLandSettings.SEED_SECTION);
        Component featuresNote = FarLandSettings.refineFeaturesNote(FabricLoader.getInstance()::isModLoaded);
        if (featuresNote != null) {
            rows.note(featuresNote);
        }
        rows.status(Component.translatable("litelights.option.far_terrain.seed_now"),
            Component.translatable("litelights.option.far_terrain.seed_now.description"),
            () -> activity().status(), () -> activity().detail(), () -> activity().good(), () -> activity().readout());
        rows.status(Component.translatable("litelights.option.far_terrain.predicted"),
            Component.translatable("litelights.option.far_terrain.predicted.description"), this::predictedStatus, () -> null,
            () -> seedGeneration != null && session != null && seedGeneration.predicting());
        rows.status(Component.translatable("litelights.option.far_terrain.seed"),
            Component.translatable("litelights.option.far_terrain.seed.description"), this::seedStatus);
        rows.status(Component.translatable("litelights.option.far_terrain.server_generation"),
            Component.translatable("litelights.option.far_terrain.server_generation.description"),
            () -> seedGeneration == null ? Component.translatable("litelights.option.far_terrain.server_generation.not_server")
                : seedGeneration.serverGenerationStatus(),
            () -> seedGeneration == null ? null : seedGeneration.serverGenerationDetail(),
            () -> seedGeneration != null && seedGeneration.serverGenerationMatches());
        rows.status(Component.translatable("litelights.option.far_terrain.seed_answer"),
            Component.translatable("litelights.option.far_terrain.seed_answer.description"),
            () -> seedGeneration == null ? Component.translatable("litelights.option.far_terrain.seed_answer.not_server")
                : seedGeneration.answerStatus(),
            () -> null, () -> seedGeneration != null && seedGeneration.answeredGenerate());
        rows.action(Component.translatable("litelights.option.far_terrain.seed_ask_again"),
            Component.translatable("litelights.option.far_terrain.seed_ask_again.description"),
            Component.translatable("litelights.option.far_terrain.seed_ask_again.button"),
            this::askSeedAgain);
        rows.action(Component.translatable("litelights.option.far_terrain.seed_entry"),
            Component.translatable("litelights.option.far_terrain.seed_entry.description"),
            Component.translatable("litelights.option.far_terrain.seed_entry.button"),
            this::openSeedEntry);
        rows.confirmedAction(Component.translatable("litelights.option.far_terrain.clear_predicted"),
            Component.translatable("litelights.option.far_terrain.clear_predicted.description"),
            Component.translatable("litelights.option.far_terrain.clear.button"),
            () -> {
                if (seedGeneration != null && session != null) {
                    seedGeneration.clear();
                }
            });
    }

    /** The Far Terrain page's Server seed button: the screen to type this server's seed in. */
    public void openSeedEntry() {
        if (seedGeneration != null) {
            seedGeneration.openSeedEntry();
        }
    }

    /** The Far Terrain page's Ask again button: forgets this server's answer to the notice. */
    public void askSeedAgain() {
        if (seedGeneration != null) {
            seedGeneration.askAgain();
        }
    }

    private Component predictedStatus() {
        return seedGeneration == null || session == null ? Component.translatable("litelights.option.far_terrain.predicted.none")
            : seedGeneration.predictedStatus();
    }

    /** The Doing now row; with far terrain off or no world open, says so. */
    private SeedActivity activity() {
        if (seedGeneration == null || settings == null || !settings.seedGeneration.on()) {
            return SeedActivity.of("off", null, false);
        }
        if (!settings.enabled.on()) {
            return SeedActivity.of("off", Component.translatable("litelights.option.far_terrain.seed_now.far_terrain_off"), false);
        }
        if (session == null) {
            return SeedActivity.of("off", Component.translatable("litelights.option.far_terrain.seed_now.no_world"), false);
        }
        return seedGeneration.activity();
    }

    private Component seedStatus() {
        return seedGeneration == null ? Component.empty() : seedGeneration.seedStatus();
    }

    private Component storedStatus() {
        FarLandSession open = session;
        if (open == null) {
            return Component.translatable(settings != null && settings.enabled.on() ? "litelights.option.far_terrain.stored.waiting"
                : "litelights.option.far_terrain.stored.off");
        }
        return Component.translatable("litelights.option.far_terrain.stored.value", open.tiles(), megabytes(open.diskBytes()));
    }

    private Component videoStatus() {
        FarLandSession open = session;
        return Component.translatable("litelights.option.far_terrain.video_in_use.value", megabytes(open == null ? 0 : open.videoMemoryBytes()));
    }

    private static String megabytes(long bytes) {
        return String.format(Locale.ROOT, "%.1f", bytes / 1048576.0);
    }

    /** For QA: the predicted structures' pieces reaching into a rectangle (Decorations.piecesTouching); empty without predictions. */
    public java.util.List<String> predictedPieces(int minX, int minZ, int maxX, int maxZ) {
        FarLandSession open = session;
        PredictedLand predicted = open == null ? null : open.predictions();
        if (predicted == null || predicted.decorations() == null) {
            return java.util.List.of();
        }
        return predicted.decorations().piecesTouching(minX, minZ, maxX, maxZ);
    }

    /** For QA: the fill's frame back-off (off by default) on or off for whole fills; the A/B switch farland.fillbackoff turns it on frame by frame. */
    public void fillBackOffForQa(boolean on) {
        PredictedLand.frameBackOff(on);
    }

    /** For QA: deletes this world's predicted land and starts it again (Clear predicted land). */
    public void clearPredictionsForQa() {
        if (seedGeneration != null) {
            seedGeneration.clear();
        }
    }

    /** For QA: a small video memory budget, so letting go of meshes for new ones happens within a short run; 0 for the setting's. */
    public void videoMemoryForQa(long bytes) {
        FarLandSettings.budgetForQa = bytes;
    }

    /** For QA: has Keep refining take the frame rate as under its pause floor, or read it again. */
    public void slowFramesForQa(boolean slow) {
        if (seedGeneration != null) {
            seedGeneration.slowFramesForQa = slow;
        }
    }

    /** For QA: how far land reaches in eight directions from the camera (FarLandSession.shape); empty without a session. */
    public Map<String, Object> shapeForQa() {
        FarLandSession open = session;
        if (open == null || settings == null) {
            return Map.of();
        }
        var camera = LiteLightsApi.frame().camera();
        return open.shape(camera.x(), camera.z(), settings.distance.get().blocks, settings.firstFill.get().blocks, settings.detail.get().levelDistance);
    }

    /** For QA: every stored tile's revision, visited and predicted; empty without a session. */
    public Map<String, Map<Long, Long>> revisionsForQa() {
        FarLandSession open = session;
        return open == null ? Map.of() : open.revisions();
    }

    /** For QA: what far terrain is doing. */
    public Map<String, Object> describe() {
        Map<String, Object> state = new LinkedHashMap<>();
        state.put("enabled", settings != null && settings.enabled.on());
        state.put("session", session != null);
        state.put("sessionsOpened", sessionsOpened);
        state.put("drawn", drawn);
        state.put("heldBack", heldForSeed);
        state.put("heldAfterJump", heldBack && !heldForSeed);
        state.put("heldFrames", heldFrames);
        state.put("retryFrames", retryFrames);
        state.put("failuresInARow", failuresInARow);
        NearTerrain near = LiteLightsApi.nearTerrain();
        state.put("nearSodium", near.sodium());
        state.put("sodiumSpherical", near.sphericalReach());
        state.put("sodiumFogOcclusion", near.fogOcclusion());
        state.put("nearHeightUnlimited", NearHeightLimit.lifted());
        state.put("sodiumHeightLifted", SodiumHeightHook.liftedInSodium());
        state.put("sodiumHeightUnavailable", String.valueOf(SodiumHeightHook.whyUnavailable()));
        state.put("frameFog", frameFog.toString());
        state.put("failures", failures);
        state.put("farSnow", snow.active() + ": " + snow.describe());
        state.put("passes", passes);
        state.put("threads", Thread.getAllStackTraces().keySet().stream().filter(thread -> thread.getName().startsWith("LiteLights far terrain")).count());
        if (session != null) {
            state.putAll(session.describe());
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null) {
                state.put("seamPicture", session.seamPicture(LiteLightsApi.nearTerrain(), level, LiteLightsApi.frame().camera()));
            }
        }
        if (seedGeneration != null) {
            state.put("seedGeneration", seedGeneration.describe());
        }
        return state;
    }
}
