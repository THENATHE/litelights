package com.thenathe.litelights.render.feature.farterrain.land;

import com.thenathe.litelights.api.LiteLightsApi;
import com.thenathe.litelights.api.ModuleSettings.ChoiceSetting;
import com.thenathe.litelights.api.ModuleSettings.RowCost;
import com.thenathe.litelights.api.ModuleSettings.ToggleSetting;
import com.thenathe.litelights.api.ModuleSettings;
import com.thenathe.litelights.api.WorkProgress;
import java.util.function.Predicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/**
 * Far terrain's rows on the Far Terrain page (docs/SETTINGS-API.md), declared by the module
 * through the internal API. The switch is on by default since 1.3.1, the owner's choice (it was off
 * before, to keep the picture and cost as they were), and still tagged Experimental. With it off
 * nothing runs, nothing is stored and nothing is drawn.
 */
public final class FarLandSettings {
    public static final String FEATURE = "far_terrain";
    private static final String SECTION = "far_land";
    static final String SEED_SECTION = "far_seed_generation";
    private static final String EXPERIMENTAL = "litelights.tag.experimental";
    /** Beside this mod the game's features fail on predicted land, so Features keeps the stand-in trees (DECISIONS, seedgen-124). */
    static final String STREAMS_REFLOWING = "streamsreflowing";
    /** The near land this mod draws is what Grass on all sides matches, so the row is on by default beside it. */
    static final String LAMBDA_BETTER_GRASS = "lambdabettergrass";

    /** How far far terrain reaches. */
    public enum Distance {
        KM_1(1024), KM_2(2048), KM_4(4096), KM_8(8192), KM_16(16384);

        public final int blocks;

        Distance(int blocks) {
            this.blocks = blocks;
        }
    }

    /**
     * How large a voxel may look before its tile splits: a tile of level L is drawn from
     * {@code levelDistance << L} blocks out, so a voxel covers about the same few pixels everywhere.
     */
    public enum Detail {
        LOW(128), MEDIUM(256), HIGH(512), ULTRA(1024);

        public final int levelDistance;

        Detail(int levelDistance) {
            this.levelDistance = levelDistance;
        }
    }

    /** The most video memory the quads may take; Auto follows the distance. */
    public enum VideoMemory {
        AUTO(0), MB_256(256), MB_512(512), GB_1(1024), GB_2(2048), GB_4(4096);

        public final int megabytes;

        VideoMemory(int megabytes) {
            this.megabytes = megabytes;
        }
    }

    /**
     * Background workers that build far terrain's meshes and predict land from the seed, besides
     * the one that stores it. All but two leaves two of the processor's threads to the game.
     */
    public enum Threads {
        AUTO(0), ONE(1), TWO(2), THREE(3), FOUR(4), SIX(6), EIGHT(8), ALL_BUT_TWO(-1);

        public final int count;

        Threads(int count) {
            this.count = count;
        }
    }

    /**
     * How far past the Distance a fill from the seed goes on predicting land (its fifth stage,
     * FillPlan): land there isn't drawn, it is ready for travel or a longer Distance. The owner's
     * choices (litelights-idea.md, notes from play 2026-12-04): 32k, 64k, 128k blocks from the
     * player, and as far as it wants, which is where far terrain's coarsest level ends for the finest
     * Detail ({@link #FARTHEST_FILL_BLOCKS}).
     */
    public enum FirstFill {
        BLOCKS_32K(32_768), BLOCKS_64K(65_536), BLOCKS_128K(131_072), AS_FAR_AS_IT_WANTS(FARTHEST_FILL_BLOCKS);

        public final int blocks;

        FirstFill(int blocks) {
            this.blocks = blocks;
        }
    }

    /**
     * The fill's furthest reach, 256k blocks: where Ultra, the finest Detail, would want land
     * coarser than far terrain's coarsest tiles (TileKey.MAX_LEVEL); past it every Detail draws
     * the same coarsest tiles, and each doubling of the reach costs four times the tiles.
     */
    public static final int FARTHEST_FILL_BLOCKS = 262_144;

    /**
     * How far Keep refining draws full detail (FarLandSettings.refining), shown as that distance
     * (Refining distance; its stored id and values are 1.2.3's Refining passes, so a saved choice
     * loads as it was): each step draws full detail twice as far out as the one before, from the
     * Detail chosen, up to {@link #MAX_REFINED_LEVEL_DISTANCE}.
     */
    public enum RefinePasses {
        ONE(1), TWO(2), THREE(3);

        public final int passes;

        RefinePasses(int passes) {
            this.passes = passes;
        }
    }

    /** How much of the background threads refining may use, of those seed generation has. */
    public enum RefineImpact {
        LOW, MEDIUM, HIGH;

        /** Refining tasks running at once, of {@code workers}: one, half of them, or all. */
        public int workers(int workers) {
            return switch (this) {
                case LOW -> 1;
                case MEDIUM -> Math.max(1, workers / 2);
                case HIGH -> Math.max(1, workers);
            };
        }
    }

    /** The frame rate refining pauses under (Off: only a busy game server pauses it). */
    public enum RefinePause {
        OFF(0), FPS_30(30), FPS_45(45), FPS_60(60);

        public final int framesPerSecond;

        RefinePause(int framesPerSecond) {
            this.framesPerSecond = framesPerSecond;
        }
    }

    /**
     * The furthest full detail reaches however many passes run, 4 km: Ultra's level distance
     * doubled twice. Further, every tile within a 4 km Distance would be full detail, more video
     * memory than any limit holds.
     */
    public static final int MAX_REFINED_LEVEL_DISTANCE = 4096;

    private static final String REFINE_DISTANCE_KEY = "litelights.option.far_terrain.seed_refine_passes.";

    public final ToggleSetting enabled;
    /**
     * How far water is shaded: as the near water is (its colour and depth, the land under it seen
     * through, traced reflections, the swell's grain; needs water's scene copy), or plainly, a flat
     * colour by biome and depth with the sky's sheen at glancing angles, which costs a fraction and
     * needs no scene copy. Both ease from the near water's own look at the render distance's edge.
     */
    public enum WaterLook {
        FULL, PLAIN
    }

    public final ChoiceSetting<Distance> distance;
    public final ChoiceSetting<Detail> detail;
    public final ChoiceSetting<VideoMemory> videoMemory;
    public final ChoiceSetting<Threads> threads;
    public final ToggleSetting lights;
    /**
     * Ambient occlusion on far land: valleys, cliff feet and forest edges darkened a little by the
     * land round them, as the near land's smooth lighting does up close (far_shadow.fsh). On by
     * default; worked out with the far shadows at half resolution.
     */
    public final ToggleSetting ambientOcclusion;
    public final ChoiceSetting<WaterLook> waterLook;
    /**
     * Fade into the fog: far land fades into the fog and the sky at its far edge, as the near land
     * does at the render distance. On by default; off, it ends crisp against the sky, for players
     * who want it sharp to the end (the haze and mist still lie over it). Only the shaders read it.
     */
    public final ToggleSetting fogBlend;
    /**
     * Grass on all sides: a far grass block's sides take its top's look where the slope goes on in
     * grass, as LambdaBetterGrass draws the near land (FarMesher.slopeGoesOn). On by default while
     * LambdaBetterGrass is installed, off without it (1.3.1, {@link #grassSidesDefault}); a value the
     * player picked stays either way. It changes only which sprite existing faces show.
     */
    public final ToggleSetting grassSides;
    /**
     * In single player, far land from the world's own saved chunks: land played before shows far
     * off without being visited again (SavedLand). On by default: it only shows land the world
     * already has, read in the background.
     */
    public final ToggleSetting fromSaves;
    /**
     * Snow on far terrain: far land shows Almanac's snow as it lies now, by place under its regional
     * weather. Its own row since far-snow-115 (it was under Visual snow, off by default, so far land
     * kept the snow it was seen with unless both were on); the saved name is the old row's, so a
     * value saved before carries over.
     */
    public final ToggleSetting farSnow;
    /** Seed generation: land not visited yet, predicted from the world's seed (off by default). */
    public final ToggleSetting seedGeneration;
    /**
     * On a world's first fill from the seed, far land stays hidden (the game's own fog at the render
     * distance) until its first set of levels is built, so the coarsest level never shows up close.
     */
    public final ToggleSetting waitForDetail;
    public final ChoiceSetting<FirstFill> firstFill;
    /**
     * Once the fill is done, seed generation keeps going in the background in passes, each refining
     * predicted land a Detail step further than the last, as the owner asked (litelights-idea.md,
     * part 3): off by default, as it raises far land's video memory and drawing cost pass by pass.
     */
    public final ToggleSetting refining;
    /** With Keep refining: the game's own features (trees, ice spikes, boulders, plants) on the land drawn at full detail, before the passes. */
    public final ToggleSetting refineFeatures;
    public final ChoiceSetting<RefinePasses> refinePasses;
    public final ChoiceSetting<RefineImpact> refineImpact;
    public final ChoiceSetting<RefinePause> refinePause;
    /**
     * Progress on screen: while far terrain works, a display of how far along it is (FarProgress),
     * as a boss bar by default, in the top centre under any real boss bars. On by default, the
     * owner's choice (1.3.7). Beside Doing now, as it shows the same; it covers reading the saved
     * land and building meshes too, so it needs far terrain, not seed generation.
     */
    public final ToggleSetting progress;
    public final ChoiceSetting<WorkProgress.Style> progressStyle;
    public final ChoiceSetting<WorkProgress.Position> progressPosition;

    /** Declares the rows through these settings: the module's own, or core's in its tests. */
    public FarLandSettings(ModuleSettings rows) {
        this(rows, FabricLoader.getInstance()::isModLoaded);
    }

    /** As above, asking {@code modLoaded} which mods are installed. */
    public FarLandSettings(ModuleSettings rows, Predicate<String> modLoaded) {
        enabled = rows.row("far_terrain.enabled").at(ModuleSettings.FAR_TERRAIN_PAGE, SECTION).cost(RowCost.MEDIUM)
            .feature(FEATURE).tag(EXPERIMENTAL).toggle(true);
        distance = rows.row("far_terrain.distance").at(ModuleSettings.FAR_TERRAIN_PAGE, SECTION).cost(RowCost.MEDIUM)
            .feature(FEATURE).needs(enabled).choice(Distance.class, Distance.KM_4);
        detail = rows.row("far_terrain.detail").at(ModuleSettings.FAR_TERRAIN_PAGE, SECTION).cost(RowCost.MEDIUM)
            .feature(FEATURE).needs(enabled).choice(Detail.class, Detail.MEDIUM);
        videoMemory = rows.row("far_terrain.video_memory").at(ModuleSettings.FAR_TERRAIN_PAGE, SECTION)
            .feature(FEATURE).needs(enabled).choice(VideoMemory.class, VideoMemory.AUTO);
        threads = rows.row("far_terrain.threads").at(ModuleSettings.FAR_TERRAIN_PAGE, SECTION)
            .feature(FEATURE).needs(enabled).choice(Threads.class, Threads.AUTO);
        lights = rows.row("far_terrain.lights").at(ModuleSettings.FAR_TERRAIN_PAGE, SECTION).cost(RowCost.LOW)
            .feature(FEATURE).needs(enabled).toggle(true);
        ambientOcclusion = rows.row("far_terrain.ambient_occlusion").at(ModuleSettings.FAR_TERRAIN_PAGE, SECTION).cost(RowCost.LOW)
            .feature(FEATURE).needs(enabled).toggle(true);
        waterLook = rows.row("far_terrain.water_look").at(ModuleSettings.FAR_TERRAIN_PAGE, SECTION).cost(RowCost.MEDIUM)
            .feature(FEATURE).needs(enabled).choice(WaterLook.class, WaterLook.FULL);
        fogBlend = rows.row("far_terrain.fog_blend").at(ModuleSettings.FAR_TERRAIN_PAGE, SECTION)
            .feature(FEATURE).needs(enabled).toggle(true);
        grassSides = rows.row("far_terrain.grass_sides").at(ModuleSettings.FAR_TERRAIN_PAGE, SECTION)
            .feature(FEATURE).needs(enabled).defaultFollowsInstalledMods().toggle(grassSidesDefault(modLoaded));
        fromSaves = rows.row("far_terrain.from_saves").at(ModuleSettings.FAR_TERRAIN_PAGE, SECTION).cost(RowCost.LOW)
            .feature(FEATURE).needs(enabled).toggle(true);
        farSnow = rows.row("weather.visual_snow.far").at(ModuleSettings.FAR_TERRAIN_PAGE, SECTION).cost(RowCost.LOW)
            .feature(FEATURE).needs(enabled).toggle(true);
        // Its own section under the switch, so its status and buttons sit with it. Off by default:
        // it keeps processor threads busy while land fills in.
        seedGeneration = rows.row("far_terrain.seed_generation").at(ModuleSettings.FAR_TERRAIN_PAGE, SEED_SECTION).cost(RowCost.HIGH)
            .feature(FEATURE).needs(enabled).tag(EXPERIMENTAL).toggle(false);
        // On by default: it only changes the first minute or two of a world's first fill, and it
        // keeps the coarse stand-ins out of sight then (user, 2026-11-25).
        waitForDetail = rows.row("far_terrain.seed_wait_for_detail").at(ModuleSettings.FAR_TERRAIN_PAGE, SEED_SECTION)
            .feature(FEATURE).needs(seedGeneration).toggle(true);
        // 64k by default, the owner's choice (litelights-idea.md, notes from play 2026-12-04).
        firstFill = rows.row("far_terrain.seed_first_fill").at(ModuleSettings.FAR_TERRAIN_PAGE, SEED_SECTION).cost(RowCost.MEDIUM)
            .feature(FEATURE).needs(seedGeneration).choice(FirstFill.class, FirstFill.BLOCKS_64K);
        refining = rows.row("far_terrain.seed_refining").at(ModuleSettings.FAR_TERRAIN_PAGE, SEED_SECTION).cost(RowCost.MEDIUM)
            .feature(FEATURE).needs(seedGeneration).tag(EXPERIMENTAL).toggle(false);
        refineFeatures = rows.row("far_terrain.seed_refine_features").at(ModuleSettings.FAR_TERRAIN_PAGE, SEED_SECTION).cost(RowCost.MEDIUM)
            .feature(FEATURE).needs(refining).toggle(true);
        refinePasses = rows.row("far_terrain.seed_refine_passes").at(ModuleSettings.FAR_TERRAIN_PAGE, SEED_SECTION).cost(RowCost.MEDIUM)
            .feature(FEATURE).needs(refining).choice(RefinePasses.class, RefinePasses.TWO);
        refinePasses.labels(choice -> refinedDistanceLabel(detail.get(), choice));
        refineImpact = rows.row("far_terrain.seed_refine_impact").at(ModuleSettings.FAR_TERRAIN_PAGE, SEED_SECTION)
            .feature(FEATURE).needs(refining).choice(RefineImpact.class, RefineImpact.LOW);
        refinePause = rows.row("far_terrain.seed_refine_pause").at(ModuleSettings.FAR_TERRAIN_PAGE, SEED_SECTION)
            .feature(FEATURE).needs(refining).choice(RefinePause.class, RefinePause.FPS_30);
        progress = rows.row("far_terrain.progress").at(ModuleSettings.FAR_TERRAIN_PAGE, SEED_SECTION)
            .feature(FEATURE).needs(enabled).toggle(true);
        progressStyle = rows.row("far_terrain.progress_style").at(ModuleSettings.FAR_TERRAIN_PAGE, SEED_SECTION)
            .feature(FEATURE).needs(progress).choice(WorkProgress.Style.class, WorkProgress.Style.BOSS_BAR);
        progressPosition = rows.row("far_terrain.progress_position").at(ModuleSettings.FAR_TERRAIN_PAGE, SEED_SECTION)
            .feature(FEATURE).needs(progress).choice(WorkProgress.Position.class, WorkProgress.Position.AUTO);
    }

    /** Grass on all sides' default: on beside LambdaBetterGrass, whose near grass it matches, off without it. */
    static boolean grassSidesDefault(Predicate<String> modLoaded) {
        return modLoaded.test(LAMBDA_BETTER_GRASS);
    }

    /**
     * A Refining distance choice as the distance full detail reaches with it at this Detail, marked
     * as the most once it reaches {@link #MAX_REFINED_LEVEL_DISTANCE}: "1 km", "4 km (most)".
     */
    static Component refinedDistanceLabel(Detail detail, RefinePasses choice) {
        int blocks = (int) PredictedLand.refinedDistance(detail.levelDistance, choice.passes);
        Component distance = blocks < 1024
            ? Component.translatable(REFINE_DISTANCE_KEY + "blocks", blocks)
            : Component.translatable(REFINE_DISTANCE_KEY + "km", blocks / 1024);
        return blocks >= MAX_REFINED_LEVEL_DISTANCE ? Component.translatable(REFINE_DISTANCE_KEY + "most", distance) : distance;
    }

    /**
     * The note under the refining rows when Streams Reflowing is installed, or null without it.
     * Features changes nothing then; the note only says why the stand-in trees stay.
     */
    static @Nullable Component refineFeaturesNote(Predicate<String> modLoaded) {
        return modLoaded.test(STREAMS_REFLOWING)
            ? Component.translatable("litelights.option.far_terrain.seed_refine_features.streams_reflowing")
            : null;
    }

    static FarLandSettings declare() {
        return new FarLandSettings(LiteLightsApi.rows());
    }

    /** For QA: a video memory budget in place of the setting's, 0 for none (FarLand.videoMemoryForQa). */
    static volatile long budgetForQa;

    /** The video memory the quads may take, in bytes: Auto is 64 MiB per kilometre, at least 256 MiB. */
    long videoMemoryBytes() {
        if (budgetForQa > 0) {
            return budgetForQa;
        }
        int megabytes = videoMemory.get().megabytes;
        if (megabytes == 0) {
            megabytes = Math.max(256, distance.get().blocks / 1024 * 64);
        }
        return (long) megabytes << 20;
    }

    /** Mesh and prediction workers for this machine. */
    int meshThreads() {
        return meshThreads(threads.get(), Runtime.getRuntime().availableProcessors());
    }

    /**
     * Auto is half the processor's threads less two, one to eight (a quarter, one to four, up to
     * 1.1.4): six of sixteen, two of eight, one of four. A count is never more than the processor
     * has (DECISIONS, seedgen-speed-115).
     */
    static int meshThreads(Threads choice, int processors) {
        return switch (choice) {
            case AUTO -> Math.clamp(processors / 2 - 2, 1, 8);
            case ALL_BUT_TWO -> Math.max(1, processors - 2);
            default -> Math.clamp(choice.count, 1, Math.max(1, processors));
        };
    }
}
