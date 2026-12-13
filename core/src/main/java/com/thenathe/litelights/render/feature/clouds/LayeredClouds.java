package com.thenathe.litelights.render.feature.clouds;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.thenathe.layeredclouds.FairClouds;
import com.thenathe.layeredclouds.LayeredBuild;
import com.thenathe.layeredclouds.LayeredBuilder;
import com.thenathe.layeredclouds.LayeredFade;
import com.thenathe.layeredclouds.LayeredField;
import com.thenathe.layeredclouds.LayeredInside;
import com.thenathe.layeredclouds.LayeredLevels;
import com.thenathe.layeredclouds.LayeredWeather;
import com.thenathe.litelights.api.VulkanOnly;
import com.thenathe.litelights.clouds.field.CloudDrift;
import com.thenathe.litelights.clouds.field.CloudSky;
import com.thenathe.litelights.clouds.field.CloudWeather;
import com.thenathe.litelights.clouds.field.IntegratedWind;
import com.thenathe.litelights.clouds.field.LayeredSkyWeather;
import com.thenathe.litelights.clouds.field.RegionalSky;
import com.thenathe.litelights.clouds.field.RegionalStorm;
import com.thenathe.litelights.clouds.field.StormPresence;
import com.thenathe.litelights.clouds.field.VanillaWeatherSky;
import com.thenathe.litelights.clouds.field.WeatherForecast;
import com.thenathe.litelights.config.DimensionOptions.Aspect;
import com.thenathe.litelights.config.LiteLightsOptions;
import com.thenathe.litelights.render.LiteLightsRenderer;
import com.thenathe.litelights.render.LiteMath;
import com.thenathe.litelights.render.RenderSettings;
import com.thenathe.litelights.render.RenderSettingsAccess;
import com.thenathe.litelights.render.api.LiteRenderEvents;
import com.thenathe.litelights.render.api.RenderFeature;
import com.thenathe.litelights.render.api.RenderFeatureStatus;
import com.thenathe.litelights.render.feature.climate.LocalClimate;
import com.thenathe.litelights.render.feature.climate.RegionalRain;
import com.thenathe.litelights.render.feature.water.CameraWaterBody;
import com.thenathe.litelights.render.frame.DimensionGate;
import com.thenathe.litelights.render.frame.FrameFlags;
import com.thenathe.litelights.render.frame.FrameState;
import com.thenathe.litelights.render.frame.WeatherPreview;
import com.thenathe.litelights.render.pipeline.PipelineOwners;
import com.thenathe.litelights.util.WorldSeedHash;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinWorkerThread;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.saveddata.WeatherData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Layered clouds (the Clouds row's Layered choice): vanilla's Fancy boxes in up to four levels
 * of sky, each with its own box size, with rounded clumps and tall billowing clouds that reach up through the
 * levels as one shape, and storms where the weather says (the Layered Clouds library). A hybrid of Fancy and the
 * Dynamic clouds: Fancy's crisp, flat-shaded, see-through boxes, the Dynamic clouds' weather.
 *
 * <ul>
 *   <li><b>Where it draws:</b> into the main target after the solid world and far terrain and before
 *   translucent terrain, in both transparency modes, as the Dynamic clouds do: first the shadows on
 *   the land (with the Cloud shadows row on), then the boxes ({@link LayeredDraw}), writing their
 *   depth, so water, glass and particles in front blend over them as over land.</li>
 *   <li><b>Builds:</b> every few seconds on worker threads ({@link LayeredBuilder}), meshing only
 *   chunks whose cloud may have changed; boxes that appeared or went since the shown build fade in or
 *   out with a dither, eased in and out, over three seconds for the weather and the camera and one
 *   for a settings row, and the first clouds in a world fade in from an empty sky. A build made
 *   afresh (a jump, another sky) fades in on the pixels the one it replaces fades out on (Layered
 *   Clouds' {@link LayeredFade}). The wind is an offset, so drifting needs no build.</li>
 *   <li><b>The weather:</b> the same as the Dynamic clouds' (the same pace, storms and wind, through
 *   the same classes): LiteLights' own sky follows the level's rain at a pace a sky can, and with
 *   Almanac's regional weather the storms are drawn where they are and its rain shown under them.</li>
 *   <li><b>Inside a cloud</b> the storm fog thickens toward the cloud's colour as the camera crosses the
 *   cloud's face: clear a step outside, full a step in, as hard-faced boxes should be (Layered Clouds'
 *   {@link LayeredInside}, clouds-124), and crossing between builds with their fade.</li>
 * </ul>
 *
 * <p>While another choice is on nothing here runs, and its workers and buffers are let go ten
 * seconds after the choice changes.
 */
public final class LayeredClouds {
    private static final LayeredClouds INSTANCE = new LayeredClouds();

    /** A camera this far from where the shown build was made gets a new build even while the world stands still, in blocks. */
    private static final double MOVED_BLOCKS = 96.0;
    /** A build that changed nothing waits this many changes' fades before the next. */
    private static final int QUIET_TRANSITIONS = 2;
    /**
     * Without Almanac, while the weather is changing (the deck or the thunderheads this far from the shown build's), the
     * next build starts as soon as the shown change is half faded in rather than waiting out the usual pause, and fades in
     * over this many seconds, so a quick change of weather ({@link CloudWeather.Pace#QUICK}) reaches the sky smoothly
     * instead of a build or two late.
     */
    private static final float WEATHER_MOVED = 0.02f;
    private static final double QUICK_WEATHER_SECONDS = 2.5;
    /**
     * At that pace a build is made with the deck and thunderheads as they will be this many ticks on while they close in
     * or build, where vanilla's weather is heading: a rain deck closes in one build, fading in while vanilla's rain comes
     * in. A clearing follows the deck as it is, a build every second or two, so rain never falls from a sky drawn clear.
     */
    private static final int QUICK_LEAD_TICKS = 100;
    /** A settings change waiting behind a slower fade has that fade end within this many seconds. */
    private static final double HURRY_SECONDS = 0.25;
    /** The clouds fade out over this share of the reach, to its end. */
    private static final float FADE_SHARE = 0.15f;
    /** A camera this far (in blocks, across the ground) from where the shown build was made is a jump: a new build at once. */
    private static final double JUMP_BLOCKS = 600.0;
    private static final long RELEASE_NANOS = 10_000_000_000L;
    /** The thickest the fog gets deep inside a cloud, per block: about 20 blocks of sight. */
    private static final float INSIDE_FOG_DENSITY = 0.05f;
    /** With vanilla's fog, how far one sees deep inside a cloud, in blocks. */
    private static final float INSIDE_SIGHT = 48.0f;
    private static final double COVER_AROUND = 32.0;
    private static final int STORMS_EVERY = 20;
    private static final double STORMS_BEYOND_REACH = 2_048.0;
    private static final double WIND_AHEAD = 48_000.0;
    private static final double TOPS_AROUND = 48.0;
    private static final float TOPS_FADE_UNDER = 24.0f;
    private static final float TOPS_FADE_OVER = 8.0f;
    private static final float TOPS_EASE = 0.06f;
    /** Within this many blocks of the clouds' heights the camera may be in one: both sides of each face are drawn. */
    private static final float AMONG_THE_CLOUDS = 12.0f;
    /** The height the shadows are cast from: the low level's middle, in blocks over the floor. */
    private static final float SHADOWS_CAST_FROM = 24.0f;
    /** The curtains hang from this far over the floor: about a Layered deck's base. */
    private static final float RAIN_FROM_OVER_FLOOR = 4.0f;
    private static final float NIGHT_RED = 0.12f;
    private static final float NIGHT_GREEN = 0.135f;
    private static final float NIGHT_BLUE = 0.19f;

    /**
     * Where a build's clouds sit in the world: the wind that carries them, on Almanac's weather clock
     * or the game's, over which floor.
     */
    private record Placement(CloudDrift wind, boolean regional, float floor) {
    }

    private final CloudWeather pace = new CloudWeather();
    private final StormPresence storms = new StormPresence();
    /** Almanac's storms' rain, for the curtains under distant ones; the Layered decks sit just over the floor. */
    private final RainCurtains rain = new RainCurtains(RAIN_FROM_OVER_FLOOR);
    private int stormsDue;
    private @Nullable ClientLevel pacedLevel;
    private volatile boolean pacing;
    private float underTops = 1.0f;
    private float rainCloudTop = Float.NaN;

    private @Nullable ForkJoinPool workers;
    private @Nullable LayeredBuilder builder;
    private @Nullable LayeredDraw draw;
    private @Nullable CompletableFuture<LayeredBuild> building;
    private boolean buildingJump;
    private double buildingSeconds = LayeredFade.CHANGE_SECONDS;
    private @Nullable LayeredBuild ready;
    private boolean readyJump;
    /** How long the waiting build's change takes to fade in: quicker for a settings row's. */
    private double readySeconds = LayeredFade.CHANGE_SECONDS;
    private @Nullable LayeredBuild shown;
    /**
     * On the real clock rather than in game ticks, so a frozen or sped-up world (or a paused one) still finishes
     * its fades, and a server running behind can't set them back.
     */
    private final LayeredFade fade = new LayeredFade();
    /** The build a build made afresh took over from, drawn fading out until the fade ends, and where it sits. */
    private @Nullable LayeredBuild leaving;
    private @Nullable Placement leavingPlacement;
    /**
     * Where the shown build sits. The same as the sky being built, except for the moment after the
     * sky changes in a level (Almanac's weather arriving after joining, another cloud height), when
     * the clouds shown stay until the new sky's first build is in.
     */
    private @Nullable Placement shownPlacement;
    /** The shown build's drift and floor this frame. */
    private double shownDriftX;
    private double shownDriftZ;
    private float shownFloor = Float.NaN;
    /** The build the shown one took over from as a change, for the veil inside a cloud while the change fades in. */
    private @Nullable LayeredBuild changedFrom;
    /** The leaving build's drift and floor this frame. */
    private double leavingDriftX;
    private double leavingDriftZ;
    private float leavingFloor;
    /** This frame's fades ({@link LayeredFade}): the shown change, the shown build as a whole, and the leaving build. */
    private float shownChange = 1.0f;
    private float shownWhole = 1.0f;
    private float leavingFrom = 1.0f;
    /** The sky changed while clouds were shown: the next build is made afresh and fades in over the old. */
    private boolean newSky;
    private double swapSeconds;
    private double swapFadeSeconds = LayeredFade.CHANGE_SECONDS;
    private double lastBuildSeconds = Double.NEGATIVE_INFINITY;
    /** The deck and thunderheads the last build was made with (at the quick pace, closing in, where they were heading). */
    private float builtRain;
    private float builtThunder;
    /** The fair-weather settings, levels and detail the last build was asked for: a change starts the next build at once, fading in. */
    private @Nullable FairClouds builtFair;
    private int builtLevels;
    private int builtDetail;
    private int quietBuilds;
    private long builds;
    private double skyTick;
    private long seed;
    private float floor = Float.NaN;
    private boolean regional;
    private @Nullable CloudDrift wind;
    private @Nullable CompletableFuture<Void> windSummed;
    private @Nullable ClientLevel builtLevel;
    private boolean drawThisFrame;
    private long lastChosenNanos;
    private int shownReach;
    // The render thread's own cost and the workers', for QA.
    private long prepareNanos;
    private long mostPrepareNanos;
    private int prepareFrames;
    private volatile double lastBuildMillis;

    private double cameraX;
    private double cameraY;
    private double cameraZ;
    private float colourRed = 1.0f;
    private float colourGreen = 1.0f;
    private float colourBlue = 1.0f;
    private float moonlight = 1.0f;
    private float inside;

    private LayeredClouds() {
    }

    public static LayeredClouds get() {
        return INSTANCE;
    }

    /** From LiteLightsClient, after sky-fog, so the veil inside a cloud joins the storm fog sky-fog has just worked out. */
    public static void register() {
        PipelineOwners.claim(RenderFeature.LAYERED_CLOUDS, LayeredDraw.DEPTH, LayeredDraw.DEPTH_BOTH_SIDES, LayeredDraw.COLOUR,
            LayeredDraw.COLOUR_BOTH_SIDES, LayeredDraw.SHADOWS, LayeredDraw.SHADE_MAP, LayeredDraw.RAIN);
        ClientTickEvents.END_CLIENT_TICK.register(INSTANCE::onClientTick);
        LiteRenderEvents.FRAME_UPDATE.register(INSTANCE::onFrameUpdate);
    }

    /** Whether the Clouds row has the Layered clouds chosen (whether or not they can draw here). */
    public static boolean chosen(RenderSettings settings) {
        return settings.sky().clouds() == RenderSettings.CloudStyle.LAYERED;
    }

    /** Whether they may draw this frame: chosen, the sky allowed in this dimension, not failed. */
    public boolean mayDraw() {
        return chosen(RenderSettingsAccess.current()) && DimensionGate.allows(Aspect.SKY)
            && RenderFeatureStatus.mayRun(RenderFeature.LAYERED_CLOUDS);
    }

    // ---- The weather (the same pace and storms as the Dynamic clouds') -------------------------

    /** Whether the shown weather follows the clouds' pace in this level (render.frame.ShownWeather). */
    public boolean pacesWeather(ClientLevel level) {
        return pacing && level == pacedLevel;
    }

    public float shownRain(float partialTicks) {
        return pace.shownRain(partialTicks) * underTops;
    }

    public float shownThunder(float partialTicks) {
        return pace.shownThunder(partialTicks) * underTops;
    }

    public float shownWorldRain(float partialTicks) {
        return pace.shownWorldRain(partialTicks);
    }

    public float shownWorldThunder(float partialTicks) {
        return pace.shownWorldThunder(partialTicks);
    }

    /** A real lightning bolt was first seen: thunderheads still building catch up faster. */
    public void boltStruck() {
        if (pacing) {
            pace.boltStruck();
        }
    }

    /**
     * How high the weather reaches under the clouds shown, in world y: the top of the cloud the rain
     * falls from round the camera and the band the weather thins out over it. Negative infinity
     * where no such cloud is near; NaN with nothing built (climate.RegionalRain).
     */
    public float rainCloudCeiling() {
        return rainCloudTop + TOPS_FADE_OVER;
    }

    private void onClientTick(Minecraft minecraft) {
        if (VulkanOnly.switchedOff()) {
            return;
        }
        ClientLevel level = minecraft.level;
        boolean chosen = chosen(RenderSettingsAccess.current());
        if (chosen) {
            lastChosenNanos = System.nanoTime();
        }
        if (level == null || !chosen) {
            pacing = false;
            underTops = 1.0f;
            rainCloudTop = Float.NaN;
            if (level != pacedLevel || System.nanoTime() - lastChosenNanos > RELEASE_NANOS) {
                pace.reset();
                pacedLevel = null;
            }
            if (level == null || System.nanoTime() - lastChosenNanos > RELEASE_NANOS) {
                release();
            }
            return;
        }
        if (level != pacedLevel) {
            pace.reset();
            storms.clear();
            stormsDue = 0;
            pacedLevel = level;
        }
        pacing = level.canHaveWeather() && DimensionGate.allows(Aspect.SKY) && RenderFeatureStatus.mayRun(RenderFeature.LAYERED_CLOUDS);
        Vec3 camera = minecraft.gameRenderer.mainCamera().position();
        if (regionalWeather(level)) {
            followStorms(level, camera);
        } else {
            followOwnSky(minecraft, level);
        }
        rainCloudTop = rainCloudTopOver(camera);
        underTops += Math.clamp(underTopsTarget(camera.y, rainCloudTop) - underTops, -TOPS_EASE, TOPS_EASE);
    }

    /** Whether Almanac's regional weather decides the sky here: an Almanac new enough, with its regional weather on. */
    public static boolean regionalWeather(ClientLevel level) {
        return LocalClimate.fromAlmanac() && AlmanacStorms.regional(level);
    }

    private void followStorms(ClientLevel level, Vec3 camera) {
        if (--stormsDue <= 0) {
            refreshStorms(level, camera.x, camera.z);
        }
        storms.tick();
        boolean upToTheCloud = RegionalRain.shows(level);
        float rain = upToTheCloud ? RegionalRain.rain(1.0f) : level.getRainLevel(1.0f);
        float thunder = upToTheCloud ? RegionalRain.thunder(1.0f) : level.getThunderLevel(1.0f);
        pace.tickUnder(rain, thunder, LocalClimate.realWorldRain(level), LocalClimate.realWorldThunder(level),
            regional && shown != null && builtLevel == level ? cloudCoverOverhead() : 1.0f);
    }

    private void refreshStorms(ClientLevel level, double x, double z) {
        stormsDue = STORMS_EVERY;
        int reach = RenderSettingsAccess.current().sky().cloudReach();
        double tick = AlmanacStorms.weatherTick(level, 0.0f);
        storms.update(AlmanacStorms.near(level, x, z, reach + STORMS_BEYOND_REACH), tick, x, z, reach);
    }

    private void followOwnSky(Minecraft minecraft, ClientLevel level) {
        // Almanac's weather keeps the sky's own slow pace; without it the clouds follow vanilla's rain quickly.
        pace.use(LocalClimate.fromAlmanac() ? CloudWeather.Pace.SKY : CloudWeather.Pace.QUICK);
        float rainDue = 0.0f;
        float thunderDue = 0.0f;
        ServerLevel server = serverLevelOf(minecraft, level);
        if (server != null) {
            WeatherData weather = server.getWeatherData();
            int clear = weather.getClearWeatherTime();
            int untilRain = WeatherForecast.ticksUntilRain(weather.isRaining(), weather.getRainTime(), clear);
            int untilThunder = WeatherForecast.ticksUntilThunder(weather.isRaining(), weather.getRainTime(), weather.isThundering(),
                weather.getThunderTime(), clear);
            rainDue = untilRain == WeatherForecast.UNKNOWN ? 0.0f : CloudWeather.dueness(untilRain, pace.pace().rainLeadTicks());
            thunderDue = untilThunder == WeatherForecast.UNKNOWN ? 0.0f : CloudWeather.dueness(untilThunder, pace.pace().thunderLeadTicks());
        }
        pace.tick(level.getRainLevel(1.0f), level.getThunderLevel(1.0f), LocalClimate.realWorldRain(level),
            LocalClimate.realWorldThunder(level), rainDue, thunderDue);
    }

    /** As the Dynamic clouds take it: only in single player, only while the weather runs, and not where a seasons mod shares the rain out. */
    private static @Nullable ServerLevel serverLevelOf(Minecraft minecraft, ClientLevel level) {
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server == null || LocalClimate.sharesRainOut()) {
            return null;
        }
        ServerLevel serverLevel = server.getLevel(level.dimension());
        if (serverLevel == null || !serverLevel.canHaveWeather() || !serverLevel.getGameRules().get(GameRules.ADVANCE_WEATHER)) {
            return null;
        }
        return serverLevel;
    }

    /** How much of the low level within about 32 blocks round the camera holds cloud, 0..1; 0 with nothing built. */
    public float cloudCoverOverhead() {
        LayeredBuild build = shown;
        if (build == null) {
            return 0.0f;
        }
        return build.coverAround(cameraX - shownDriftX, cameraZ - shownDriftZ, COVER_AROUND);
    }

    private float rainCloudTopOver(Vec3 position) {
        LayeredBuild build = shown;
        if (build == null) {
            return Float.NaN;
        }
        float top = build.rainCloudTopAround(position.x - shownDriftX, position.z - shownDriftZ, TOPS_AROUND);
        return top < 0.0f ? Float.NEGATIVE_INFINITY : shownFloor + top;
    }

    private static float underTopsTarget(double cameraY, float rainCloudTop) {
        if (Float.isNaN(rainCloudTop) || rainCloudTop == Float.NEGATIVE_INFINITY) {
            return 1.0f;
        }
        float over = (float) (cameraY - rainCloudTop);
        return 1.0f - LiteMath.smoothstep(-TOPS_FADE_UNDER, TOPS_FADE_OVER, over);
    }

    // ---- Each frame ---------------------------------------------------------------------------

    /**
     * Before the frame's translucent pass (from LiteClouds, in vanilla's cloud prepare): takes in a
     * finished build, uploads a slice of it, swaps once the last change has faded in and starts the
     * next build. The shown build stays until the next is uploaded.
     *
     * @param color   vanilla's cloud colour (only its alpha is used: the dimension's clouds shown at all)
     * @param bottomY the clouds' height in this dimension: the floor
     */
    public void prepare(int color, float bottomY, Vec3 camera, long gameTime, float partialTicks) {
        drawThisFrame = false;
        // No shade for the water unless this frame's clouds draw one (LayeredDraw).
        LiteLightsRenderer.get().setCloudShade(null);
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        long started = System.nanoTime();
        try {
            // The game time may step back a few ticks: a client keeps its own and takes the server's
            // every second, and a server running behind (a new world generating) sends an earlier one.
            // Nothing here needs it to only go forward; the fades run on the clock.
            double tick = gameTime + (double) partialTicks;
            long levelSeed = WorldSeedHash.forLooks();
            boolean regionalNow = regionalWeather(level);
            int levelsNow = LiteLightsOptions.CLOUD_LEVELS.value();
            FairClouds fairNow = SharedCloudChoice.fairCloudsNow();
            int detailNow = SharedCloudChoice.detailNow();
            if (level != builtLevel || levelSeed != seed || bottomY != floor || regionalNow != regional) {
                if (level == builtLevel && shown != null) {
                    // Another sky in the same level (Almanac's weather arriving a moment after joining,
                    // another cloud height): the clouds shown stay until the new sky's first build is in.
                    dropBuilds();
                    newSky = true;
                } else {
                    forget();
                }
                builtLevel = level;
                seed = levelSeed;
                floor = bottomY;
                regional = regionalNow;
                storms.startAfresh();
                wind = regional ? almanacWind(level) : VanillaWeatherSky.windOf(levelSeed);
            }
            ensureResources();
            skyTick = regional ? AlmanacStorms.weatherTick(level, partialTicks) : tick;
            double seconds = System.nanoTime() / 1.0e9;
            // Almanac's wind may still be being summed up to now; nothing new is built until it is.
            boolean windReady = windSummed == null || windSummed.isDone();
            int reach = RenderSettingsAccess.current().sky().cloudReach();
            shownReach = reach;
            cameraX = camera.x;
            cameraY = camera.y;
            cameraZ = camera.z;

            if (building != null && building.isDone()) {
                LayeredBuild built = building.join();
                building = null;
                if (built.changed() || shown == null || buildingJump) {
                    ready = built;
                    readyJump = buildingJump;
                    readySeconds = buildingSeconds;
                    quietBuilds = 0;
                } else {
                    quietBuilds++;
                }
            }
            if (leaving != null && !fade.leaving(seconds)) {
                endLeaving();
            }
            if (ready != null) {
                takeOver(seconds);
            }
            placeShown(level, tick, partialTicks);
            shownChange = fade.change(seconds);
            if (shownChange >= 1.0f) {
                changedFrom = null;
            }
            shownWhole = fade.whole(seconds);
            leavingFrom = fade.leavingFrom(seconds);
            boolean jumped = shown != null && cameraMoved(shown, JUMP_BLOCKS);
            boolean levelsChanged = shown != null && builtLevels != levelsNow;
            boolean fairChanged = shown != null && builtFair != null && !builtFair.sameSky(fairNow, levelsNow);
            boolean detailChanged = shown != null && builtDetail != detailNow;
            boolean settingsChanged = levelsChanged || fairChanged || detailChanged;
            boolean afresh = shown == null || jumped || newSky;
            if (settingsChanged) {
                // The screen should answer: a slow weather fade still running ends soon, so the change can show.
                fade.hurry(seconds, HURRY_SECONDS);
            }
            if (windReady && building == null && (ready == null || jumped)
                    && (afresh || settingsChanged || dueForBuild(seconds, shown))) {
                if (jumped && ready != null) {
                    draw.dropPending();
                    ready = null;
                }
                if (regional && (shown == null || jumped || newSky)) {
                    storms.startAfresh();
                    refreshStorms(level, camera.x, camera.z);
                }
                double fadeSeconds = settingsChanged ? LayeredFade.SETTINGS_SECONDS
                    : quickWeatherMoving() ? QUICK_WEATHER_SECONDS : LayeredFade.CHANGE_SECONDS;
                startBuild(seconds, reach, levelsNow, fairNow, detailNow, afresh, fadeSeconds);
                newSky = false;
            }
            clearColour(color);
            drawThisFrame = shown != null;
            RenderFeatureStatus.succeeded(RenderFeature.LAYERED_CLOUDS);
        } catch (RuntimeException error) {
            forget();
            RenderFeatureStatus.failed(RenderFeature.LAYERED_CLOUDS, error);
        }
        long spent = System.nanoTime() - started;
        prepareNanos += spent;
        mostPrepareNanos = Math.max(mostPrepareNanos, spent);
        prepareFrames++;
    }

    /** The clouds' colour for the time of day alone; each face darkens by its own storminess (layered.vsh). */
    private void clearColour(int vanilla) {
        float daylight = LiteMath.smoothstep(0.0f, 1.0f, LiteLightsRenderer.get().frame().sunColor.w);
        colourRed = LiteMath.lerp(NIGHT_RED, 1.0f, daylight);
        colourGreen = LiteMath.lerp(NIGHT_GREEN, 1.0f, daylight);
        colourBlue = LiteMath.lerp(NIGHT_BLUE, 1.0f, daylight);
        moonlight = 1.0f;
        if (ARGB.alpha(vanilla) == 0) {
            colourRed = colourGreen = colourBlue = 0.0f;
            moonlight = 0.0f;
        }
    }

    private CloudDrift almanacWind(ClientLevel level) {
        ensureResources();
        IntegratedWind almanac = AlmanacStorms.wind(level);
        double until = AlmanacStorms.weatherTick(level, 0.0f) + WIND_AHEAD;
        windSummed = CompletableFuture.runAsync(() -> almanac.prepare(until), workers);
        return almanac;
    }

    /**
     * Uploads a slice of the waiting build and, once all of it is in and the shown build's own fade has ended (at once
     * with nothing shown or after a jump), shows it: fading in from an empty sky if nothing was shown, over the old build
     * if it was made afresh, or as a change from it.
     */
    private void takeOver(double seconds) {
        boolean atOnce = shown == null || readyJump;
        if (!draw.uploading()) {
            if (leaving != null) {
                if (!atOnce) {
                    // The back buffer still holds the build fading out; this one goes up once it has gone.
                    return;
                }
                endLeaving();
            }
            draw.begin(ready);
        }
        if (!fade.mayTakeOver(draw.uploadSome(atOnce), atOnce, seconds)) {
            return;
        }
        LayeredFade.Takeover how = shown == null ? LayeredFade.Takeover.FIRST
            : readyJump ? LayeredFade.Takeover.WHOLE : LayeredFade.Takeover.CHANGE;
        double fadeSeconds = switch (how) {
            case FIRST -> LayeredFade.FIRST_SECONDS;
            case WHOLE -> LayeredFade.WHOLE_SECONDS;
            case CHANGE -> readySeconds;
        };
        boolean keepLeaving = how == LayeredFade.Takeover.WHOLE;
        draw.swap(keepLeaving);
        changedFrom = how == LayeredFade.Takeover.CHANGE ? shown : null;
        leaving = keepLeaving ? shown : null;
        leavingPlacement = keepLeaving ? shownPlacement : null;
        shown = ready;
        shownPlacement = new Placement(wind, regional, floor);
        ready = null;
        fade.tookOver(how, seconds, fadeSeconds);
        swapSeconds = seconds;
        swapFadeSeconds = fadeSeconds;
    }

    private void endLeaving() {
        leaving = null;
        leavingPlacement = null;
        if (draw != null) {
            draw.endLeaving();
        }
    }

    private boolean dueForBuild(double seconds, LayeredBuild build) {
        // The next build starts while the shown change still fades in, so it is ready as that ends.
        if (seconds - swapSeconds < swapFadeSeconds * 0.5) {
            return false;
        }
        if (quickWeatherMoving()) {
            return true;
        }
        double wait = LayeredFade.CHANGE_SECONDS * (quietBuilds > 0 ? QUIET_TRANSITIONS : 1);
        return seconds - lastBuildSeconds >= wait || cameraMoved(build, MOVED_BLOCKS);
    }

    /** Whether the clouds follow the world's weather at the quick pace (no Almanac, no weather previewed). */
    private boolean quickPace() {
        return pace.pace() == CloudWeather.Pace.QUICK && !WeatherPreview.active();
    }

    /** Whether, at the quick pace, where the weather is heading has moved since the last build was made. */
    private boolean quickWeatherMoving() {
        return quickPace() && (Math.abs(pace.rainAhead(QUICK_LEAD_TICKS) - builtRain) >= WEATHER_MOVED
            || Math.abs(pace.thunderAhead(QUICK_LEAD_TICKS) - builtThunder) >= WEATHER_MOVED);
    }

    private void startBuild(double seconds, int reach, int levelsNow, FairClouds fair, int detail, boolean afresh, double fadeSeconds) {
        lastBuildSeconds = seconds;
        builtFair = fair;
        builtLevels = levelsNow;
        builtDetail = detail;
        buildingSeconds = fadeSeconds;
        // A previewed weather shows its clouds at once; the world's weather comes at the clouds' pace.
        boolean quick = quickPace();
        builtRain = quick ? pace.rainAhead(QUICK_LEAD_TICKS) : pace.rain();
        builtThunder = quick ? pace.thunderAhead(QUICK_LEAD_TICKS) : pace.thunder();
        float rain = WeatherPreview.rain(builtRain);
        float thunder = WeatherPreview.thunder(builtThunder);
        List<RegionalStorm> drawnStorms = regional && !WeatherPreview.active() ? storms.storms() : null;
        CloudDrift drift = wind;
        double atTick = skyTick;
        double worldX = cameraX;
        double worldZ = cameraZ;
        // Seen from below, the fair-weather clouds thin toward the horizon by the camera's height under them.
        double cameraHeight = cameraY - floor;
        long worldSeed = seed;
        float base = floor;
        LayeredBuilder current = builder;
        boolean shadows = RenderSettingsAccess.current().sky().cloudShadows();
        long number = builds++;
        building = CompletableFuture.supplyAsync(() -> {
            long started = System.nanoTime();
            double driftX = drift.driftX(atTick);
            double driftZ = drift.driftZ(atTick);
            double around = reach + STORMS_BEYOND_REACH;
            CloudSky sky = drawnStorms != null
                ? RegionalSky.sky(worldSeed, base, atTick, drawnStorms, drift, worldX, worldZ, around)
                : VanillaWeatherSky.sky(worldSeed, base, atTick, rain, thunder, worldX, worldZ, around);
            LayeredWeather weather = LayeredSkyWeather.of(sky, atTick, drift);
            LayeredBuild built = current.build(new LayeredBuilder.Request(LayeredField.skySeed(worldSeed), levelsNow, weather,
                worldX - driftX, worldZ - driftZ, reach, number, afresh, shadows, fair, detail, cameraHeight));
            lastBuildMillis = (System.nanoTime() - started) / 1.0e6;
            return built;
        }, workers);
        buildingJump = afresh;
    }

    /**
     * The shown build's drift and floor this frame, on its own wind and clock (another sky's while a new sky's first build
     * is made), and the leaving build's on its own.
     */
    private void placeShown(ClientLevel level, double gameTick, float partialTicks) {
        Placement placement = shownPlacement;
        if (placement == null) {
            return;
        }
        double tick = tickOf(placement, level, gameTick, partialTicks);
        shownDriftX = placement.wind().driftX(tick);
        shownDriftZ = placement.wind().driftZ(tick);
        shownFloor = placement.floor();
        Placement old = leavingPlacement;
        if (old != null) {
            double oldTick = tickOf(old, level, gameTick, partialTicks);
            leavingDriftX = old.wind().driftX(oldTick);
            leavingDriftZ = old.wind().driftZ(oldTick);
            leavingFloor = old.floor();
        }
    }

    private double tickOf(Placement placement, ClientLevel level, double gameTick, float partialTicks) {
        return placement.regional() == regional ? skyTick
            : placement.regional() ? AlmanacStorms.weatherTick(level, partialTicks) : gameTick;
    }

    /** Whether the camera is further than {@code blocks} across the ground from where the shown build was made, in cloud space. */
    private boolean cameraMoved(LayeredBuild build, double blocks) {
        double dx = cameraX - shownDriftX - build.cameraX();
        double dz = cameraZ - shownDriftZ - build.cameraZ();
        return dx * dx + dz * dz > blocks * blocks;
    }

    /** Whether a pass before translucent terrain is wanted this frame (mixin.water.LevelRendererWaterMixin). */
    public boolean wantsPassBeforeTranslucents() {
        return drawThisFrame;
    }

    /** Draws the shadows and the clouds into the main target, after the solid world and far terrain and before translucents. */
    public void drawBeforeTranslucents(RenderTarget mainTarget) {
        if (!drawThisFrame) {
            return;
        }
        drawThisFrame = false;
        LayeredBuild build = shown;
        if (build == null || shownPlacement == null || draw == null) {
            return;
        }
        try {
            double driftX = shownDriftX;
            double driftZ = shownDriftZ;
            double cameraAboveFloor = cameraY - shownFloor;
            boolean among = cameraAboveFloor > -AMONG_THE_CLOUDS
                && cameraAboveFloor < LayeredLevels.tallestBlocks() + AMONG_THE_CLOUDS;
            LayeredDraw.Frame frame = new LayeredDraw.Frame(build.originX() + driftX - cameraX, shownFloor - cameraY, build.originZ() + driftZ - cameraZ,
                colourRed, colourGreen, colourBlue, moonlight, shownChange, shownReach * (1.0f - FADE_SHARE), shownReach, among, shownWhole, 0.0f);
            LayeredBuild old = leaving;
            LayeredDraw.Frame leavingFrame = old == null || leavingPlacement == null ? null
                : new LayeredDraw.Frame(old.originX() + leavingDriftX - cameraX, leavingFloor - cameraY, old.originZ() + leavingDriftZ - cameraZ,
                    colourRed, colourGreen, colourBlue, moonlight, 1.0f, shownReach * (1.0f - FADE_SHARE), shownReach, among, 1.0f, leavingFrom);
            LayeredDraw.ShadowPlace shadows = null;
            LayeredBuild.ShadowMap map = draw.shownShadow();
            if (RenderSettingsAccess.current().sky().cloudShadows() && map != null) {
                shadows = new LayeredDraw.ShadowPlace(map.cornerX() + driftX - cameraX, map.cornerZ() + driftZ - cameraZ,
                    (float) (shownFloor + SHADOWS_CAST_FROM - cameraY), Math.min(shownReach, LayeredBuild.ShadowMap.SIZE * LayeredBuild.ShadowMap.TEXEL * 0.5f),
                    // The first clouds' shadows deepen as they fade in; a build replacing others keeps the shadows whole.
                    leaving == null ? shownWhole : 1.0f);
            }
            rain.update(regional && !WeatherPreview.active() ? storms.storms() : List.of(), skyTick, cameraX, cameraY, cameraZ,
                (float) (floor - cameraY), shownReach);
            float waterOverEye = CameraWaterBody.get().waterOverEye(Minecraft.getInstance().gameRenderer.mainCamera());
            draw.draw(mainTarget, frame, leavingFrame, shadows, rain, shownReach, waterOverEye);
        } catch (RuntimeException error) {
            RenderFeatureStatus.failed(RenderFeature.LAYERED_CLOUDS, error);
        }
    }

    /** The level's far plane, pushed out so the farthest cloud in reach is in front of it. */
    public float farPlane(float vanilla) {
        if (shown == null || !chosen(RenderSettingsAccess.current())) {
            return vanilla;
        }
        float reach = RenderSettingsAccess.current().sky().cloudReach();
        float vertical = Math.max(Math.abs(shownFloor - (float) cameraY), Math.abs(shownFloor + LayeredLevels.tallestBlocks() - (float) cameraY));
        return Math.max(vanilla, (float) Math.sqrt(reach * reach + vertical * vertical) + 64.0f);
    }

    // ---- Inside a cloud -----------------------------------------------------------------------

    /**
     * After sky-fog's frame update: inside a cloud the storm fog thickens toward the cloud's colour,
     * closing in as the camera crosses the cloud's face.
     */
    private void onFrameUpdate(FrameState frame, RenderSettings settings) {
        LayeredBuild build = shown;
        inside = 0.0f;
        if (build == null || !chosen(settings) || builtLevel != Minecraft.getInstance().level) {
            return;
        }
        inside = insideNow(build);
        if (inside <= 0.001f) {
            inside = 0.0f;
            return;
        }
        float density = INSIDE_FOG_DENSITY * inside;
        float existing = frame.stormFog.w;
        float weight = density / (existing + density);
        float shade = insideShade();
        frame.stormFog.set(LiteMath.lerp(frame.stormFog.x, colourRed * shade, weight), LiteMath.lerp(frame.stormFog.y, colourGreen * shade, weight),
            LiteMath.lerp(frame.stormFog.z, colourBlue * shade, weight), Math.max(existing, density));
        frame.featureFlags |= FrameFlags.FEATURE_STORM_FOG;
    }

    /**
     * How far the view has closed in round the camera, 0..1: the shown build's veil, crossing from the one it took over
     * from (or an empty sky) as it fades in, so a box appearing or going round the camera closes in or clears with it.
     */
    private float insideNow(LayeredBuild build) {
        double overFloor = cameraY - shownFloor;
        float now = LayeredInside.amount(build, cameraX - shownDriftX, overFloor, cameraZ - shownDriftZ);
        LayeredBuild old = leaving;
        LayeredBuild changed = changedFrom;
        float before = 0.0f;
        if (old != null) {
            before = LayeredInside.amount(old, cameraX - leavingDriftX, cameraY - leavingFloor, cameraZ - leavingDriftZ);
        } else if (changed != null) {
            before = LayeredInside.amount(changed, cameraX - shownDriftX, overFloor, cameraZ - shownDriftZ);
        }
        return LayeredInside.between(before, now, shownChange * shownWhole);
    }

    /** Vanilla's fog, where LiteLights' own doesn't replace it: inside a cloud it closes in as the camera crosses a face. */
    public void adjustVanillaFog(FogData fog) {
        if (inside <= 0.0f || (LiteLightsRenderer.get().frame().featureFlags & FrameFlags.FEATURE_LITE_FOG) != 0) {
            return;
        }
        fog.environmentalEnd = closeIn(fog.environmentalEnd);
        fog.renderDistanceEnd = closeIn(fog.renderDistanceEnd);
        fog.skyEnd = closeIn(fog.skyEnd);
        fog.cloudEnd = closeIn(fog.cloudEnd);
        float shade = insideShade();
        fog.color.set(LiteMath.lerp(fog.color.x, colourRed * shade, inside * 0.8f), LiteMath.lerp(fog.color.y, colourGreen * shade, inside * 0.8f),
            LiteMath.lerp(fog.color.z, colourBlue * shade, inside * 0.8f), fog.color.w);
    }

    private float closeIn(float distance) {
        return closeIn(distance, INSIDE_SIGHT, inside);
    }

    /**
     * A fog distance moved toward the sight deep inside a cloud by the veil, from its own value, so none jumps. The veil
     * blends the fog's thickness (one over the distance), as LiteLights' own fog does with its density, not the distance:
     * blending a few hundred blocks of sight toward 48 would leave the view clear until the veil is nearly whole.
     */
    static float closeIn(float distance, float inCloud, float veil) {
        if (distance <= inCloud || inCloud <= 0.0f) {
            return Math.min(distance, LiteMath.lerp(distance, inCloud, veil));
        }
        return 1.0f / LiteMath.lerp(1.0f / distance, 1.0f / inCloud, veil);
    }

    private float insideShade() {
        return 0.85f * (1.0f - 0.3f * pace.shownRain(1.0f) - 0.2f * pace.shownThunder(1.0f));
    }

    // ---- Lifecycle ----------------------------------------------------------------------------

    private void ensureResources() {
        if (workers == null) {
            int threads = Math.max(1, Math.min(3, Runtime.getRuntime().availableProcessors() / 4));
            workers = new ForkJoinPool(threads, pool -> {
                ForkJoinWorkerThread thread = ForkJoinPool.defaultForkJoinWorkerThreadFactory.newThread(pool);
                thread.setName("LiteLights layered clouds");
                thread.setDaemon(true);
                thread.setPriority(Thread.NORM_PRIORITY - 1);
                return thread;
            }, null, false);
        }
        if (builder == null) {
            builder = new LayeredBuilder(workers);
        }
        if (draw == null) {
            draw = new LayeredDraw();
        }
    }

    /** Drops every build, the shown one too (a new level); the next prepare builds afresh. */
    private void forget() {
        dropBuilds();
        endLeaving();
        fade.reset();
        shown = null;
        changedFrom = null;
        shownPlacement = null;
        newSky = false;
        drawThisFrame = false;
    }

    /** Drops the builds under way and waiting (their sky changed); the shown one stays until the next is in. */
    private void dropBuilds() {
        if (building != null) {
            building.cancel(false);
            building = null;
        }
        if (ready != null && draw != null) {
            draw.dropPending();
        }
        ready = null;
        quietBuilds = 0;
        lastBuildSeconds = Double.NEGATIVE_INFINITY;
        // A build still running would hand back chunks of the old sky as a change.
        builder = null;
    }

    private void release() {
        if (workers == null && draw == null) {
            return;
        }
        forget();
        if (draw != null) {
            draw.close();
            draw = null;
        }
        if (workers != null) {
            workers.shutdownNow();
            workers = null;
        }
        builtLevel = null;
        floor = Float.NaN;
        windSummed = null;
    }

    // ---- For QA -------------------------------------------------------------------------------

    /** The shown build, for QA's readings. */
    public @Nullable LayeredBuild shownBuild() {
        return shown;
    }

    /** How many faces are drawn. */
    public int drawnFaces() {
        return draw != null ? draw.drawnFaces() : 0;
    }

    /** The last build's wall time on the workers, in milliseconds. */
    public double lastBuildMillis() {
        return lastBuildMillis;
    }

    /** How deep inside a cloud the veil says the camera is, 0..1. */
    public float insideAmount() {
        return inside;
    }

    /** The render thread's time in prepare since the last call, per frame: {mean, most} in milliseconds. Starts counting again. */
    public double[] takePrepareMillis() {
        double[] millis = {prepareFrames == 0 ? 0.0 : prepareNanos / 1.0e6 / prepareFrames, mostPrepareNanos / 1.0e6};
        prepareNanos = 0L;
        mostPrepareNanos = 0L;
        prepareFrames = 0;
        return millis;
    }

    /** The wind the clouds ride and the sky's tick, for QA's placing of a camera under a given cloud. */
    public @Nullable CloudDrift drift() {
        return wind;
    }

    public double skyTick() {
        return skyTick;
    }

    public float floor() {
        return floor;
    }

    /** The clouds' own rain and thunder levels (how far the deck and storms have built). */
    public float deckLevel() {
        return pace.rain();
    }
}
