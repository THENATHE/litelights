package com.thenathe.litelights.config;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Every built-in option, with the defaults from the plan (section 5). Each field is registered
 * with the shared config when this class loads.
 *
 * <p>Read values with {@code get()}, or {@code on()} / {@code value()} for primitives. Every
 * feature is ready from the start; owners report problems
 * and other mods taking over on {@code Feature.of(id)}. The feature ids are listed in
 * docs/SETTINGS-API.md.
 */
public final class LiteLightsOptions {
    private LiteLightsOptions() {
    }

    // Choices

    public enum AntiAliasing { OFF, FXAA, TAA }

    /**
     * How the world is brought from its render size up to the window's (render.feature.upscale): not
     * at all (the world is drawn at the window's size), a plain bilinear stretch, AMD's FSR 1 (EASU
     * and RCAS), or FSR 3's temporal upscaler, which also does the anti-aliasing.
     */
    public enum Upscaling { OFF, BILINEAR, FSR1, FSR3 }

    public enum SkyPalette { VANILLA_COLOURS, COMPUTED }

    /**
     * Layered (render.feature.clouds.LayeredClouds): Fancy's boxes in several levels, with tall clouds reaching
     * through them, following the weather. The Dynamic clouds went with 26.4 (1.3.0); a saved Dynamic is read as
     * Layered (ConfigMigrations, schema 6).
     */
    public enum Clouds { OFF, FLAT, FANCY, LAYERED }

    public enum FogLook { VANILLA, HAZE, OFF }

    public enum GradeSchedule { OFF, ALL_DAY, BY_TIME_OF_DAY }

    /** Relit: the sun also relights the world. Shadows only: vanilla's light with shadows added. */
    public enum LightModel { RELIT, SHADOWS_ONLY }

    /** Sun shadow map sizes, from 1024 to 8192 texels a side, or a size the player types (Custom). */
    public enum ShadowDetail { FASTEST, FAST, SHARP, SHARPEST, ULTRA, CUSTOM }

    /** When the sun map follows the light: once the sun has turned by an angle, or after a time. */
    public enum ShadowRedraw { SUN_MOVEMENT, TIMED }

    /** How far a surface's shadow lookup steps off the surface: 0.5, 1, 1.5 or 2 shadow map texels. */
    public enum ShadowOffset { CONTACT, DETAILED, BALANCED, CLEAN }

    public enum FarShadows { OFF, SCREEN_SPACE, ADVANCED }

    /** How finely sunbeams are drawn: quarter, half or full resolution, and full with twice the slices. */
    public enum SunbeamQuality { LOW, MEDIUM, HIGH, ULTRA }

    /** Natural is shown as Natural; Enhanced keeps the water texture's pixel look with Natural's shading. */
    public enum WaterPalette { VANILLA_COLOURS, ENHANCED, NATURAL }

    public enum JumpSplash { OFF, BASIC, ADVANCED }

    /** Whether foam on flowing water stays where it forms (Stationary) or travels downstream with the current (Drifting). */
    public enum FoamMotion { STATIONARY, DRIFTING }

    /** The water the ocean waves run up the beach: clear water, foam up and back, or foam up and clear water back. */
    public enum ShoreFilm { WATER, FOAM, FOAM_IN_WATER_OUT }

    /** How water's sparkles move: Still only with the viewpoint, Gentle and Lively also with the waves. */
    public enum WaterSparkle { STILL, GENTLE, LIVELY }

    /** How ore and crystal sparkles move: Still only with the viewpoint, Gentle by themselves on the clock. */
    public enum OreSparkle { STILL, GENTLE }

    public enum MirrorDetail { COARSE, BALANCED, FINE }

    public enum ParticleDensity { FULL, SPARSE, OFF }

    public enum SnowSandSprites { VANILLA, DETAILED }

    /** How many dust specks float in the air: none, a tenth, a quarter, a half, as many as before 1.2.4, or twice that. */
    public enum DustAmount { OFF, SPOTLESS, CLEAN, TIDY, DUSTY, FILTHY }

    /** Shown as Vanilla, Vanilla+ (vanilla's rain and snow with a LiteLights layer) and Enhanced (LiteLights' own). */
    public enum PrecipitationLook { VANILLA, VANILLA_PLUS, LITELIGHTS }

    public enum WeatherDensity { LIGHT, MEDIUM, HEAVY, DENSE }

    /** Shown as 3D puffs, Mist field and Classic billboards: how mist, dust clouds and haze puffs are drawn. */
    public enum MistStyle { PUFFS, FIELD, BILLBOARDS }

    /** Where the mist banks' wisps are worked out: for every pixel, or at the terrain's vertices and blended across each face. */
    public enum MistWisps { PER_PIXEL, PER_VERTEX }

    /** Snowy leaves near and far: none, only the top of the leaf block, or the whole block white. */
    public enum SnowyLeavesLook { OFF, TOPS, WHOLE }

    /** The six storm types, each with its own fog and cloud particle rows. Haboob is a sandstorm with thunder. */
    public enum StormType { RAIN, THUNDERSTORM, SNOW, BLIZZARD, SANDSTORM, HABOOB }

    /** How thick a storm's fog gets. Normal is the fog as it was before these rows existed. */
    public enum StormFog { LIGHT, NORMAL, DENSE, VERY_DENSE }

    /** Whether a storm brings its large cloud particles (mist puffs, dust clouds), as thick as the Weather density says. */
    public enum StormClouds { OFF, FOLLOW_DENSITY }

    /** The pixel grid weather on glass is drawn on: 16 (vanilla's) or 32 to a block. */
    public enum GlassDetail { TEXELS_16, TEXELS_32 }

    /** How far around you particles reach: Near is the classic distance. */
    public enum SpawnDistance { NEAR, MEDIUM, FAR, VERY_FAR }

    /** Beyond Near: the same count spread wider, or Near's density over the whole area. */
    public enum DistanceFill { SPREAD, FILL }

    /** The glow colour of enchantment outlines; one fixed colour, not one per item. */
    public enum GlowColour { ENCHANT, BLUE, CYAN, GREEN, GOLD, RED, WHITE }

    /** The sets of grade sliders: one for the whole day, or one per time of day. */
    public enum GradeTime { ALL_DAY, DAWN, MIDDAY, DUSK, NIGHT }

    /** The cloud choice with a reach and shadows of its own: Layered. */
    private static boolean reachesFar(Clouds clouds) {
        return clouds == Clouds.LAYERED;
    }

    // General

    // The master switch stays on General; each effect's own lock is on that effect's page (below).
    public static final BoolOption PIXEL_LOCK = BoolOption.builder("general.pixel_lock", true)
            .at(Pages.GENERAL, "image").feature("pixel_lock").register();

    public static final EnumOption<AntiAliasing> ANTI_ALIASING = EnumOption.builder("general.anti_aliasing", AntiAliasing.class, AntiAliasing.OFF)
            .at(Pages.GENERAL, "image").feature("fxaa")
            .choiceCost(AntiAliasing.FXAA, Cost.LOW).choiceCost(AntiAliasing.TAA, Cost.MEDIUM)
            .choiceFeature(AntiAliasing.TAA, "taa")
            .register();

    // Upscaling: the world drawn smaller than the window and brought up to its size (docs/FSR-DESIGN.md).
    public static final EnumOption<Upscaling> UPSCALING = EnumOption.builder("general.upscaling", Upscaling.class, Upscaling.OFF)
            .at(Pages.GENERAL, "upscaling").feature("upscaling")
            .choiceTag(Upscaling.BILINEAR, "litelights.tag.experimental")
            .choiceTag(Upscaling.FSR1, "litelights.tag.experimental")
            .choiceTag(Upscaling.FSR3, "litelights.tag.experimental")
            .register();
    /** Percent of the window's size per side; AMD's named points are labelled (render.feature.upscale.RenderScale). */
    public static final IntOption RENDER_SCALE = IntOption.builder("general.render_scale", 67, 50, 100, 1)
            .at(Pages.GENERAL, "upscaling").feature("upscaling").format(ValueFormat.RENDER_SCALE)
            .lockedTag("litelights.tag.upscaling_off")
            .enabledWhen(values -> values.get(LiteLightsOptions.UPSCALING) != Upscaling.OFF).register();
    /** RCAS's sharpening after the upscale; 0 skips the pass (render.feature.upscale.FsrConstants). */
    public static final FloatOption UPSCALE_SHARPNESS = FloatOption.builder("general.upscale_sharpness", 0.5F, 0.0F, 1.0F, 0.05F)
            .at(Pages.GENERAL, "upscaling").feature("upscaling")
            .lockedTag("litelights.tag.fsr_only")
            .enabledWhen(values -> values.get(LiteLightsOptions.UPSCALING) == Upscaling.FSR1
                || values.get(LiteLightsOptions.UPSCALING) == Upscaling.FSR3).register();

    public static final BoolOption MODDED_BIOME_FOG = BoolOption.builder("general.modded_biome_fog", true)
            .at(Pages.GENERAL, "world_colours").register();
    public static final BoolOption NATURAL_FOLIAGE = BoolOption.builder("general.natural_foliage", true)
            .at(Pages.GENERAL, "world_colours").register();

    // Speed-ups to vanilla work that give exactly what vanilla would (com.thenathe.litelights.speedups).
    public static final BoolOption AMBIENT_PARTICLE_CACHE = BoolOption.builder("general.speed_ups.ambient_particle_cache", true)
            .at(Pages.GENERAL, "speed_ups").register();
    public static final BoolOption STILL_SOUND_LISTENER = BoolOption.builder("general.speed_ups.still_sound_listener", true)
            .at(Pages.GENERAL, "speed_ups").register();
    public static final BoolOption RENDERER_LOOKUP = BoolOption.builder("general.speed_ups.renderer_lookup", true)
            .at(Pages.GENERAL, "speed_ups").register();

    // Read by each resource reload, not per frame (render.pipeline.ShaderLoopCaps).
    public static final BoolOption SHADER_LOOP_CAPS = BoolOption.builder("general.shader_loop_caps", true)
            .at(Pages.GENERAL, "compatibility").tag("litelights.option.general.shader_loop_caps.tag").register();

    // Mac troubleshooting: parts of the terrain and block-model shaders, compiled in or out by each
    // resource reload (render.pipeline.TerrainParts). Every part is in by default. No longer needed
    // (user, 2026-11-19): the rows are hidden on both settings screens and nothing reads them, so a
    // switch left off in an old file can't keep a part out unseen. They stay registered so their
    // saved values are kept.
    public static final BoolOption VANILLA_TERRAIN_SHADING = BoolOption.builder("general.mac.vanilla_terrain_shading", false)
            .at(Pages.GENERAL, "compatibility/mac").shownWhen(() -> false).register();
    public static final BoolOption TERRAIN_WATER = terrainPart("water");
    public static final BoolOption TERRAIN_CAUSTICS = terrainPart("caustics");
    public static final BoolOption TERRAIN_GLASS = terrainPart("glass");
    public static final BoolOption TERRAIN_SHADOWS = terrainPart("shadows");
    public static final BoolOption TERRAIN_LIGHT = terrainPart("light");
    public static final BoolOption TERRAIN_FOG = terrainPart("fog");
    public static final BoolOption TERRAIN_SWAY = terrainPart("sway");

    // Sky

    public static final EnumOption<SkyPalette> SKY_PALETTE = EnumOption.builder("sky.palette", SkyPalette.class, SkyPalette.COMPUTED)
            .at(Pages.SKY, "sky").cost(Cost.LOW).feature("sky").register();
    public static final BoolOption FALLING_STARS = BoolOption.builder("sky.falling_stars", true)
            .at(Pages.SKY, "sky").register();
    // Layered by default since 1.3.1, the owner's choice (defaults131); Fancy before.
    public static final EnumOption<Clouds> CLOUDS = EnumOption.builder("sky.clouds", Clouds.class, Clouds.LAYERED)
            .at(Pages.SKY, "clouds").feature("clouds").choiceCost(Clouds.OFF, Cost.FREE).choiceCost(Clouds.FLAT, Cost.LOW)
            .choiceFeature(Clouds.LAYERED, "layered_clouds").choiceTag(Clouds.LAYERED, "litelights.tag.experimental")
            .cost(Cost.MEDIUM).register();
    /** Flat and Fancy only: the Layered clouds have levels of their own. */
    public static final IntOption CLOUD_LAYERS = IntOption.builder("sky.cloud_layers", 2, 1, 2, 1)
            .at(Pages.SKY, "clouds").feature("clouds").cost(Cost.LOW).lockedTag("litelights.tag.flat_fancy_clouds_only")
            .enabledWhen(values -> values.get(LiteLightsOptions.CLOUDS) == Clouds.FLAT || values.get(LiteLightsOptions.CLOUDS) == Clouds.FANCY)
            .register();
    /** How far the Layered clouds reach, in blocks. Steps of 64 as before, so every saved reach is still a step. */
    public static final IntOption CLOUD_REACH = IntOption.builder("sky.cloud_reach", 8192, 384, 16384, 64)
            .at(Pages.SKY, "clouds").format(ValueFormat.BLOCKS).feature("layered_clouds").cost(Cost.LOW)
            .lockedTag("litelights.tag.layered_clouds_only")
            .enabledWhen(values -> reachesFar(values.get(LiteLightsOptions.CLOUDS))).register();
    /**
     * The Layered clouds' shadows on the land, near and far. Only the shadows they cast: their shading of themselves
     * doesn't depend on it.
     */
    public static final BoolOption CLOUD_SHADOWS = BoolOption.builder("sky.cloud_shadows", true)
            .at(Pages.SKY, "clouds").feature("layered_clouds").cost(Cost.LOW).credit()
            .lockedTag("litelights.tag.layered_clouds_only")
            .enabledWhen(values -> reachesFar(values.get(LiteLightsOptions.CLOUDS))).register();
    /**
     * How many of the Layered clouds' levels are drawn, from the low one up
     * (Layered Clouds' LayeredLevels); tall clouds reach up through as many.
     */
    public static final IntOption CLOUD_LEVELS = IntOption.builder("sky.cloud_levels", 4, 1, 4, 1)
            .at(Pages.SKY, "clouds").feature("layered_clouds").cost(Cost.LOW)
            .lockedTag("litelights.tag.layered_clouds_only")
            .enabledWhen(values -> values.get(LiteLightsOptions.CLOUDS) == Clouds.LAYERED).register();
    /**
     * How far out the Layered clouds keep their finest boxes before far chunks draw wider ones (Layered Clouds 1.4.0's
     * detail, LayeredChunks.select). 100% is the distance every earlier version used, so a settings file without it
     * draws as before.
     */
    public static final FloatOption CLOUD_DETAIL = layeredCloudsRow(
            FloatOption.builder("sky.cloud_detail", 1.0F, 0.5F, 3.0F, 0.25F).cost(Cost.LOW));
    /**
     * The Layered clouds' fair-weather settings (Layered Clouds' FairClouds, layered-density-123): how much of the sky
     * the ordinary clouds cover, shared between the levels or each level's own, how large the largest grow, how much
     * sizes vary, how much of the low level is tall clouds and (fair-125) how often the sky opens into clear patches.
     * Storms keep their own clouds. A settings file without them loads the defaults, which are
     * FairClouds.ONE_THREE_DEFAULTS' values; the rows are read with Layered Clouds 1.4.0's meaning (clouds-124: the
     * same sizes, drawn with rounded shapes), so a file saved at 1.2.2's defaults gets 1.3.0's larger largest clouds
     * without being rewritten, and 1.2.1's sizes still give 1.2.1's sky.
     */
    public static final FloatOption CLOUD_DENSITY = layeredCloudsRow(FloatOption.builder("sky.cloud_density", 1.0F, 0.1F, 2.0F, 0.05F));
    public static final BoolOption CLOUD_DENSITY_SHARED = BoolOption.builder("sky.cloud_density_shared", true)
            .at(Pages.SKY, "clouds").feature("layered_clouds").lockedTag("litelights.tag.layered_clouds_only")
            .enabledWhen(values -> values.get(LiteLightsOptions.CLOUDS) == Clouds.LAYERED).register();
    public static final FloatOption CLOUD_LARGEST = layeredCloudsRow(FloatOption.builder("sky.cloud_largest", 2.0F, 0.5F, 3.0F, 0.1F));
    public static final FloatOption CLOUD_SIZE_VARIATION = layeredCloudsRow(
            FloatOption.builder("sky.cloud_size_variation", 0.6F, 0.0F, 1.0F, 0.05F));
    public static final FloatOption CLOUD_TALL = layeredCloudsRow(FloatOption.builder("sky.cloud_tall", 0.5F, 0.0F, 0.8F, 0.05F));
    public static final FloatOption CLOUD_CLEAR_PATCHES = layeredCloudsRow(
            FloatOption.builder("sky.cloud_clear_patches", 0.3F, 0.0F, 1.0F, 0.05F));
    /**
     * How high the clouds float, as vanilla's 192 moved up or down: the dimension's own height shifts
     * by the difference. Hidden while Sodium Extra is installed, whose cloud height the Sky page's row
     * then sets instead (gui.CloudRows).
     */
    public static final IntOption CLOUD_HEIGHT = IntOption.builder("sky.cloud_height", 192, 64, 512, 4)
            .at(Pages.SKY, "clouds").format(ValueFormat.BLOCKS).lockedTag("litelights.tag.clouds_off")
            .enabledWhen(values -> values.get(LiteLightsOptions.CLOUDS) != Clouds.OFF)
            .shownWhen(() -> !com.thenathe.litelights.gui.CloudRows.sodiumExtraOwnsHeight()).register();

    // Fog

    public static final EnumOption<FogLook> FOG_LOOK = EnumOption.builder("fog.look", FogLook.class, FogLook.HAZE)
            .at(Pages.FOG, "fog").feature("atmospheric_fog").cost(Cost.LOW)
            .choiceCost(FogLook.VANILLA, Cost.FREE).choiceCost(FogLook.OFF, Cost.FREE).register();
    public static final FloatOption FOG_DENSITY = FloatOption.builder("fog.density", 1.0F, 0.0F, 2.0F, 0.05F)
            .at(Pages.FOG, "fog").feature("atmospheric_fog")
            .enabledWhen(values -> values.get(LiteLightsOptions.FOG_LOOK) == FogLook.HAZE).register();
    public static final BoolOption MIST_BANKS = BoolOption.builder("fog.mist_banks", true)
            .at(Pages.FOG, "mist").cost(Cost.MEDIUM).register();
    /**
     * Mist wisp detail (mist-wisps-121, the owner's choice to compare): the mist banks' drifting wisps
     * per pixel, as always, or per vertex on the terrain (include/skyfog/atmosphere.glsl). A uniform
     * bit, so it changes at once; a settings file without it loads Per pixel.
     */
    public static final EnumOption<MistWisps> MIST_WISPS = EnumOption.builder("fog.mist_wisps", MistWisps.class, MistWisps.PER_PIXEL)
            .at(Pages.FOG, "mist").feature("atmospheric_fog").cost(Cost.MEDIUM).choiceCost(MistWisps.PER_VERTEX, Cost.LOW)
            .lockedTag("litelights.tag.mist_banks_only")
            .enabledWhen(values -> values.get(LiteLightsOptions.FOG_LOOK) == FogLook.HAZE && values.get(LiteLightsOptions.MIST_BANKS))
            .register();

    // Lighting

    public static final BoolOption HALO = BoolOption.builder("lighting.halo", true)
            .at(Pages.LIGHTING, "bloom").cost(Cost.MEDIUM).feature("bloom").register();
    public static final FloatOption HALO_STRENGTH = FloatOption.builder("lighting.halo_strength", 1.0F, 0.0F, 2.0F, 0.05F)
            .at(Pages.LIGHTING, "bloom").feature("bloom").needs(HALO).register();
    public static final BoolOption GLOW_HEAT = BoolOption.builder("lighting.glow_heat", true)
            .at(Pages.LIGHTING, "light").cost(Cost.LOW).register();
    public static final BoolOption NIGHT_TONE = BoolOption.builder("lighting.night_tone", true)
            .at(Pages.LIGHTING, "light").register();
    public static final BoolOption HEAT_SHIMMER = BoolOption.builder("lighting.heat_shimmer", true)
            .at(Pages.LIGHTING, "light").cost(Cost.LOW).feature("heat_shimmer").register();
    public static final BoolOption SUNBEAMS = BoolOption.builder("lighting.sunbeams", true)
            .at(Pages.LIGHTING, "light_rays").cost(Cost.MEDIUM).feature("light_rays").register();
    public static final FloatOption SUNBEAM_STRENGTH = FloatOption.builder("lighting.sunbeam_strength", 2.0F, 0.0F, 4.0F, 0.1F)
            .at(Pages.LIGHTING, "light_rays").feature("light_rays").needs(SUNBEAMS).register();
    public static final BoolOption UNDERWATER_SUNBEAMS = BoolOption.builder("lighting.underwater_sunbeams", true)
            .at(Pages.LIGHTING, "light_rays").cost(Cost.MEDIUM).feature("underwater_rays").register();
    public static final FloatOption UNDERWATER_SUNBEAM_STRENGTH = FloatOption.builder("lighting.underwater_sunbeam_strength", 1.5F, 0.0F, 4.0F, 0.1F)
            .at(Pages.LIGHTING, "light_rays").feature("underwater_rays").needs(UNDERWATER_SUNBEAMS).register();
    public static final EnumOption<SunbeamQuality> SUNBEAM_QUALITY = EnumOption.builder("lighting.sunbeam_quality",
                    SunbeamQuality.class, SunbeamQuality.MEDIUM)
            .at(Pages.LIGHTING, "light_rays").feature("light_rays").cost(Cost.LOW)
            .choiceCost(SunbeamQuality.HIGH, Cost.MEDIUM).choiceCost(SunbeamQuality.ULTRA, Cost.HIGH)
            .enabledWhen(values -> values.on(LiteLightsOptions.SUNBEAMS) || values.on(LiteLightsOptions.UNDERWATER_SUNBEAMS)).register();
    /** A plain filter in place of the depth-aware one that blends sunbeams in (sunbeams-high-121); off keeps the look. */
    public static final BoolOption SUNBEAM_QUICK_EDGES = BoolOption.builder("lighting.sunbeam_quick_edges", false)
            .at(Pages.LIGHTING, "light_rays").feature("light_rays")
            .enabledWhen(values -> values.on(LiteLightsOptions.SUNBEAMS) || values.on(LiteLightsOptions.UNDERWATER_SUNBEAMS)).register();
    /** One shadow-map texel per sunbeam sample instead of four (sunbeams-high-121); off keeps the look. */
    public static final BoolOption SUNBEAM_QUICK_SHADOWS = BoolOption.builder("lighting.sunbeam_quick_shadows", false)
            .at(Pages.LIGHTING, "light_rays").feature("light_rays")
            .enabledWhen(values -> values.on(LiteLightsOptions.SUNBEAMS) || values.on(LiteLightsOptions.UNDERWATER_SUNBEAMS)).register();
    public static final BoolOption GLINT_WATER = BoolOption.builder("lighting.glint_water", true)
            .at(Pages.LIGHTING, "glint").cost(Cost.LOW).feature("glint").register();
    public static final EnumOption<WaterSparkle> WATER_SPARKLE = EnumOption.builder("lighting.water_sparkle",
                    WaterSparkle.class, WaterSparkle.GENTLE)
            .at(Pages.LIGHTING, "glint").feature("glint").needs(GLINT_WATER).register();
    // The glint sliders (0.9.7, followb097) replace Glint softness: 50% is each one's default, and
    // GlintScale says what the rest of the range means. Glint under water follows the water's.
    public static final FloatOption GLINT_WATER_SOFTNESS = glintSlider("lighting.glint_water_softness", LiteLightsOptions::waterGlint);
    public static final FloatOption GLINT_WATER_INTENSITY = glintSlider("lighting.glint_water_intensity", LiteLightsOptions::waterGlint);
    public static final BoolOption GLINT_ICE_SNOW = BoolOption.builder("lighting.glint_ice_snow", true)
            .at(Pages.LIGHTING, "glint").cost(Cost.LOW).feature("glint").register();
    public static final BoolOption GLINT_METAL_GLASS = BoolOption.builder("lighting.glint_metal_glass", true)
            .at(Pages.LIGHTING, "glint").cost(Cost.LOW).feature("glint").register();
    public static final BoolOption GLINT_SAND_STONE = BoolOption.builder("lighting.glint_sand_stone", false)
            .at(Pages.LIGHTING, "glint").cost(Cost.LOW).feature("glint").register();
    // Ores and crystals had their glimmer under sand and stone until 0.9.9 (shimmer099).
    public static final BoolOption GLINT_ORES = BoolOption.builder("lighting.glint_ores", true)
            .at(Pages.LIGHTING, "glint").cost(Cost.LOW).feature("glint").register();
    // Still is 0.9.9's look, slowed down; Gentle (oreglint) doesn't change as you move.
    public static final EnumOption<OreSparkle> ORE_SPARKLE = EnumOption.builder("lighting.ore_sparkle",
                    OreSparkle.class, OreSparkle.GENTLE)
            .at(Pages.LIGHTING, "glint").feature("glint").needs(GLINT_ORES).register();
    public static final FloatOption GLINT_GROUND_SOFTNESS = glintSlider("lighting.glint_ground_softness", LiteLightsOptions::groundGlint);
    public static final FloatOption GLINT_GROUND_INTENSITY = glintSlider("lighting.glint_ground_intensity", LiteLightsOptions::groundGlint);
    public static final BoolOption SUBMERGED_GLINT = BoolOption.builder("lighting.submerged_glint", true)
            .at(Pages.LIGHTING, "glint").cost(Cost.LOW).feature("glint").register();

    // Colour grading

    public static final EnumOption<GradeSchedule> GRADE_SCHEDULE = EnumOption.builder("colour_grade.schedule", GradeSchedule.class, GradeSchedule.BY_TIME_OF_DAY)
            .at(Pages.COLOUR_GRADING, "grading").feature("colour_grading").register();

    /** Which time of day the sliders edit. Screen state, not saved; the screen changes it. */
    private static volatile GradeTime editedGradeTime = GradeTime.DAWN;

    private static final Map<GradeTime, ColourGrade> GRADES = registerGrades();

    // Shadows

    public static final BoolOption WORLD_SHADOWS = BoolOption.builder("shadows.world_shadows", true)
            .at(Pages.SHADOWS, "shadows").cost(Cost.HIGH).feature("shadows").register();
    public static final EnumOption<LightModel> LIGHT_MODEL = EnumOption.builder("shadows.light_model", LightModel.class, LightModel.RELIT)
            .at(Pages.SHADOWS, "shadows").feature("shadows").needs(WORLD_SHADOWS).choiceCost(LightModel.RELIT, Cost.MEDIUM)
            .cost(Cost.LOW).register();
    public static final FloatOption SHADOW_DARKNESS = FloatOption.builder("shadows.darkness", 1.0F, 0.0F, 1.0F, 0.05F)
            .at(Pages.SHADOWS, "shadows").feature("shadows").needs(WORLD_SHADOWS).register();
    public static final FloatOption SUN_BRIGHTNESS = FloatOption.builder("shadows.sun_brightness", 0.0F, 0.0F, 1.0F, 0.05F)
            .at(Pages.SHADOWS, "shadows").feature("shadows").needs(WORLD_SHADOWS).register();
    public static final FloatOption SUNLIGHT_COLOUR = FloatOption.builder("shadows.sunlight_colour", 1.0F, 0.0F, 2.0F, 0.05F)
            .at(Pages.SHADOWS, "shadows").feature("shadows").needs(WORLD_SHADOWS).register();
    public static final IntOption SHADOW_REACH = IntOption.builder("shadows.reach", 192, 64, 512, 16)
            .at(Pages.SHADOWS, "quality").feature("shadows").needs(WORLD_SHADOWS).cost(Cost.HIGH).format(ValueFormat.BLOCKS).register();
    public static final EnumOption<ShadowDetail> SHADOW_DETAIL = EnumOption.builder("shadows.detail",
                    ShadowDetail.class, ShadowDetail.SHARPEST)
            .at(Pages.SHADOWS, "quality").feature("shadows").needs(WORLD_SHADOWS).cost(Cost.MEDIUM)
            .choiceCost(ShadowDetail.FASTEST, Cost.LOW).choiceCost(ShadowDetail.SHARPEST, Cost.HIGH)
            .choiceCost(ShadowDetail.ULTRA, Cost.HIGH).choiceCost(ShadowDetail.CUSTOM, Cost.HIGH)
            .choiceTag(ShadowDetail.CUSTOM, "litelights.tag.experimental").register();
    /**
     * The sun map's size for Detail: Custom, typed in and rounded to a multiple of 512. Its own key,
     * so choosing another detail and coming back keeps it.
     */
    public static final IntOption SHADOW_CUSTOM_SIZE = IntOption.builder("shadows.custom_size", 6144,
                    ShadowMapSizes.SMALLEST, ShadowMapSizes.LARGEST, ShadowMapSizes.STEP)
            .at(Pages.SHADOWS, "quality").feature("shadows").needs(WORLD_SHADOWS).cost(Cost.HIGH)
            .lockedTag("litelights.tag.custom_detail_only")
            .enabledWhen(values -> values.get(LiteLightsOptions.SHADOW_DETAIL) == ShadowDetail.CUSTOM)
            .typed(ShadowMapSizes::round).detail(ShadowSizeText::detail).register();
    public static final EnumOption<ShadowOffset> SHADOW_OFFSET = EnumOption.builder("shadows.offset",
                    ShadowOffset.class, ShadowOffset.BALANCED)
            .at(Pages.SHADOWS, "quality").feature("shadows").needs(WORLD_SHADOWS).cost(Cost.FREE)
            .tag("litelights.tag.experimental").register();
    public static final BoolOption SHADOW_GLIDE = BoolOption.builder("shadows.glide", true)
            .at(Pages.SHADOWS, "quality").feature("shadows").needs(WORLD_SHADOWS).cost(Cost.LOW).register();
    /** What redraws the sun map as the light moves; leaving the covered area and caster changes always do. */
    public static final EnumOption<ShadowRedraw> SHADOW_REDRAW = EnumOption.builder("shadows.redraw", ShadowRedraw.class,
                    ShadowRedraw.SUN_MOVEMENT)
            .at(Pages.SHADOWS, "quality").feature("shadows").needs(WORLD_SHADOWS).cost(Cost.LOW).register();
    public static final FloatOption SHADOW_REDRAW_ANGLE = FloatOption.builder("shadows.redraw_angle", 0.5F, 0.05F, 5.0F, 0.05F)
            .at(Pages.SHADOWS, "quality").feature("shadows").needs(WORLD_SHADOWS).cost(Cost.LOW).format(ValueFormat.ANGLE)
            .lockedTag("litelights.tag.sun_movement_only")
            .enabledWhen(values -> values.get(LiteLightsOptions.SHADOW_REDRAW) == ShadowRedraw.SUN_MOVEMENT).register();
    public static final FloatOption SHADOW_REDRAW_SECONDS = FloatOption.builder("shadows.redraw_seconds", 2.0F, 0.1F, 20.0F, 0.1F)
            .at(Pages.SHADOWS, "quality").feature("shadows").needs(WORLD_SHADOWS).cost(Cost.LOW).format(ValueFormat.SECONDS)
            .lockedTag("litelights.tag.timed_redraw_only")
            .enabledWhen(values -> values.get(LiteLightsOptions.SHADOW_REDRAW) == ShadowRedraw.TIMED).register();
    public static final BoolOption ENTITY_SHADOWS = BoolOption.builder("shadows.entities", true)
            .at(Pages.SHADOWS, "more").feature("mob_shadows").needs(WORLD_SHADOWS).cost(Cost.MEDIUM).register();
    public static final BoolOption SHADOWS_IN_WATER = BoolOption.builder("shadows.in_water", true)
            .at(Pages.SHADOWS, "more").feature("underwater_shadows").needs(WORLD_SHADOWS).cost(Cost.LOW).register();
    public static final EnumOption<FarShadows> FAR_SHADOWS = EnumOption.builder("shadows.far", FarShadows.class, FarShadows.ADVANCED)
            .at(Pages.SHADOWS, "far_terrain").feature("far_shadows").needs(WORLD_SHADOWS).cost(Cost.LOW)
            .choiceCost(FarShadows.OFF, Cost.FREE).choiceCost(FarShadows.ADVANCED, Cost.HIGH).register();

    // Water

    public static final EnumOption<WaterPalette> WATER_PALETTE = EnumOption.builder("water.palette", WaterPalette.class, WaterPalette.ENHANCED)
            .at(Pages.WATER, "colour").register();
    public static final BoolOption BIOME_DEPTH_COLOUR = BoolOption.builder("water.biome_depth_colour", true)
            .at(Pages.WATER, "colour").cost(Cost.LOW).register();
    public static final BoolOption WATER_MIRRORS = BoolOption.builder("water.mirrors", true)
            .at(Pages.WATER, "reflections").cost(Cost.HIGH).feature("reflections").register();
    public static final BoolOption ICE_MIRRORS = BoolOption.builder("water.ice_mirrors", true)
            .at(Pages.WATER, "reflections").cost(Cost.MEDIUM).feature("reflections").register();
    public static final EnumOption<MirrorDetail> MIRROR_DETAIL = EnumOption.builder("water.mirror_detail",
                    MirrorDetail.class, MirrorDetail.BALANCED)
            .at(Pages.WATER, "reflections").feature("reflections").cost(Cost.MEDIUM)
            .choiceCost(MirrorDetail.COARSE, Cost.LOW).choiceCost(MirrorDetail.FINE, Cost.HIGH)
            .enabledWhen(LiteLightsOptions::anyMirrors).register();
    public static final FloatOption MIRROR_STRENGTH = FloatOption.builder("water.mirror_strength", 1.0F, 0.0F, 1.0F, 0.05F)
            .at(Pages.WATER, "reflections").feature("reflections").enabledWhen(LiteLightsOptions::anyMirrors).register();
    public static final BoolOption EDGE_FOAM = BoolOption.builder("water.edge_foam", true)
            .at(Pages.WATER, "surface").cost(Cost.LOW).register();
    public static final BoolOption EDGE_FOAM_BLOCKS_ONLY = BoolOption.builder("water.edge_foam_blocks_only", true)
            .at(Pages.WATER, "surface").needs(EDGE_FOAM).register();
    // Bodies of water with no more water columns than this get no foam, edge or landing (water135):
    // at the default 1 a lone block of water has none.
    public static final IntOption FOAM_MIN_BLOCKS = IntOption.builder("water.foam_min_blocks", 1, 0, 16, 1)
            .at(Pages.WATER, "surface").format(ValueFormat.BLOCKS).enabledWhen(LiteLightsOptions::anyFoam).register();
    public static final EnumOption<FoamMotion> FOAM_MOTION = EnumOption.builder("water.foam_motion", FoamMotion.class, FoamMotion.DRIFTING)
            .at(Pages.WATER, "surface").cost(Cost.FREE).choiceCost(FoamMotion.DRIFTING, Cost.LOW)
            .enabledWhen(LiteLightsOptions::anyFoam).register();
    public static final BoolOption OCEAN_WAVES = BoolOption.builder("water.ocean_waves", true)
            .at(Pages.WATER, "surface").cost(Cost.LOW).register();
    // How far the swash runs up the beach in fair weather, and how thick the surf's foam lines are.
    // At 1 each draws the waves exactly as before the rows existed (0.9.7, waves097). The run-up is 2
    // by default since 1.3.1 (the owner's choice, defaults131).
    public static final FloatOption SHORE_RUN_UP = FloatOption.builder("water.shore_run_up", 2.0F, 1.0F, 2.0F, 0.25F)
            .at(Pages.WATER, "surface").needs(OCEAN_WAVES).format(ValueFormat.BLOCKS).register();
    // What the run-up looks like (swash099); Water is the clear sheet it always was. Foam in, water out
    // by default since 1.3.1 (defaults131).
    public static final EnumOption<ShoreFilm> SHORE_FILM = EnumOption.builder("water.shore_film", ShoreFilm.class, ShoreFilm.FOAM_IN_WATER_OUT)
            .at(Pages.WATER, "surface").needs(OCEAN_WAVES).register();
    public static final FloatOption WAVE_FOAM = FloatOption.builder("water.wave_foam", 1.0F, 0.25F, 2.0F, 0.05F)
            .at(Pages.WATER, "surface").needs(OCEAN_WAVES).format(ValueFormat.PERCENT).register();
    public static final BoolOption CAUSTICS = BoolOption.builder("water.caustics", true)
            .at(Pages.WATER, "surface").cost(Cost.LOW).register();
    public static final BoolOption FLOATING_LEAVES = BoolOption.builder("water.floating_leaves", true)
            .at(Pages.WATER, "surface").cost(Cost.LOW).register();
    public static final BoolOption LAVA_CRUST = BoolOption.builder("water.lava_crust", true)
            .at(Pages.WATER, "surface").cost(Cost.LOW).register();
    public static final BoolOption UNDERWATER_BLUR = BoolOption.builder("water.underwater_blur", false)
            .at(Pages.WATER, "surface").cost(Cost.MEDIUM).register();
    public static final BoolOption LARGE_WATER_TEXTURES = BoolOption.builder("water.large_textures", true)
            .at(Pages.WATER, "large_textures").feature("large_water_textures").credit().register();
    public static final IntOption LARGE_WATER_SCALE = IntOption.builder("water.large_water_scale", 4, 2, 8, 1)
            .at(Pages.WATER, "large_textures").feature("large_water_textures").needs(LARGE_WATER_TEXTURES)
            .format(ValueFormat.BLOCK_SQUARE).register();
    public static final IntOption LARGE_LAVA_SCALE = IntOption.builder("water.large_lava_scale", 4, 2, 8, 1)
            .at(Pages.WATER, "large_textures").feature("large_water_textures").needs(LARGE_WATER_TEXTURES)
            .format(ValueFormat.BLOCK_SQUARE).register();
    public static final EnumOption<JumpSplash> JUMP_SPLASH = EnumOption.builder("water.jump_splash", JumpSplash.class, JumpSplash.ADVANCED)
            .at(Pages.WATER, "splashes").cost(Cost.LOW).choiceCost(JumpSplash.OFF, Cost.FREE).credit().register();
    // Wakes behind boats and swimmers; the three rows share one feature, which Wakes (the mod) takes over.
    public static final BoolOption WAKES = BoolOption.builder("water.wakes", true)
            .at(Pages.WATER, "wakes").cost(Cost.LOW).feature("water.wakes").credit().register();
    public static final FloatOption WAKE_STRENGTH = FloatOption.builder("water.wake_strength", 1.0F, 0.25F, 2.0F, 0.05F)
            .at(Pages.WATER, "wakes").feature("water.wakes").needs(WAKES).format(ValueFormat.PERCENT).register();
    public static final BoolOption WAKE_FOAM = BoolOption.builder("water.wake_foam", true)
            .at(Pages.WATER, "wakes").feature("water.wakes").needs(WAKES).register();

    // Vegetation

    public static final BoolOption SWAY_GRASS = BoolOption.builder("vegetation.sway_grass", true)
            .at(Pages.VEGETATION, "sway").cost(Cost.LOW).feature("sway").register();
    public static final BoolOption SWAY_PLANTS = BoolOption.builder("vegetation.sway_plants", true)
            .at(Pages.VEGETATION, "sway").cost(Cost.LOW).feature("sway").register();
    public static final BoolOption SWAY_LEAVES = BoolOption.builder("vegetation.sway_leaves", true)
            .at(Pages.VEGETATION, "sway").cost(Cost.MEDIUM).feature("sway").register();
    // Its own feature: lanterns need neither a vertex's corner nor its material, so they swing wherever
    // LiteLights' terrain shaders run (before 26.4 the plants also needed draw parameters without Sodium).
    public static final BoolOption SWAY_LANTERNS = BoolOption.builder("vegetation.sway_lanterns", true)
            .at(Pages.VEGETATION, "sway").cost(Cost.LOW).feature("vegetation.sway_lanterns").credit().register();
    public static final BoolOption GROUND_LEAVES = BoolOption.builder("vegetation.ground_leaves", true)
            .at(Pages.VEGETATION, "forest_floor").cost(Cost.LOW).register();

    // Particles

    public static final EnumOption<ParticleDensity> PARTICLE_DENSITY = EnumOption.builder("particles.density",
                    ParticleDensity.class, ParticleDensity.FULL)
            .at(Pages.PARTICLES, "particles").feature("particles").cost(Cost.MEDIUM)
            .choiceCost(ParticleDensity.SPARSE, Cost.LOW).choiceCost(ParticleDensity.OFF, Cost.FREE).register();
    public static final EnumOption<SnowSandSprites> SNOW_SAND_SPRITES = EnumOption.builder("particles.snow_sand_sprites",
                    SnowSandSprites.class, SnowSandSprites.VANILLA)
            .at(Pages.PARTICLES, "particles").choiceCost(SnowSandSprites.DETAILED, Cost.LOW).register();
    public static final BoolOption FIREFLY_SWARMS = ambient("firefly_swarms");
    // Two rows since water-124 (the owner: "turn down the dust, but make it the same level of commonness
    // in the underground areas ... and about 1/4 as common on the surface"), in place of the Dust specks
    // switch (particles.dust, left in the file unread); ConfigMigrations carries a saved Off over to both.
    public static final EnumOption<DustAmount> DUST_ABOVE_GROUND = dust("dust_above_ground", DustAmount.CLEAN);
    public static final EnumOption<DustAmount> DUST_BELOW_GROUND = dust("dust_below_ground", DustAmount.DUSTY);
    public static final BoolOption POLLEN = ambient("pollen");
    public static final BoolOption SPORES = ambient("spores");
    // Its own feature rather than the ambient rows': with Falling Leaves (the mod) installed only this row steps aside.
    public static final BoolOption FALLING_LEAVES = BoolOption.builder("particles.falling_leaves", true)
            .at(Pages.PARTICLES, "ambient").cost(Cost.LOW).feature("particles.falling_leaves").credit()
            .enabledWhen(LiteLightsOptions::particlesOn).register();
    public static final BoolOption ENHANCED_FIRE = BoolOption.builder("particles.enhanced_fire", true)
            .at(Pages.PARTICLES, "enhanced").cost(Cost.LOW).enabledWhen(LiteLightsOptions::particlesOn).register();
    public static final BoolOption EMBER_VEINS = BoolOption.builder("particles.ember_veins", true)
            .at(Pages.PARTICLES, "enhanced").cost(Cost.LOW).needs(ENHANCED_FIRE).enabledWhen(LiteLightsOptions::particlesOn).register();
    public static final BoolOption BURN_MARKS = BoolOption.builder("particles.burn_marks", true)
            .at(Pages.PARTICLES, "enhanced").cost(Cost.LOW).needs(ENHANCED_FIRE).enabledWhen(LiteLightsOptions::particlesOn).register();
    public static final BoolOption ENHANCED_WATER = BoolOption.builder("particles.enhanced_water", true)
            .at(Pages.PARTICLES, "enhanced").cost(Cost.LOW).enabledWhen(LiteLightsOptions::particlesOn).register();

    // Weather and events. The page reads Rain and snow, Storms (each storm type under its own
    // sub-heading), Weather details, Weather on glass and Sky events; rows keep the order they
    // are registered in, so each section's rows are registered together.

    public static final EnumOption<PrecipitationLook> PRECIPITATION = EnumOption.builder("weather.precipitation",
                    PrecipitationLook.class, PrecipitationLook.LITELIGHTS)
            .at(Pages.WEATHER, "rain_snow").cost(Cost.MEDIUM)
            .choiceCost(PrecipitationLook.VANILLA, Cost.FREE).choiceCost(PrecipitationLook.VANILLA_PLUS, Cost.LOW).register();
    public static final EnumOption<WeatherDensity> WEATHER_DENSITY = EnumOption.builder("weather.density",
                    WeatherDensity.class, WeatherDensity.MEDIUM)
            .at(Pages.WEATHER, "rain_snow").cost(Cost.MEDIUM).choiceCost(WeatherDensity.LIGHT, Cost.LOW)
            .choiceCost(WeatherDensity.HEAVY, Cost.HIGH).choiceCost(WeatherDensity.DENSE, Cost.HIGH).register();
    public static final EnumOption<SpawnDistance> WEATHER_DISTANCE = distance("weather.distance", Pages.WEATHER, "rain_snow");
    public static final EnumOption<DistanceFill> WEATHER_DISTANCE_FILL = distanceFill("weather.distance_fill", Pages.WEATHER,
            "rain_snow", WEATHER_DISTANCE);
    public static final BoolOption RAIN_MIST = BoolOption.builder("weather.rain_mist", true)
            .at(Pages.WEATHER, "rain_snow").cost(Cost.LOW).register();
    // New in 0.9.7 (fog097); it covers the Nether's ash haze and the End's mist too, which have no
    // rows of their own here, so it sits with the mist row rather than under Storms.
    public static final EnumOption<MistStyle> MIST_STYLE = EnumOption.builder("weather.mist_style", MistStyle.class, MistStyle.FIELD)
            .at(Pages.WEATHER, "rain_snow").cost(Cost.LOW).choiceCost(MistStyle.PUFFS, Cost.MEDIUM)
            .choiceCost(MistStyle.BILLBOARDS, Cost.LOW)
            .enabledWhen(LiteLightsOptions::particlesOn).register();
    // New in 1.0.7: how far the Mist field reaches, and how many layers of it lie on one another.
    public static final IntOption MIST_DISTANCE = IntOption.builder("weather.mist_distance", 112, 32, 256, 16)
            .at(Pages.WEATHER, "rain_snow").format(ValueFormat.BLOCKS).cost(Cost.LOW)
            .enabledWhen(LiteLightsOptions::mistFieldOn).register();
    public static final IntOption MIST_LAYERS = IntOption.builder("weather.mist_layers", 1, 1, 4, 1)
            .at(Pages.WEATHER, "rain_snow").cost(Cost.LOW)
            .enabledWhen(LiteLightsOptions::mistFieldOn).register();
    public static final BoolOption STORM_ATMOSPHERE = BoolOption.builder("weather.storm_atmosphere", true)
            .at(Pages.WEATHER, "storms").cost(Cost.MEDIUM).credit().register();
    // New in 0.9.9 (storm099). Both are drawn by LiteLights alone, so they need neither particles nor Storm atmosphere.
    public static final BoolOption CLOUD_LIGHTNING = BoolOption.builder("weather.cloud_lightning", true)
            .at(Pages.WEATHER, "storms").feature("lightning").cost(Cost.LOW).credit().register();
    public static final BoolOption BRANCHING_LIGHTNING = BoolOption.builder("weather.branching_lightning", true)
            .at(Pages.WEATHER, "storms").feature("lightning").cost(Cost.LOW).credit().register();
    private static final Map<StormType, StormRows> STORMS = registerStorms();
    public static final BoolOption RAIN_DRIPS = BoolOption.builder("weather.rain_drips", true)
            .at(Pages.WEATHER, "details").cost(Cost.LOW).credit()
            .enabledWhen(LiteLightsOptions::particlesOn).register();
    public static final BoolOption WALL_STREAKS = BoolOption.builder("weather.wall_streaks", true)
            .at(Pages.WEATHER, "details").cost(Cost.LOW).credit()
            .enabledWhen(LiteLightsOptions::particlesOn).register();
    // New in 0.9.9 (rain099): a shader effect on the land, so it needs neither particles nor Rain and snow.
    public static final BoolOption PUDDLES = BoolOption.builder("weather.puddles", true)
            .at(Pages.WEATHER, "details").cost(Cost.LOW).register();
    // Snowy leaves and ground (weather.snowy_leaves), new in 0.9.9 beside the puddles, is a choice on
    // the Visual Snow page since visual-snow-120: see SNOWY_LEAVES there.
    public static final BoolOption DRIFTING_SAND = BoolOption.builder("weather.drifting_sand", true)
            .at(Pages.WEATHER, "details").cost(Cost.LOW).register();
    public static final BoolOption SANDSTORMS = BoolOption.builder("weather.sandstorms", true)
            .at(Pages.WEATHER, "details").cost(Cost.MEDIUM).register();
    // New in the snow round (visual snowlogging): one master switch and a row per item, each on once
    // the master is. The master was off by default so the picture and the cost stayed as they were;
    // on since 1.3.1, the owner's choice (defaults131). None of it places a block; the snow depth
    // itself is Almanac's setting.
    // A page of its own since far-snow-115 (the owner: "make all of the visual snow options its own
    // section"), under the same saved names; More snow in snowstorms, falling snow, stays on the Weather page.
    public static final BoolOption VISUAL_SNOW = BoolOption.builder("weather.visual_snow", true)
            .at(Pages.VISUAL_SNOW, "visual_snow").feature("visual_snow").cost(Cost.MEDIUM).register();
    public static final BoolOption SNOW_ON_BLOCKS = BoolOption.builder("weather.visual_snow.blocks", true)
            .at(Pages.VISUAL_SNOW, "visual_snow/on_blocks").feature("visual_snow").needs(VISUAL_SNOW).cost(Cost.MEDIUM).credit().register();
    public static final BoolOption SNOW_DRIPS = BoolOption.builder("weather.visual_snow.drips", true)
            .at(Pages.VISUAL_SNOW, "visual_snow/on_blocks").feature("visual_snow").needs(VISUAL_SNOW).cost(Cost.LOW).credit().register();
    public static final BoolOption SNOW_UNDER_TREES = BoolOption.builder("weather.visual_snow.under_trees", true)
            .at(Pages.VISUAL_SNOW, "visual_snow/sheltered").feature("visual_snow").needs(VISUAL_SNOW).cost(Cost.LOW).register();
    public static final BoolOption SNOW_UNDER_OVERHANGS = BoolOption.builder("weather.visual_snow.under_overhangs", true)
            .at(Pages.VISUAL_SNOW, "visual_snow/sheltered").feature("visual_snow").needs(VISUAL_SNOW).cost(Cost.LOW).register();
    // One row since visual-snow-120 (the owner: "lets give an option for snowy tops vs whole snowy
    // leaves"): Snowy leaves and ground's switch and the leaves' look (weather.visual_snow.leaves,
    // left in the file unread) became this choice under the switch's saved name; ConfigMigrations
    // carries both over. It doesn't need the Visual snow switch, as the switch never did.
    public static final EnumOption<SnowyLeavesLook> SNOWY_LEAVES = EnumOption.builder("weather.snowy_leaves",
                    SnowyLeavesLook.class, SnowyLeavesLook.WHOLE)
            .at(Pages.VISUAL_SNOW, "visual_snow/plants").cost(Cost.LOW).choiceCost(SnowyLeavesLook.OFF, Cost.FREE)
            .credit().register();
    public static final BoolOption SNOWY_GRASS = BoolOption.builder("weather.visual_snow.grass", true)
            .at(Pages.VISUAL_SNOW, "visual_snow/plants").feature("visual_snow").needs(VISUAL_SNOW).cost(Cost.FREE).register();
    public static final BoolOption MORE_SNOWFLAKES = BoolOption.builder("weather.visual_snow.more_flakes", true)
            .at(Pages.WEATHER, "details").feature("visual_snow").needs(VISUAL_SNOW).cost(Cost.LOW)
            .enabledWhen(LiteLightsOptions::particlesOn).register();
    // Snow on far terrain (weather.visual_snow.far) was a row here until far-snow-115; it is far
    // terrain's own now (FarLandSettings.farSnow), under the same name, so a saved value carries over.
    // Weather on glass shares one feature, so if Weather Glass is installed every row says it handles them.
    // It follows its own rows only, whatever Rain and snow is set to (decide16). Breath on glass
    // (weather.glass_breath) was removed in 0.1.6 and Rain on glass (weather.glass_style) in 0.1.7,
    // when rain on glass became the wall streaks; a saved value stays in the file, unread.
    public static final BoolOption GLASS_WEATHER = BoolOption.builder("weather.glass", true)
            .at(Pages.WEATHER, "glass").feature("glass_weather").cost(Cost.LOW).credit().register();
    public static final EnumOption<GlassDetail> GLASS_DETAIL = EnumOption.builder("weather.glass_detail", GlassDetail.class,
                    GlassDetail.TEXELS_16)
            .at(Pages.WEATHER, "glass").feature("glass_weather").needs(GLASS_WEATHER).register();
    public static final BoolOption GLASS_FROST = BoolOption.builder("weather.glass_frost", true)
            .at(Pages.WEATHER, "glass").feature("glass_weather").needs(GLASS_WEATHER).register();
    public static final BoolOption GLASS_DUST = BoolOption.builder("weather.glass_dust", true)
            .at(Pages.WEATHER, "glass").feature("glass_weather").needs(GLASS_WEATHER).register();
    public static final BoolOption POLAR_LIGHTS = BoolOption.builder("weather.polar_lights", true)
            .at(Pages.WEATHER, "events").cost(Cost.LOW).register();
    public static final BoolOption METEOR_NIGHTS = BoolOption.builder("weather.meteor_nights", true)
            .at(Pages.WEATHER, "events").register();
    public static final BoolOption RAINBOWS = BoolOption.builder("weather.rainbows", true)
            .at(Pages.WEATHER, "events").credit().register();
    public static final BoolOption FAR_FIREWORKS = BoolOption.builder("weather.far_fireworks", true)
            .at(Pages.WEATHER, "events").register();

    // Enchantment outlines

    public static final BoolOption OUTLINES = BoolOption.builder("outlines.enabled", true)
            .at(Pages.OUTLINES, "outlines").cost(Cost.LOW).feature("outlines").register();
    public static final EnumOption<GlowColour> OUTLINE_COLOUR = EnumOption.builder("outlines.colour", GlowColour.class, GlowColour.ENCHANT)
            .at(Pages.OUTLINES, "outlines").feature("outlines").needs(OUTLINES).register();
    public static final FloatOption OUTLINE_INTENSITY = FloatOption.builder("outlines.intensity", 1.0F, 0.0F, 2.0F, 0.05F)
            .at(Pages.OUTLINES, "outlines").feature("outlines").needs(OUTLINES).register();
    public static final IntOption OUTLINE_SIZE = IntOption.builder("outlines.size", 10, 1, 20, 1)
            .at(Pages.OUTLINES, "outlines").feature("outlines").needs(OUTLINES).register();
    public static final FloatOption OUTLINE_SATURATION = FloatOption.builder("outlines.saturation", 0.8F, 0.0F, 1.0F, 0.05F)
            .at(Pages.OUTLINES, "outlines").feature("outlines").needs(OUTLINES).register();
    /** 0 is a crisp solid line, 0.5 the original soft glow, 1 twice as soft as that. */
    public static final FloatOption OUTLINE_DIFFUSION = FloatOption.builder("outlines.diffusion", 0.5F, 0.0F, 1.0F, 0.05F)
            .at(Pages.OUTLINES, "outlines").feature("outlines").needs(OUTLINES).register();
    public static final BoolOption OUTLINE_WORN_ARMOUR = BoolOption.builder("outlines.worn_armour", true)
            .at(Pages.OUTLINES, "outlines").feature("outlines").needs(OUTLINES).cost(Cost.LOW).register();
    /** Hides vanilla's shimmer on the items and armour that get an outline; the outline stays. */
    public static final BoolOption OUTLINE_HIDE_SHIMMER = BoolOption.builder("outlines.hide_shimmer", true)
            .at(Pages.OUTLINES, "outlines").feature("outlines").needs(OUTLINES).register();
    /** Trimmed armour glows in its trim material's colour instead of the glow colour. */
    public static final BoolOption OUTLINE_TRIM_COLOURS = BoolOption.builder("outlines.trim_colours", true)
            .at(Pages.OUTLINES, "outlines").feature("outlines").needs(OUTLINES).register();

    // Dimensions: the End (modded dimensions are in DimensionOptions)

    public static final BoolOption END_HAZE = end("haze", Cost.LOW);
    public static final BoolOption END_SKY_GLOW = end("sky_glow", Cost.LOW);
    public static final BoolOption END_TINT = end("tint", Cost.FREE);
    public static final BoolOption END_MOTES = end("motes", Cost.LOW);

    // Pixel lock, one switch per effect on its own page. Registered after every page's other
    // options so each sits at the end of its section; their ids keep the general. prefix they were
    // saved under.

    public static final BoolOption PIXEL_LOCK_SHADOWS = pixelLock("shadows", Pages.SHADOWS, "quality");
    public static final BoolOption PIXEL_LOCK_CAUSTICS = pixelLock("caustics", Pages.WATER, "surface");
    public static final BoolOption PIXEL_LOCK_WATER_SURFACE = pixelLock("water_surface", Pages.WATER, "surface");
    public static final BoolOption PIXEL_LOCK_GLINT = pixelLock("glint", Pages.LIGHTING, "glint");
    public static final BoolOption PIXEL_LOCK_SUNBEAMS = pixelLock("sunbeams", Pages.LIGHTING, "light_rays");

    // Colour controls added in 0.1.5, each at the end of its section.

    /**
     * The curve the final picture goes through. Vanilla-friendly leaves everything below the
     * brightest tones exactly as it is; the others are LiteLights' takes on well-known film curves.
     */
    public enum ToneCurve { VANILLA_FRIENDLY, ACES, AGX, HABLE }

    public static final EnumOption<ToneCurve> TONE_CURVE = EnumOption.builder("colour_grade.tone_curve", ToneCurve.class,
                    ToneCurve.VANILLA_FRIENDLY)
            .at(Pages.COLOUR_GRADING, "grading").feature("colour_grading").cost(Cost.LOW)
            .choiceCost(ToneCurve.VANILLA_FRIENDLY, Cost.FREE).register();
    /** How much of each biome's own haze colour shows: 0 is the plain temperate haze everywhere, 1 the biomes' colours. */
    public static final FloatOption BIOME_HAZE_TINT = FloatOption.builder("fog.biome_haze_tint", 1.0F, 0.0F, 1.0F, 0.05F)
            .at(Pages.FOG, "fog").feature("atmospheric_fog")
            .enabledWhen(values -> values.get(LiteLightsOptions.FOG_LOOK) == FogLook.HAZE).register();
    /** The warm glow toward a low sun and the haze's warming around sunrise and sunset; 1 is the built-in look. */
    public static final FloatOption SUN_GLOW = FloatOption.builder("fog.sun_glow", 1.0F, 0.0F, 2.0F, 0.05F)
            .at(Pages.FOG, "fog").feature("atmospheric_fog")
            .enabledWhen(values -> values.get(LiteLightsOptions.FOG_LOOK) == FogLook.HAZE).register();

    // Particle distance. Registered last, so its rows come at the end of the Particles section.

    public static final EnumOption<SpawnDistance> PARTICLE_DISTANCE = distance("particles.distance", Pages.PARTICLES, "particles");
    public static final EnumOption<DistanceFill> PARTICLE_DISTANCE_FILL = distanceFill("particles.distance_fill", Pages.PARTICLES,
            "particles", PARTICLE_DISTANCE);

    /** Loads the class, which registers every option. */
    public static void init() {
        DimensionOptions.init();
    }

    // Storm access

    /** A storm type's two rows: how thick its fog is and whether it brings its cloud particles. */
    public record StormRows(EnumOption<StormFog> fog, EnumOption<StormClouds> clouds) {
    }

    public static StormRows storm(StormType type) {
        return STORMS.get(type);
    }

    // Colour grading access

    /** The grade sliders for one time of day. */
    public static ColourGrade grade(GradeTime time) {
        return GRADES.get(time);
    }

    public static GradeTime editedGradeTime() {
        return editedGradeTime;
    }

    public static void editGradeTime(GradeTime time) {
        editedGradeTime = time == GradeTime.ALL_DAY ? GradeTime.DAWN : time;
    }

    /**
     * One time of day's grade. Percent sliders are fractions around 0 (or 1 for the channel
     * strengths); hues are degrees; exposure is in stops.
     */
    public record ColourGrade(GradeTime time, FloatOption exposure, FloatOption contrast, FloatOption shadows,
                              FloatOption midtones, FloatOption highlights, FloatOption saturation, FloatOption vibrance,
                              FloatOption hueShift, FloatOption temperature, FloatOption tint,
                              FloatOption redStrength, FloatOption greenStrength, FloatOption blueStrength,
                              FloatOption redHue, FloatOption greenHue, FloatOption blueHue) {

        public List<FloatOption> sliders() {
            return List.of(exposure, contrast, shadows, midtones, highlights, saturation, vibrance, hueShift, temperature,
                    tint, redStrength, greenStrength, blueStrength, redHue, greenHue, blueHue);
        }
    }

    private static Map<GradeTime, ColourGrade> registerGrades() {
        Map<GradeTime, ColourGrade> grades = new EnumMap<>(GradeTime.class);
        for (GradeTime time : GradeTime.values()) {
            List<FloatOption> sliders = new ArrayList<>();
            sliders.add(gradeSlider(time, "exposure", 0.0F, -2.0F, 2.0F, 0.05F, ValueFormat.STOPS));
            for (String name : new String[] {"contrast", "shadows", "midtones", "highlights", "saturation", "vibrance"}) {
                sliders.add(gradeSlider(time, name, 0.0F, -1.0F, 1.0F, 0.01F, ValueFormat.SIGNED_PERCENT));
            }
            sliders.add(gradeSlider(time, "hue_shift", 0.0F, -180.0F, 180.0F, 1.0F, ValueFormat.DEGREES));
            sliders.add(gradeSlider(time, "temperature", 0.0F, -1.0F, 1.0F, 0.01F, ValueFormat.SIGNED_PERCENT));
            sliders.add(gradeSlider(time, "tint", 0.0F, -1.0F, 1.0F, 0.01F, ValueFormat.SIGNED_PERCENT));
            for (String channel : new String[] {"red", "green", "blue"}) {
                sliders.add(gradeSlider(time, channel + "_strength", 1.0F, 0.0F, 2.0F, 0.01F, ValueFormat.PERCENT));
            }
            for (String channel : new String[] {"red", "green", "blue"}) {
                sliders.add(gradeSlider(time, channel + "_hue", 0.0F, -60.0F, 60.0F, 1.0F, ValueFormat.DEGREES));
            }
            FloatOption[] s = sliders.toArray(FloatOption[]::new);
            grades.put(time, new ColourGrade(time, s[0], s[1], s[2], s[3], s[4], s[5], s[6], s[7], s[8], s[9],
                    s[10], s[11], s[12], s[13], s[14], s[15]));
        }
        return Collections.unmodifiableMap(grades);
    }

    /**
     * The sliders of every time of day share labels. Only the set being edited is shown: the
     * all-day set in "all day" mode, the chosen time of day in "by time of day" mode. neutral is
     * the value that leaves the picture alone; the slider starts at {@link #gradeDefault}.
     */
    private static FloatOption gradeSlider(GradeTime time, String name, float neutral, float min, float max,
                                           float step, ValueFormat format) {
        String timeName = EnumOption.storedName(time);
        String labelKey = "litelights.option.colour_grade." + name;
        return FloatOption.builder("colour_grade." + timeName + "." + name, gradeDefault(time, name, neutral), min, max, step)
                .at(Pages.COLOUR_GRADING, "grade").feature("colour_grading").format(format)
                .text(labelKey, labelKey + ".description")
                .enabledWhen(values -> values.get(LiteLightsOptions.GRADE_SCHEDULE) != GradeSchedule.OFF)
                .shownWhen(() -> shownGradeTime() == time)
                .register();
    }

    /**
     * The default grade: a light orange-and-blue look at dawn and dusk (warmer golds, a little more
     * colour in dull tones and richer blues in the sky and shade), midday nearly untouched and a cool
     * night that leaves torches and lava warm. The all-day set starts neutral. Every slider can
     * still be set back to neutral by hand; docs/DECISIONS.md (batch) has the reasoning.
     */
    private static float gradeDefault(GradeTime time, String name, float neutral) {
        return switch (time) {
            case DAWN -> switch (name) {
                case "saturation" -> 0.07F;
                case "vibrance" -> 0.16F;
                case "temperature" -> 0.10F;
                case "blue_strength" -> 1.05F;
                default -> neutral;
            };
            case MIDDAY -> name.equals("vibrance") ? 0.05F : neutral;
            case DUSK -> switch (name) {
                case "saturation" -> 0.08F;
                case "vibrance" -> 0.18F;
                case "temperature" -> 0.14F;
                case "blue_strength" -> 1.05F;
                default -> neutral;
            };
            case NIGHT -> switch (name) {
                case "vibrance" -> 0.06F;
                case "temperature" -> -0.06F;
                default -> neutral;
            };
            case ALL_DAY -> neutral;
        };
    }

    /** The set of sliders the page shows right now. */
    public static GradeTime shownGradeTime() {
        GradeSchedule schedule = GRADE_SCHEDULE.get();
        return schedule == GradeSchedule.BY_TIME_OF_DAY ? editedGradeTime : GradeTime.ALL_DAY;
    }

    // Helpers

    private static BoolOption pixelLock(String part, String page, String section) {
        return BoolOption.builder("general.pixel_lock." + part, true)
                .at(page, section).feature("pixel_lock").needs(PIXEL_LOCK).register();
    }

    private static BoolOption ambient(String name) {
        return BoolOption.builder("particles." + name, true)
                .at(Pages.PARTICLES, "ambient").cost(Cost.LOW).feature("ambient_particles")
                .enabledWhen(LiteLightsOptions::particlesOn).register();
    }

    private static EnumOption<DustAmount> dust(String name, DustAmount fallback) {
        return EnumOption.builder("particles." + name, DustAmount.class, fallback)
                .at(Pages.PARTICLES, "ambient/dust").cost(Cost.LOW).choiceCost(DustAmount.OFF, Cost.FREE)
                .feature("ambient_particles").enabledWhen(LiteLightsOptions::particlesOn).register();
    }

    /** A Mac troubleshooting part, on by default; it means nothing while vanilla terrain shading is on. */
    private static BoolOption terrainPart(String name) {
        return BoolOption.builder("general.mac.terrain_" + name, true)
                .at(Pages.GENERAL, "compatibility/mac").shownWhen(() -> false)
                .enabledWhen(values -> !values.on(LiteLightsOptions.VANILLA_TERRAIN_SHADING)).register();
    }

    /** A slider of the Layered clouds' own, on the Sky page's clouds while Layered is chosen. */
    private static FloatOption layeredCloudsRow(FloatOption.Builder builder) {
        return builder.at(Pages.SKY, "clouds").feature("layered_clouds").lockedTag("litelights.tag.layered_clouds_only")
                .enabledWhen(values -> values.get(LiteLightsOptions.CLOUDS) == Clouds.LAYERED).register();
    }

    private static BoolOption end(String name, Cost cost) {
        return BoolOption.builder("dimensions.end." + name, true)
                .at(Pages.DIMENSIONS, "end").cost(cost).feature("end_" + name).register();
    }

    private static FloatOption glintSlider(String id, Option.Condition enabled) {
        return FloatOption.builder(id, 0.5F, 0.0F, 1.0F, 0.01F)
                .at(Pages.LIGHTING, "glint").feature("glint").enabledWhen(enabled).register();
    }

    /** Whether the water's glint sliders do anything: glint on water, or under it. */
    public static boolean waterGlint(OptionValues values) {
        return values.on(GLINT_WATER) || values.on(SUBMERGED_GLINT);
    }

    /** Whether the ground's glint sliders do anything: glint on any of the other materials. */
    public static boolean groundGlint(OptionValues values) {
        return values.on(GLINT_ICE_SNOW) || values.on(GLINT_METAL_GLASS) || values.on(GLINT_SAND_STONE) || values.on(GLINT_ORES);
    }

    /** Whether any glint is on: above water by material, or under water. */
    public static boolean anyGlint() {
        return GLINT_WATER.on() || GLINT_ICE_SNOW.on() || GLINT_METAL_GLASS.on() || GLINT_SAND_STONE.on() || GLINT_ORES.on()
            || SUBMERGED_GLINT.on();
    }

    /**
     * Each storm type's rows, under a sub-heading of its own in the Storms section. They share
     * their labels ("Fog density", "Cloud particles"); the sub-heading names the storm. Rain mist
     * is the cloud of rain, thunderstorms, snow and blizzards, so those rows need Mist in rain and
     * snow; sandstorms' rows need Sandstorms.
     */
    private static Map<StormType, StormRows> registerStorms() {
        Map<StormType, StormRows> storms = new EnumMap<>(StormType.class);
        for (StormType type : StormType.values()) {
            String name = EnumOption.storedName(type);
            String id = "weather.storms." + name;
            String section = "storms/" + name;
            boolean sandy = type == StormType.SANDSTORM || type == StormType.HABOOB;
            Option.Condition stormShows = sandy ? values -> values.on(SANDSTORMS) : values -> true;
            // Rain, snow and sandstorms start with light fog, their thunder variants with the usual
            // fog (user, 2026-11-16).
            boolean thundery = type == StormType.THUNDERSTORM || type == StormType.BLIZZARD || type == StormType.HABOOB;

            EnumOption<StormFog> fog = EnumOption.builder(id + ".fog", StormFog.class, thundery ? StormFog.NORMAL : StormFog.LIGHT)
                    .at(Pages.WEATHER, section).text("litelights.option.weather.storm_fog", "litelights.option." + id + ".fog.description")
                    .enabledWhen(stormShows).register();
            EnumOption.Builder<StormClouds> clouds = EnumOption.builder(id + ".clouds", StormClouds.class, StormClouds.FOLLOW_DENSITY)
                    .at(Pages.WEATHER, section).text("litelights.option.weather.storm_clouds", "litelights.option." + id + ".clouds.description")
                    .cost(Cost.LOW).choiceCost(StormClouds.OFF, Cost.FREE)
                    .enabledWhen(values -> particlesOn(values) && stormShows.holds(values));
            if (!sandy) {
                clouds.needs(RAIN_MIST);
            }
            storms.put(type, new StormRows(fog, clouds.register()));
        }
        return Collections.unmodifiableMap(storms);
    }

    private static EnumOption<SpawnDistance> distance(String id, String page, String section) {
        return EnumOption.builder(id, SpawnDistance.class, SpawnDistance.NEAR)
                .at(page, section).cost(Cost.FREE).choiceCost(SpawnDistance.MEDIUM, Cost.LOW)
                .choiceCost(SpawnDistance.FAR, Cost.MEDIUM).choiceCost(SpawnDistance.VERY_FAR, Cost.MEDIUM)
                .enabledWhen(LiteLightsOptions::particlesOn).register();
    }

    /** Only matters past Near, where Fill draws more and costs more. */
    private static EnumOption<DistanceFill> distanceFill(String id, String page, String section, EnumOption<SpawnDistance> distance) {
        return EnumOption.builder(id, DistanceFill.class, DistanceFill.SPREAD)
                .at(page, section).cost(Cost.FREE).choiceCost(DistanceFill.FILL, Cost.HIGH)
                .enabledWhen(values -> particlesOn(values) && values.get(distance) != SpawnDistance.NEAR).register();
    }

    private static boolean anyMirrors(OptionValues values) {
        return values.on(WATER_MIRRORS) || values.on(ICE_MIRRORS);
    }

    /** Foam motion moves the edge foam and the foam where falling water lands, so it matters while either is on. */
    private static boolean anyFoam(OptionValues values) {
        return values.on(EDGE_FOAM) || values.on(ENHANCED_WATER);
    }

    private static boolean particlesOn(OptionValues values) {
        return values.get(PARTICLE_DENSITY) != ParticleDensity.OFF;
    }

    /** The Mist field is what draws the mist: particles on and Mist style at Mist field. */
    private static boolean mistFieldOn(OptionValues values) {
        return particlesOn(values) && values.get(MIST_STYLE) == MistStyle.FIELD;
    }
}
