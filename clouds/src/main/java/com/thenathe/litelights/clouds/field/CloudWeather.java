package com.thenathe.litelights.clouds.field;

/**
 * The rain and thunder the clouds follow, and the rain and thunder shown under them. Vanilla turns
 * its rain on or off in five seconds (0.01 a tick), far too fast for a sky to cloud over, so the
 * two meet in the middle:
 * <ul>
 *   <li><b>the clouds</b> ({@link #rain}, {@link #thunder}) follow vanilla's levels at a pace a sky
 *   can: a deck closes in about 35 seconds and breaks up over two minutes once the rain stops;
 *   thunderheads take two minutes to build (faster, and towers rose five blocks a tick and anvils
 *   swept through the sky) and three to fall away;</li>
 *   <li><b>what is shown</b> ({@link #shownRain}, {@link #shownThunder}: LiteLights' rain, snow and
 *   mist, the sky's and the land's darkening, the rain's sound) waits for its clouds: the first
 *   drops fall once the deck is well on its way, under a sky already darkening, and full rain
 *   needs a closed deck. When the rain stops it fades over about fifteen seconds while the
 *   clouds linger. The server's own rain is never touched.</li>
 * </ul>
 * Where LiteLights can see the weather coming (single player, where the game's own server runs
 * beside it), a forecast lets the clouds start early, so the deck is closed by the time the rain
 * begins and the rain eases in at once.
 *
 * <p>Where a seasons mod gives each player only a share of the rain (Almanac), the world's own rain
 * and thunder go through the same pace beside the player's ({@link #shownWorldRain}), so weather
 * worked out from the world's levels (a sandstorm, snow gathering on leaves) comes and goes with
 * the clouds too. Without one the two are the same.
 *
 * <p>Without Almanac (1.3.3, the owner: "when almanac is not installed, rain transition needs to be
 * faster") the levels follow a quicker pace, {@link Pace#QUICK}: the deck closes about as fast as
 * vanilla's own rain comes in, so the sky is the rain sky by the time the rain is at full strength,
 * and clears over ten seconds. With Almanac the sky keeps {@link Pace#SKY}, the pace above.
 *
 * <p>The levels jump straight to vanilla's on the first tick in a world, so a player joining in the
 * rain is under cloud, in the rain, at once. Call {@link #tick} once a game tick; read the levels
 * from any thread after.
 */
public final class CloudWeather {
    /** Per tick, the most the clouds' levels move toward vanilla's (and the forecast's). */
    static final float RAIN_IN = 1.0f / 700.0f;
    static final float RAIN_OUT = 1.0f / 2_400.0f;
    static final float THUNDER_IN = 1.0f / 2_400.0f;
    static final float THUNDER_OUT = 1.0f / 3_600.0f;
    /**
     * Per tick, how fast the thunderheads build once a real bolt has struck before them (on a server,
     * where no forecast says the storm is coming): about 45 seconds from nothing.
     */
    static final float THUNDER_HURRIED = 1.0f / 900.0f;
    /** Per tick, the most the shown levels move toward theirs. */
    static final float SHOWN_IN = 1.0f / 200.0f;
    static final float SHOWN_OUT = 1.0f / 300.0f;
    /** The deck's level at which rain starts to show, and at which it may show in full. */
    static final float RAIN_FROM = 0.4f;
    static final float RAIN_FULL = 0.9f;
    /** The same for thunder and the thunderheads. */
    static final float THUNDER_FROM = 0.2f;
    static final float THUNDER_FULL = 0.6f;
    /**
     * How long before the forecast rain the clouds start closing, in ticks: a little longer than
     * the deck takes, so it is closed when the rain begins.
     */
    public static final int RAIN_LEAD_TICKS = 800;
    /** The same for thunderheads. */
    public static final int THUNDER_LEAD_TICKS = 2_600;

    /**
     * How fast the levels move, per tick, and how far ahead a forecast starts the clouds, in ticks.
     *
     * @param rainIn        the most the deck closes toward vanilla's rain (and the forecast's) in a tick
     * @param rainOut       the most it breaks up in a tick
     * @param thunderIn     the same for the thunderheads building
     * @param thunderOut    and falling away
     * @param thunderHurried how fast the thunderheads build once a real bolt has struck before them
     * @param shownIn       the most the rain and thunder shown rise in a tick
     * @param shownOut      and fall
     * @param rainLeadTicks how long before forecast rain the deck starts closing
     * @param thunderLeadTicks the same for thunderheads
     */
    public record Pace(float rainIn, float rainOut, float thunderIn, float thunderOut, float thunderHurried, float shownIn,
                       float shownOut, int rainLeadTicks, int thunderLeadTicks) {
        /** The sky's own pace (user, 2026-11-25), which Almanac's weather keeps: a deck in about 35 seconds. */
        public static final Pace SKY = new Pace(RAIN_IN, RAIN_OUT, THUNDER_IN, THUNDER_OUT, THUNDER_HURRIED, SHOWN_IN, SHOWN_OUT,
            RAIN_LEAD_TICKS, THUNDER_LEAD_TICKS);
        /** Without Almanac, following vanilla's own rain: see the QUICK_ constants. */
        public static final Pace QUICK = new Pace(QUICK_RAIN_IN, QUICK_RAIN_OUT, QUICK_THUNDER_IN, QUICK_THUNDER_OUT, QUICK_THUNDER_IN,
            QUICK_SHOWN_IN, QUICK_SHOWN_OUT, QUICK_RAIN_LEAD_TICKS, QUICK_THUNDER_LEAD_TICKS);
    }

    /**
     * Without Almanac, per tick: the deck closes in five seconds, as fast as vanilla's own rain comes in (0.01 a tick), and
     * breaks up in ten; the thunderheads build in seven and fall away in fifteen. The rain shown still waits for its deck
     * ({@link #RAIN_FROM}), the first drops about two seconds in, then catches up with vanilla's within three seconds (never
     * past it), and fades out at vanilla's own pace.
     */
    static final float QUICK_RAIN_IN = 1.0f / 100.0f;
    static final float QUICK_RAIN_OUT = 1.0f / 200.0f;
    static final float QUICK_THUNDER_IN = 1.0f / 140.0f;
    static final float QUICK_THUNDER_OUT = 1.0f / 300.0f;
    static final float QUICK_SHOWN_IN = 1.0f / 60.0f;
    static final float QUICK_SHOWN_OUT = 1.0f / 100.0f;
    /** Without Almanac, how long before forecast weather the clouds start, in ticks: a little longer than they take. */
    static final int QUICK_RAIN_LEAD_TICKS = 120;
    static final int QUICK_THUNDER_LEAD_TICKS = 160;

    private volatile Pace pace = Pace.SKY;

    /** The player's own rain and thunder: the clouds overhead, and what is shown where they stand. */
    private final Channel here = new Channel();
    /**
     * The world's own rain and thunder, where a seasons mod gives each player only a share of it
     * (Almanac): the same pace, for weather that blows where nothing falls (a sandstorm) or gathers
     * from the snow falling elsewhere (snowy leaves). Without a seasons mod it is the player's.
     */
    private final Channel world = new Channel();
    private boolean started;

    /**
     * Moves the levels one tick toward vanilla's, with no forecast.
     *
     * @param vanillaRain    the level's rain, 0..1
     * @param vanillaThunder the level's thunder as vanilla shows it (already times the rain), 0..1
     */
    public void tick(float vanillaRain, float vanillaThunder) {
        tick(vanillaRain, vanillaThunder, 0.0f, 0.0f);
    }

    /**
     * Moves the levels one tick toward vanilla's and the forecast, with the world's levels the
     * player's own (no seasons mod sharing the rain out).
     *
     * @param rainDue    how close forecast rain is, 0..1 ({@link #dueness}): the clouds close toward it
     * @param thunderDue how close a forecast thunderstorm is, 0..1
     */
    public void tick(float vanillaRain, float vanillaThunder, float rainDue, float thunderDue) {
        tick(vanillaRain, vanillaThunder, vanillaRain, vanillaThunder, rainDue, thunderDue);
    }

    /**
     * Moves the levels one tick toward vanilla's, the world's and the forecast.
     *
     * @param vanillaRain    the player's rain (their share of the world's, with a seasons mod that shares it out)
     * @param vanillaThunder the player's thunder, already times their rain
     * @param worldRain      the world's own rain, before any share
     * @param worldThunder   the world's own thunder, already times the world's rain
     */
    public void tick(float vanillaRain, float vanillaThunder, float worldRain, float worldThunder, float rainDue, float thunderDue) {
        here.tick(vanillaRain, vanillaThunder, rainDue, thunderDue, started, pace);
        world.tick(worldRain, worldThunder, rainDue, thunderDue, started, pace);
        started = true;
    }

    /**
     * One tick under clouds that are really where the weather is (a weather mod's regional storms,
     * drawn where they are, LiteLights' Dynamic clouds fed from Almanac): the clouds need no pace of
     * their own, since they come and go with their storms, and the weather shown is the weather
     * mod's at the camera, held back only where the cloud over the camera isn't there yet (a storm
     * still closing in). A storm's cloud reaches past its rain, so the cloud comes first and the rain
     * then falls when and where the weather mod says, with no forecast.
     *
     * @param rain         the rain or snow at the camera, as the weather mod gives it (already eased)
     * @param thunder      the thunder there, already times the rain
     * @param worldRain    the storm over the camera whatever falls from it (a sandstorm's strength)
     * @param worldThunder the same for thunder
     * @param cover        how much of the sky straight over the camera holds cloud now, 0..1
     */
    public void tickUnder(float rain, float thunder, float worldRain, float worldThunder, float cover) {
        here.under(rain, thunder, cover);
        world.under(worldRain, worldThunder, cover);
        started = true;
    }

    /**
     * A real lightning bolt struck: the thunderheads, if they are still building, build faster from
     * now until they have caught up with the thunder, so the bolts don't fall from a sky with no
     * storm in it for long. The bolts themselves are the server's and can't wait.
     */
    public void boltStruck() {
        here.hurried = true;
        world.hurried = true;
    }

    /** The pace the levels move at from the next tick: {@link Pace#SKY} until told otherwise. */
    public void use(Pace pace) {
        this.pace = pace;
    }

    public Pace pace() {
        return pace;
    }

    /** Forgets the levels, for a new world or dimension: the next tick takes vanilla's at once. */
    public void reset() {
        started = false;
        here.reset();
        world.reset();
    }

    /** Whether a tick has given it vanilla's levels since it was made or reset. */
    public boolean started() {
        return started;
    }

    /** The clouds' rain level: how far the rain deck has closed, 0..1. */
    public float rain() {
        return here.deck;
    }

    /** The clouds' thunder level: how far the thunderheads have built, 0..1. */
    public float thunder() {
        return here.towers;
    }

    /**
     * The clouds' rain level as it will be in a number of ticks while the deck closes in, if vanilla's rain keeps coming
     * in: for a build that takes a while to make and fade in, so the sky it shows has kept up with the levels by then.
     * While the deck breaks up this is the level now, so no rain falls from a sky already drawn clear.
     */
    public float rainAhead(int ticks) {
        return step(here.deck, Math.max(here.deck, here.rainTarget), pace.rainIn() * ticks, 0.0f);
    }

    /** The same for the thunderheads. */
    public float thunderAhead(int ticks) {
        return step(here.towers, Math.max(here.towers, here.thunderTarget), pace.thunderIn() * ticks, 0.0f);
    }

    /** The rain to show, between the last tick and this one, 0..1. */
    public float shownRain(float partialTick) {
        return here.shownRain(partialTick);
    }

    /** The thunder to show (already times the rain, as vanilla's is), between the last tick and this one. */
    public float shownThunder(float partialTick) {
        return here.shownThunder(partialTick);
    }

    /**
     * The world's rain at the clouds' pace, between the last tick and this one: it rises and falls
     * as the rain shown would under a sky following the world's rain.
     */
    public float shownWorldRain(float partialTick) {
        return world.shownRain(partialTick);
    }

    /** The world's thunder at the clouds' pace (already times the world's rain). */
    public float shownWorldThunder(float partialTick) {
        return world.shownThunder(partialTick);
    }

    /**
     * How close forecast weather is, 0..1: 0 while it is further off than {@code leadTicks}, rising
     * to 1 as it starts.
     *
     * @param ticksUntil ticks until it starts, as the server's weather counts them down
     */
    public static float dueness(int ticksUntil, int leadTicks) {
        if (ticksUntil <= 0) {
            return 1.0f;
        }
        return Math.clamp(1.0f - ticksUntil / (float) leadTicks, 0.0f, 1.0f);
    }

    /** One tick's move of {@code current} toward {@code target}, at most {@code up} rising or {@code down} falling. */
    static float step(float current, float target, float up, float down) {
        if (target > current) {
            return Math.min(target, current + up);
        }
        return Math.max(target, current - down);
    }

    private static float ramp(float level, float from, float full) {
        return (float) FieldMath.smoothstep(from, full, level);
    }

    /**
     * One set of levels at the clouds' pace: a deck and towers following the rain and thunder they
     * are given (and the forecast), and the rain and thunder shown under them.
     */
    private static final class Channel {
        private volatile float deck;
        private volatile float towers;
        private volatile float shownRain;
        private volatile float shownThunder;
        private volatile float previousShownRain;
        private volatile float previousShownThunder;
        /** A bolt struck before the towers stood: they build at the hurried pace until they have caught up. */
        private volatile boolean hurried;
        /**
         * Where the deck and the towers are heading: vanilla's rain and thunder ease in and out over seconds, so while they
         * rise this is a full sky (and while they fall a clear one), or the forecast's if that is more.
         */
        private volatile float rainTarget;
        private volatile float thunderTarget;
        private float lastRain;
        private float lastThunder;

        void tick(float rain, float thunder, float rainDue, float thunderDue, boolean started, Pace pace) {
            float rainTarget = Math.max(rain, rainDue);
            float thunderTarget = Math.max(thunder, thunderDue);
            this.rainTarget = Math.max(heading(rain, lastRain), rainDue);
            this.thunderTarget = Math.max(heading(thunder, lastThunder), thunderDue);
            lastRain = rain;
            lastThunder = thunder;
            if (!started) {
                deck = rainTarget;
                towers = thunderTarget;
                shownRain = rain;
                shownThunder = Math.min(thunder, rain);
                previousShownRain = shownRain;
                previousShownThunder = shownThunder;
                return;
            }
            deck = step(deck, rainTarget, pace.rainIn(), pace.rainOut());
            towers = step(towers, thunderTarget, hurried ? Math.max(pace.thunderHurried(), pace.thunderIn()) : pace.thunderIn(),
                pace.thunderOut());
            hurried &= towers < thunderTarget;
            previousShownRain = shownRain;
            previousShownThunder = shownThunder;
            shownRain = step(shownRain, rain * ramp(deck, RAIN_FROM, RAIN_FULL), pace.shownIn(), pace.shownOut());
            float thunderShows = thunder * ramp(towers, THUNDER_FROM, THUNDER_FULL);
            shownThunder = Math.min(shownRain, step(shownThunder, thunderShows, pace.shownIn(), pace.shownOut()));
        }

        /** Where a level of vanilla's that eases in and out is heading. */
        private static float heading(float level, float last) {
            return level > last ? 1.0f : level < last ? 0.0f : level;
        }

        /** Under clouds that are really there: the levels as given, held back where the cloud overhead isn't there yet. */
        void under(float rain, float thunder, float cover) {
            deck = cover;
            towers = cover;
            rainTarget = cover;
            thunderTarget = cover;
            hurried = false;
            previousShownRain = shownRain;
            previousShownThunder = shownThunder;
            float held = ramp(cover, RAIN_FROM, RAIN_FULL);
            shownRain = rain * held;
            shownThunder = Math.min(shownRain, thunder * held);
        }

        void reset() {
            hurried = false;
            deck = 0.0f;
            towers = 0.0f;
            rainTarget = 0.0f;
            thunderTarget = 0.0f;
            lastRain = 0.0f;
            lastThunder = 0.0f;
            shownRain = 0.0f;
            shownThunder = 0.0f;
            previousShownRain = 0.0f;
            previousShownThunder = 0.0f;
        }

        float shownRain(float partialTick) {
            return previousShownRain + (shownRain - previousShownRain) * partialTick;
        }

        float shownThunder(float partialTick) {
            return previousShownThunder + (shownThunder - previousShownThunder) * partialTick;
        }
    }
}
