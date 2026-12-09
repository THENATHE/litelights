package com.thenathe.litelights.render;

import com.thenathe.litelights.config.ShadowMapSizes;
import java.util.Arrays;

/**
 * Every setting the renderer reads, as one immutable snapshot. The defaults are the ones in
 * docs/PLAN.md section 5.
 *
 * <p>The renderer never reads the config system directly: the settings stream publishes a new
 * snapshot through {@link RenderSettingsAccess#publish} whenever the user changes something, and
 * render code calls {@link RenderSettingsAccess#current()} once per frame. Percent sliders are
 * stored as fractions (100% is {@code 1.0f}).
 */
public record RenderSettings(
    General general,
    PixelLock pixelLock,
    Sky sky,
    Fog fog,
    Lighting lighting,
    ColorGrading colorGrading,
    Shadows shadows,
    Water water,
    Vegetation vegetation,
    Particles particles,
    Weather weather,
    Outlines outlines,
    Dimensions dimensions,
    long previewDayTime
) {
    /** No time-of-day preview: draw with the world's own time. */
    public static final long NO_PREVIEW = -1L;

    public static final RenderSettings DEFAULTS = new RenderSettings(
        General.DEFAULTS,
        PixelLock.DEFAULTS,
        Sky.DEFAULTS,
        Fog.DEFAULTS,
        Lighting.DEFAULTS,
        ColorGrading.DEFAULTS,
        Shadows.DEFAULTS,
        Water.DEFAULTS,
        Vegetation.DEFAULTS,
        Particles.DEFAULTS,
        Weather.DEFAULTS,
        Outlines.DEFAULTS,
        Dimensions.DEFAULTS,
        NO_PREVIEW
    );

    public boolean hasPreview() {
        return previewDayTime != NO_PREVIEW;
    }

    public enum AntiAliasing { OFF, FXAA, TAA }

    /** How the world is brought up from its render size (render.feature.upscale.WorldScale). */
    public enum Upscaling { OFF, BILINEAR, FSR1, FSR3 }

    /**
     * {@code renderScale} is a percentage of the window's size per side, 50 to 100; {@code sharpness}
     * is RCAS's, 0 (no sharpening pass) to 1.
     */
    public record General(AntiAliasing antiAliasing, boolean moddedBiomeFogColors, Upscaling upscaling, int renderScale,
                          float sharpness) {
        public static final General DEFAULTS = new General(AntiAliasing.OFF, true, Upscaling.OFF, 67, 0.5f);

        /** FSR 3 does the anti-aliasing while it is chosen: FXAA and TAA stand aside. */
        public boolean fsr3() {
            return upscaling == Upscaling.FSR3;
        }
    }

    /**
     * Pixel lock snaps surface effects to the 16-texels-per-block grid of the surface they land on.
     * An effect is locked when {@code enabled} and its own switch are both on.
     */
    public record PixelLock(
        boolean enabled,
        boolean shadows,
        boolean caustics,
        boolean waterSurface,
        boolean glint,
        boolean sunbeams
    ) {
        public static final PixelLock DEFAULTS = new PixelLock(true, true, true, true, true, true);

        public boolean locksShadows() {
            return enabled && shadows;
        }

        public boolean locksCaustics() {
            return enabled && caustics;
        }

        public boolean locksWaterSurface() {
            return enabled && waterSurface;
        }

        public boolean locksGlint() {
            return enabled && glint;
        }

        public boolean locksSunbeams() {
            return enabled && sunbeams;
        }
    }

    public enum SkyPalette { VANILLA_COLOURS, COMPUTED }

    public enum CloudStyle { OFF, FLAT, FANCY, LAYERED, DYNAMIC }

    public enum CloudQuality { LOW, MEDIUM, HIGH, ULTRA }

    /**
     * @param cloudReach   how far the Dynamic and Layered clouds reach, in blocks
     * @param cloudShadows whether the Dynamic and Layered clouds cast shadows on the land (their shading of
     *                     themselves stays either way)
     * @param cloudQuality how finely the Dynamic clouds are drawn
     */
    public record Sky(SkyPalette palette, boolean fallingStars, CloudStyle clouds, int cloudLayers, int cloudReach, boolean cloudShadows,
                      CloudQuality cloudQuality) {
        public static final Sky DEFAULTS = new Sky(SkyPalette.VANILLA_COLOURS, true, CloudStyle.FANCY, 1, 8192, true, CloudQuality.MEDIUM);
    }

    public enum FogLook { VANILLA, HAZE, OFF }

    /** Mist wisp detail: the wisps for every pixel, or at the terrain's vertices. */
    public enum MistWisps { PER_PIXEL, PER_VERTEX }

    /**
     * biomeHazeTint: how much of each biome's haze colour shows (0 the plain temperate haze, 1 the
     * biome's own). sunGlow: the warm glow toward a low sun and the haze's twilight warming (1 as built).
     */
    public record Fog(FogLook look, float density, boolean mistBanks, MistWisps mistWisps, float biomeHazeTint, float sunGlow) {
        public static final Fog DEFAULTS = new Fog(FogLook.HAZE, 1.0f, true, MistWisps.PER_PIXEL, 1.0f, 1.0f);
    }

    public record Lighting(
        boolean halo,
        float haloStrength,
        boolean glowHeat,
        boolean sunbeams,
        float sunbeamStrength,
        boolean underwaterSunbeams,
        float underwaterSunbeamStrength,
        SunbeamQuality sunbeamQuality,
        boolean glintWater,
        WaterSparkle waterSparkle,
        boolean glintIceSnow,
        boolean glintMetalGlass,
        boolean glintSandStone,
        boolean submergedGlint,
        float glintWaterSoftness,
        float glintWaterIntensity,
        float glintGroundSoftness,
        float glintGroundIntensity,
        boolean nightColorTone,
        boolean glintOres,
        boolean heatShimmer,
        OreSparkle oreSparkle,
        boolean sunbeamQuickEdges,
        boolean sunbeamQuickShadows
    ) {
        public static final Lighting DEFAULTS = new Lighting(
            true, 1.0f, true, true, 2.0f, true, 1.5f, SunbeamQuality.MEDIUM, true, WaterSparkle.GENTLE, true, true, false, true,
            0.5f, 0.5f, 0.5f, 0.5f, true, true, true, OreSparkle.GENTLE, false, false);

        /** Whether anything glints above water. */
        public boolean landGlint() {
            return glintWater || glintIceSnow || glintMetalGlass || glintSandStone || glintOres;
        }
    }

    public enum WaterSparkle { STILL, GENTLE, LIVELY }

    public enum OreSparkle { STILL, GENTLE }

    /**
     * How finely sunbeams are drawn: the divisor of the screen size their texture uses, and how many
     * times the usual number of slices they take.
     */
    public enum SunbeamQuality {
        LOW(4, 1),
        MEDIUM(2, 1),
        HIGH(1, 1),
        ULTRA(1, 2);

        private final int divisor;
        private final int sliceFactor;

        SunbeamQuality(int divisor, int sliceFactor) {
            this.divisor = divisor;
            this.sliceFactor = sliceFactor;
        }

        public int divisor() {
            return divisor;
        }

        public int sliceFactor() {
            return sliceFactor;
        }
    }

    public enum GradeSchedule { OFF, ALL_DAY, BY_TIME_OF_DAY }

    /**
     * One colour grade, in the settings' units: exposure in stops, hues in degrees, channel strengths
     * around 1, everything else a fraction around 0. Neutral values leave the image unchanged.
     */
    public record Grade(
        float exposure,
        float contrast,
        float shadows,
        float midtones,
        float highlights,
        float saturation,
        float vibrance,
        float hueShift,
        float temperature,
        float tint,
        float redStrength,
        float greenStrength,
        float blueStrength,
        float redHue,
        float greenHue,
        float blueHue
    ) {
        public static final Grade NEUTRAL = new Grade(
            0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f, 0.0f, 0.0f, 0.0f);
    }

    /** The curves the tonemap offers; VANILLA_FRIENDLY only rolls off what the grade pushes past white. */
    public enum ToneCurve { VANILLA_FRIENDLY, ACES, AGX, HABLE }

    public record ColorGrading(GradeSchedule schedule, Grade allDay, Grade dawn, Grade midday, Grade dusk, Grade night,
                               ToneCurve toneCurve) {
        public static final ColorGrading DEFAULTS = new ColorGrading(
            GradeSchedule.OFF, Grade.NEUTRAL, Grade.NEUTRAL, Grade.NEUTRAL, Grade.NEUTRAL, Grade.NEUTRAL);

        public ColorGrading(GradeSchedule schedule, Grade allDay, Grade dawn, Grade midday, Grade dusk, Grade night) {
            this(schedule, allDay, dawn, midday, dusk, night, ToneCurve.VANILLA_FRIENDLY);
        }
    }

    public enum LightModel { SHADOWS_ONLY, RELIT }

    /**
     * Sun shadow map sizes. Sharpest is the default; each step up has about twice the texels of the
     * one below, and Ultra four times Sharpest's. The sun map is two textures of 4-byte depth (the
     * one shaders read and the one a redraw goes into); the mob map is one, at 2048 from Sharpest up.
     */
    public enum ShadowDetail {
        FASTEST(1024),
        FAST(2048),
        SHARP(3072),
        SHARPEST(4096),
        ULTRA(8192),
        /** The size the player typed ({@link Shadows#customMapSize}); never one of the fixed tiers below it. */
        CUSTOM(0);

        private static final long BYTES_PER_TEXEL = 4L;

        private final int mapSize;

        ShadowDetail(int mapSize) {
            this.mapSize = mapSize;
        }

        /** The fixed tier's size; 0 for {@link #CUSTOM}, whose size is in the settings. */
        public int mapSize() {
            return mapSize;
        }

        public int mobMapSize() {
            return ShadowMapSizes.mobMapSize(mapSize);
        }

        /** Video memory for the two sun map textures and the mob map, in bytes. */
        public long videoMemoryBytes() {
            long mob = (long) mobMapSize() * mobMapSize() * BYTES_PER_TEXEL;
            return ShadowMapSizes.sunMapBytes(mapSize) + mob;
        }

        /** The next smaller fixed tier, or null below Fastest. */
        public ShadowDetail lower() {
            return ordinal() == 0 ? null : this == CUSTOM ? ULTRA : values()[ordinal() - 1];
        }

        /**
         * The detail to use when the device can't make textures larger than {@code largestMapSize}
         * texels a side: the wanted tier, or the largest smaller one that fits (Fastest at least).
         */
        public ShadowDetail fitting(int largestMapSize) {
            ShadowDetail detail = this;
            while (detail.mapSize > largestMapSize && detail.lower() != null) {
                detail = detail.lower();
            }
            return detail;
        }

        /**
         * The sizes to try for a map wanted at {@code wantedSize}, largest first: the wanted size, then
         * every fixed tier below it, leaving out any larger than the device can make. Empty only when
         * even Fastest is too large.
         */
        public static int[] sizesToTry(int wantedSize, int largestMapSize) {
            int[] sizes = new int[values().length];
            int count = 0;
            if (wantedSize <= largestMapSize) {
                sizes[count++] = wantedSize;
            }
            for (int tier = ULTRA.ordinal(); tier >= 0; tier--) {
                int size = values()[tier].mapSize;
                if (size < wantedSize && size <= largestMapSize) {
                    sizes[count++] = size;
                }
            }
            return Arrays.copyOf(sizes, count);
        }
    }

    /** What redraws the sun map as the light moves (the camera leaving its area and caster changes always do). */
    public enum ShadowRedraw { SUN_MOVEMENT, TIMED }

    /** How far a surface's shadow lookup moves off the surface, in shadow map texels. */
    public enum ShadowOffset {
        CONTACT(0.5f),
        DETAILED(1.0f),
        BALANCED(1.5f),
        CLEAN(2.0f);

        private final float texels;

        ShadowOffset(float texels) {
            this.texels = texels;
        }

        public float texels() {
            return texels;
        }
    }

    public record Shadows(
        boolean enabled,
        LightModel lightModel,
        float darkness,
        float sunBrightness,
        float sunlightColour,
        int reach,
        ShadowDetail detail,
        boolean entityShadows,
        boolean glide,
        boolean inWater,
        FarShadows farShadows,
        ShadowOffset offset,
        int customMapSize,
        ShadowRedraw redraw,
        float redrawAngleDegrees,
        float redrawSeconds
    ) {
        public static final Shadows DEFAULTS = new Shadows(
            true, LightModel.RELIT, 1.0f, 0.0f, 1.0f, 256, ShadowDetail.SHARPEST, true, true, true, FarShadows.SCREEN_SPACE,
            ShadowOffset.BALANCED, 6144, ShadowRedraw.SUN_MOVEMENT, 0.5f, 2.0f);

        /** The sun map's size as chosen: the Detail tier's, or the typed size for Custom. */
        public int sunMapSize() {
            return detail == ShadowDetail.CUSTOM ? customMapSize : detail.mapSize();
        }

        /** The mob map that goes with the chosen sun map: 2048 from 4096 up, 1024 below. */
        public int mobMapSize() {
            return ShadowMapSizes.mobMapSize(sunMapSize());
        }
    }

    /** Shadows past the cached sun map: none, from the depth buffer, or also from the land's heightfield. */
    public enum FarShadows { OFF, SCREEN_SPACE, ADVANCED }

    public enum WaterPalette { VANILLA_COLOURS, ENHANCED, NATURAL }

    public enum JumpSplash { OFF, BASIC, ADVANCED }

    /** Foam on flowing water stays put, or travels downstream with the current. */
    public enum FoamMotion { STATIONARY, DRIFTING }

    /** The swash's sheet: clear water, foam up and back, or foam up and clear water back. */
    public enum ShoreFilm { WATER, FOAM, FOAM_IN_WATER_OUT }

    /** Reflection detail, and the screen-space steps each reflected ray takes (lite_water_trace). */
    public enum MirrorDetail {
        COARSE(12),
        BALANCED(24),
        FINE(40);

        private final int reflectionSteps;

        MirrorDetail(int reflectionSteps) {
            this.reflectionSteps = reflectionSteps;
        }

        public int reflectionSteps() {
            return reflectionSteps;
        }
    }

    public record Water(
        WaterPalette palette,
        boolean mirrors,
        boolean iceMirrors,
        MirrorDetail mirrorDetail,
        float mirrorStrength,
        boolean biomeAndDepthColor,
        boolean edgeFoam,
        boolean edgeFoamBlocksOnly,
        FoamMotion foamMotion,
        boolean lavaCrust,
        boolean floatingLeaves,
        boolean caustics,
        boolean underwaterDepthBlur,
        boolean largeWaterTextures,
        int largeWaterScale,
        int largeLavaScale,
        JumpSplash jumpSplash,
        boolean oceanWaves,
        float shoreRunUp,
        ShoreFilm shoreFilm,
        float waveFoam,
        boolean wakes,
        float wakeStrength,
        boolean wakeFoam
    ) {
        public static final Water DEFAULTS = new Water(
            WaterPalette.VANILLA_COLOURS, true, true, MirrorDetail.BALANCED, 1.0f, true, true, true, FoamMotion.STATIONARY, true, true, true, false,
            true, 4, 4, JumpSplash.ADVANCED, false, 1.0f, ShoreFilm.WATER, 1.0f, true, 1.0f, true);
    }

    public record Vegetation(boolean swayingGrass, boolean swayingPlants, boolean swayingLeaves, boolean swayingLanterns,
                             boolean groundLeaves) {
        public static final Vegetation DEFAULTS = new Vegetation(false, false, false, true, true);
    }

    public enum ParticleDensity { FULL, SPARSE, OFF }

    public enum SnowSandSprites { VANILLA, DETAILED }

    /** How many dust specks float in the air, as a share of the amount before 1.2.4 (Dusty). */
    public enum DustAmount {
        OFF(0.0f),
        SPOTLESS(0.1f),
        CLEAN(0.25f),
        TIDY(0.5f),
        DUSTY(1.0f),
        FILTHY(2.0f);

        public final float share;

        DustAmount(float share) {
            this.share = share;
        }
    }

    public record Particles(
        ParticleDensity density,
        SnowSandSprites snowSandSprites,
        boolean fireflySwarms,
        DustAmount dustAboveGround,
        DustAmount dustBelowGround,
        boolean pollen,
        boolean spores,
        boolean enhancedFire,
        boolean emberVeins,
        boolean burnMarks,
        boolean enhancedWater,
        SpawnDistance distance,
        DistanceFill distanceFill,
        boolean fallingLeaves
    ) {
        public static final Particles DEFAULTS = new Particles(
            ParticleDensity.FULL, SnowSandSprites.VANILLA, true, DustAmount.CLEAN, DustAmount.DUSTY, true, true, true, true, true,
            true, SpawnDistance.NEAR, DistanceFill.SPREAD, true);

        /** Whether any dust specks are drawn anywhere. */
        public boolean dustSpecks() {
            return dustAboveGround != DustAmount.OFF || dustBelowGround != DustAmount.OFF;
        }
    }

    /**
     * How far around the camera particles spawn and are drawn, as a multiple of the classic (Near)
     * distance. The weather and the ambient particles each have their own.
     */
    public enum SpawnDistance {
        NEAR(1.0f),
        MEDIUM(1.4f),
        FAR(1.8f),
        VERY_FAR(2.4f);

        public final float radius;

        SpawnDistance(float radius) {
            this.radius = radius;
        }
    }

    /**
     * Beyond Near: Spread keeps the number of particles and spreads them over the larger area;
     * Fill keeps Near's density, so the count (and the cap) grows with the area.
     */
    public enum DistanceFill { SPREAD, FILL }

    public enum PrecipitationLook { VANILLA, VANILLA_PLUS, LITELIGHTS }

    /**
     * How the haze puffs (rain and snow mist, dust clouds, Nether ash haze, End mist) are drawn:
     * soft 3D puffs, one low-resolution volume of mist drawn with the fog, or the flat camera-facing
     * sprites they were before 0.9.7 (DECISIONS fog097).
     */
    public enum MistStyle { PUFFS, FIELD, BILLBOARDS }

    /**
     * How thick LiteLights' own weather is. Single particles (drops, flakes, grains, grit) are
     * multiplied by {@code particles}; what makes the air thick (snow and sand fog, mist and dust
     * clouds) only by {@code thickness}, so Dense is a heavy storm rather than a white-out.
     */
    public enum WeatherDensity {
        LIGHT(1.0f, 1.0f),
        MEDIUM(2.0f, 1.08f),
        HEAVY(3.0f, 1.15f),
        DENSE(4.5f, 1.22f);

        public final float particles;
        public final float thickness;

        WeatherDensity(float particles, float thickness) {
            this.particles = particles;
            this.thickness = thickness;
        }
    }

    public record Weather(
        PrecipitationLook precipitation,
        WeatherDensity density,
        boolean rainMist,
        boolean driftingSand,
        boolean sandstorms,
        boolean stormAtmosphere,
        boolean polarLights,
        boolean meteorNights,
        boolean farFireworks,
        SpawnDistance distance,
        DistanceFill distanceFill,
        boolean rainDrips,
        boolean wallStreaks,
        Glass glass,
        Storms storms,
        MistStyle mistStyle,
        boolean puddles,
        boolean rainbows,
        boolean snowyLeaves,
        VisualSnow visualSnow
    ) {
        public static final Weather DEFAULTS = new Weather(PrecipitationLook.LITELIGHTS, WeatherDensity.MEDIUM, true, true, true, true, true, true,
            true, SpawnDistance.NEAR, DistanceFill.SPREAD, true, true, Glass.DEFAULTS, Storms.DEFAULTS, MistStyle.PUFFS, true, true, true,
            VisualSnow.DEFAULTS);
    }

    public enum SnowyLeavesLook { WHOLE, TOPS }

    /**
     * Visual snowlogging (the snow round): snow LiteLights draws on the land without placing a block.
     * Each item's switch already has the master folded in, so a row reads false while the master is
     * off; {@link #on} is the master itself. The leaves' look is the exception: it is Snowy leaves'
     * own choice since visual-snow-120, which never needed the master.
     */
    public record VisualSnow(
        boolean on,
        boolean blocks,
        boolean drips,
        boolean underTrees,
        boolean underOverhangs,
        SnowyLeavesLook leaves,
        boolean grass,
        boolean moreFlakes
    ) {
        public static final VisualSnow DEFAULTS = new VisualSnow(false, false, false, false, false, SnowyLeavesLook.WHOLE,
            false, false);

        /** The master and the rows as saved: every row but the leaves' look counts only while the master is on. */
        public static VisualSnow of(boolean on, boolean blocks, boolean drips, boolean underTrees, boolean underOverhangs,
                                    SnowyLeavesLook leaves, boolean grass, boolean moreFlakes) {
            return new VisualSnow(on, on && blocks, on && drips, on && underTrees, on && underOverhangs,
                leaves, on && grass, on && moreFlakes);
        }
    }

    /**
     * How thick a storm's fog gets, as a multiple of the fog it had before these settings: Normal
     * is exactly 1, so the default draws what it always did.
     */
    public enum StormFog {
        LIGHT(0.5f),
        NORMAL(1.0f),
        DENSE(2.0f),
        VERY_DENSE(3.5f);

        public final float thickness;

        StormFog(float thickness) {
            this.thickness = thickness;
        }
    }

    /**
     * Lightning in every storm with thunder: flashes inside LiteLights' clouds (and the light they
     * throw on the air and the land), and vanilla's bolts drawn as branching strikes.
     */
    public record Lightning(boolean inClouds, boolean branching) {
        public static final Lightning DEFAULTS = new Lightning(true, true);
    }

    /** One storm type's look: its fog, and whether it brings its large cloud particles. */
    public record Storm(StormFog fog, boolean clouds) {
        public static final Storm DEFAULT = new Storm(StormFog.NORMAL, true);

        float cloudShare() {
            return clouds ? 1.0f : 0.0f;
        }
    }

    /**
     * Each storm type's look. The storm model knows rain, snow and sand, and thunder over each of
     * them; a storm partway between (thunder rolling in) blends the two types' values by the
     * thunder level. When both types agree the value is exact, so the defaults change nothing.
     */
    public record Storms(Lightning lightning, Storm rain, Storm thunderstorm, Storm snow, Storm blizzard, Storm sandstorm, Storm haboob) {
        public static final Storms DEFAULTS = new Storms(Storm.DEFAULT, Storm.DEFAULT, Storm.DEFAULT, Storm.DEFAULT, Storm.DEFAULT,
            Storm.DEFAULT);

        /** The storm types' looks with the default lightning. */
        public Storms(Storm rain, Storm thunderstorm, Storm snow, Storm blizzard, Storm sandstorm, Storm haboob) {
            this(Lightning.DEFAULTS, rain, thunderstorm, snow, blizzard, sandstorm, haboob);
        }

        public float rainFog(float thunder) {
            return LiteMath.lerp(rain.fog.thickness, thunderstorm.fog.thickness, thunder);
        }

        public float snowFog(float thunder) {
            return LiteMath.lerp(snow.fog.thickness, blizzard.fog.thickness, thunder);
        }

        public float sandFog(float thunder) {
            return LiteMath.lerp(sandstorm.fog.thickness, haboob.fog.thickness, thunder);
        }

        /** The share of rain mist puffs kept: 1 with cloud particles on, 0 off. */
        public float rainClouds(float thunder) {
            return LiteMath.lerp(rain.cloudShare(), thunderstorm.cloudShare(), thunder);
        }

        public float snowClouds(float thunder) {
            return LiteMath.lerp(snow.cloudShare(), blizzard.cloudShare(), thunder);
        }

        public float sandClouds(float thunder) {
            return LiteMath.lerp(sandstorm.cloudShare(), haboob.cloudShare(), thunder);
        }
    }

    /** The pixel grid weather on glass snaps to, in texels per block. */
    public enum GlassDetail {
        TEXELS_16(16),
        TEXELS_32(32);

        public final int texelsPerBlock;

        GlassDetail(int texelsPerBlock) {
            this.texelsPerBlock = texelsPerBlock;
        }
    }

    /** Weather on glass: frost and snow, and dust after sandstorms, each with its own switch. */
    public record Glass(boolean enabled, GlassDetail detail, boolean frost, boolean dust) {
        public static final Glass DEFAULTS = new Glass(true, GlassDetail.TEXELS_16, true, true);
    }

    public enum GlowColour { ENCHANT, BLUE, CYAN, GREEN, GOLD, RED, WHITE }

    /**
     * diffusion: 0 a crisp line, 0.5 the original soft glow, 1 twice as soft. wornArmour: also enchanted armour that is worn.
     * hideShimmer: no vanilla glint on what gets an outline. trimColours: trimmed armour glows in its trim's colour.
     */
    public record Outlines(boolean enchantmentOutlines, GlowColour colour, float intensity, int size, float saturation,
                           float diffusion, boolean wornArmour, boolean hideShimmer, boolean trimColours) {
        public static final Outlines DEFAULTS = new Outlines(true, GlowColour.ENCHANT, 1.0f, 10, 0.8f, 0.5f, true, false, true);
    }

    /**
     * The End's switches. Per-dimension switches for modded dimensions live with the config system
     * and are applied by {@code render.frame.DimensionGate}.
     */
    public record Dimensions(
        boolean endHaze,
        boolean endSkyGlow,
        boolean endColorTint,
        boolean endMotes
    ) {
        public static final Dimensions DEFAULTS = new Dimensions(true, true, true, true);
    }
}
