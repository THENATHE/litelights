package com.thenathe.litelights.render.feature.particles;

import com.thenathe.litelights.LiteLightsClient;
import com.thenathe.litelights.config.Feature;
import com.thenathe.litelights.mixin.particles.FallingParticlesLeavesBlockAccessor;
import com.thenathe.litelights.render.RenderSettings;
import com.thenathe.litelights.render.api.RenderFeature;
import com.thenathe.litelights.render.api.RenderFeatureStatus;
import com.thenathe.litelights.render.feature.vegetation.LeafColours;
import com.thenathe.litelights.render.frame.FrameClock;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.DoubleAdder;
import java.util.concurrent.atomic.LongAdder;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.ParticleUtils;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingParticlesLeavesBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Falling leaves on LiteLights' wind (Particles page, {@code particles.falling_leaves}).
 *
 * <p>The leaves are vanilla's own falling-leaf particles, so they look exactly like the ones vanilla
 * drops from oak, birch, cherry and the rest. Three things change while the row is on:
 * <ul>
 *   <li>leaf blocks that drop none of their own (vanilla's spruce, and modded leaves built on
 *   vanilla's plain leaves) drop tinted leaves in their own colour, as often as oak does;</li>
 *   <li>in wind and gusts more leaves let go, from every leaf block ({@link LeafWind#release});</li>
 *   <li>every falling leaf, vanilla's included, drifts with the wind ({@code FallingParticleMixin}):
 *   nearly straight down on a calm day, carried sideways in a storm's gusts, and cherry petals,
 *   which vanilla sends off one fixed way, follow the wind's heading instead.</li>
 * </ul>
 * The extra leaves follow LiteLights' particle amount (Sparse drops 40 % of them, Off none) and at
 * most {@link #MOST_EXTRA_PER_TICK} are added a tick, so a storm over a cherry grove can't flood
 * vanilla's particle engine. With Falling Leaves (the mod) installed, its leaves are left to it.
 *
 * <p>The client tick sets the wind; vanilla's block animation and particle ticks call in through
 * the mixins, and mods that tick particles off the client thread (AsyncParticles, Particle Core's
 * parallel ticking) call them from their own threads, several at once. So the tick's wind is
 * published whole in one {@link Gusts}, the tick's allowance of extra leaves is atomic, every call
 * works in its own variables and random, and {@link #afterLeavesTick} never throws: an animation
 * tick hook that throws makes AsyncParticles turn its threaded animation tick off for every mod.
 */
public final class FallingLeaves {
    public static final String FEATURE = "particles.falling_leaves";
    private static final String FALLING_LEAVES_MOD = "fallingleaves";
    private static final String FALLING_LEAVES_NAME = "Falling Leaves";
    /** How often leaves without falling leaves of their own drop one: oak's chance per animation tick. */
    static final float OWN_LEAF_CHANCE = 0.01f;
    /** LiteLights adds at most this many leaves a tick at Full. */
    static final int MOST_EXTRA_PER_TICK = 4;

    private static final boolean HANDLED_ELSEWHERE = FabricLoader.getInstance().isModLoaded(FALLING_LEAVES_MOD);
    /** Whether a leaves class animates with LeavesBlock's own animateTick, and so drops no falling leaves of its own. */
    private static final ClassValue<Boolean> PLAIN_LEAVES = new ClassValue<>() {
        @Override
        protected Boolean computeValue(Class<?> type) {
            try {
                return type.getMethod("animateTick", BlockState.class, Level.class, BlockPos.class, RandomSource.class)
                    .getDeclaringClass() == LeavesBlock.class;
            } catch (NoSuchMethodException unexpected) {
                return false;
            }
        }
    };

    /**
     * This tick's wind and amount, or null while falling leaves are off. Replaced whole each tick,
     * so a thread ticking particles never sees one tick's wind with another's heading.
     *
     * @param flowCos the wind's heading less vanilla's middle cherry flow direction (30 degrees), as a rotation
     */
    private record Gusts(float windX, float windZ, float strength, double flowCos, double flowSin, float amountScale) {
    }

    private static volatile Gusts gusts;
    /** Extra leaves still allowed this tick, taken from whichever thread runs the animation tick. */
    private static final AtomicInteger EXTRA_LEFT = new AtomicInteger();
    /** Set after a leaf tick threw: the extra leaves stay off until the game restarts, and it is logged once. */
    private static volatile boolean broken;
    /** QA pictures: the leaves' wind strength (0 calm to 1 the strongest storm) in place of the world's, or negative for the world's. */
    private static volatile float strengthForQa = -1.0f;

    // QA readings: leaves added and particles steered since the last reset, and the time spent.
    private static final LongAdder LEAVES_ADDED = new LongAdder();
    private static final LongAdder LEAVES_STEERED = new LongAdder();
    private static final LongAdder NANOS = new LongAdder();
    private static final DoubleAdder CARRIED_BLOCKS = new DoubleAdder();

    private FallingLeaves() {
    }

    /** Called once from ParticleSystem.register. */
    static void register() {
        if (HANDLED_ELSEWHERE) {
            Feature.of(FEATURE).markHandledBy(FALLING_LEAVES_NAME);
        }
    }

    /** Each client tick, after the surroundings are worked out: this tick's wind and settings. */
    static void update(Surroundings surroundings, RenderSettings.ParticleDensity amount) {
        boolean active = !HANDLED_ELSEWHERE && amount != RenderSettings.ParticleDensity.OFF && surroundings.effectsAllowed
            && surroundings.settings.particles().fallingLeaves() && RenderFeatureStatus.mayRun(RenderFeature.PARTICLES);
        if (!active) {
            stop();
            return;
        }
        float windX = surroundings.wind[0];
        float windZ = surroundings.wind[1];
        float forced = strengthForQa;
        if (forced >= 0.0f) {
            float speed = (float) Math.sqrt(windX * windX + windZ * windZ);
            float wanted = LeafWind.CALM + forced * (LeafWind.STORM - LeafWind.CALM);
            windX *= wanted / Math.max(speed, 1.0e-6f);
            windZ *= wanted / Math.max(speed, 1.0e-6f);
        }
        blow(windX, windZ, ParticleBudget.spawnScale(amount));
    }

    /** Starts a tick of falling leaves on this wind, with the particle amount's spawn scale. */
    static void blow(float windX, float windZ, float amountScale) {
        double turn = Math.atan2(windZ, windX) - Math.toRadians(30.0);
        EXTRA_LEFT.set(Math.round(MOST_EXTRA_PER_TICK * amountScale));
        gusts = new Gusts(windX, windZ, LeafWind.strength(windX, windZ), Math.cos(turn), Math.sin(turn), amountScale);
    }

    /** Nothing this stream draws is on, or there is no world: vanilla's leaves are left alone. */
    static void stop() {
        gusts = null;
        EXTRA_LEFT.set(0);
    }

    /** Takes one of this tick's extra leaves, if any are left; safe from any thread. */
    static boolean takeExtraLeaf() {
        return EXTRA_LEFT.getAndUpdate(left -> Math.max(0, left - 1)) > 0;
    }

    /**
     * The end of a leaf block's animation tick (LeavesBlockMixin), which vanilla calls for random
     * blocks near the player: may drop one more falling leaf. {@code random} is the animation
     * tick's own, which vanilla keeps per thread.
     */
    public static void afterLeavesTick(LeavesBlock block, BlockState state, Level level, BlockPos pos, RandomSource random) {
        Gusts wind = gusts;
        if (wind == null || broken || EXTRA_LEFT.get() <= 0) {
            return;
        }
        long started = System.nanoTime();
        try {
            dropInWind(wind, block, state, level, pos, random);
        } catch (RuntimeException error) {
            broken = true;
            LiteLightsClient.LOG.error("Falling leaves failed; LiteLights adds no more leaves until the game restarts", error);
        }
        NANOS.add(System.nanoTime() - started);
    }

    private static void dropInWind(Gusts wind, LeavesBlock block, BlockState state, Level level, BlockPos pos, RandomSource random) {
        float gust = LeafWind.gust(pos.getX() + 0.5, pos.getZ() + 0.5, FrameClock.animationSeconds());
        float release = LeafWind.release(wind.strength(), gust);
        float chance;
        if (block instanceof FallingParticlesLeavesBlock dropping) {
            // Vanilla already dropped its share; only the wind's extra is added.
            chance = ((FallingParticlesLeavesBlockAccessor) dropping).litelights$leafParticleChance() * (release - 1.0f);
        } else if (PLAIN_LEAVES.get(block.getClass())) {
            chance = OWN_LEAF_CHANCE * release;
        } else {
            chance = 0.0f;
        }
        if (random.nextFloat() >= chance * wind.amountScale() || !openBelow(level, pos) || !takeExtraLeaf()) {
            return;
        }
        LEAVES_ADDED.increment();
        if (block instanceof FallingParticlesLeavesBlock dropping) {
            ((FallingParticlesLeavesBlockAccessor) dropping).litelights$spawnFallingLeavesParticle(level, pos, random);
        } else {
            ColorParticleOption leaf = ColorParticleOption.create(ParticleTypes.TINTED_LEAVES, ownLeafColour(state, level, pos));
            ParticleUtils.spawnParticleBelow(level, pos, random, leaf);
        }
    }

    /**
     * For QA pictures: blow the falling leaves' wind at this strength (0 calm to 1 the strongest
     * storm) whatever the weather, so a windy day can be pictured without the storm's rain and fog;
     * negative gives the world's wind back.
     */
    public static void setStrengthForQa(float strength) {
        strengthForQa = strength;
    }

    /** Whether falling leaves are steered by the wind this tick. */
    public static boolean steering() {
        return gusts != null;
    }

    /**
     * Turns a falling leaf's move for this tick into one on the wind, returned as a new x, y, z
     * array. {@code flowsAway} is vanilla's cherry petals' fixed drift, which turns to the wind's
     * heading; the wind then carries the leaf by its share of the wind at the leaf's place, once it
     * has dropped clear of its canopy ({@code ageTicks}, see {@link LeafWind#lettingGo}). With the
     * leaves off since {@link #steering} was asked, the move comes back as it was.
     */
    public static double[] steer(double x, double z, double moveX, double moveY, double moveZ, boolean flowsAway, int ageTicks) {
        Gusts wind = gusts;
        if (wind == null) {
            return new double[] {moveX, moveY, moveZ};
        }
        long started = System.nanoTime();
        if (flowsAway) {
            double turnedX = moveX * wind.flowCos() - moveZ * wind.flowSin();
            moveZ = moveX * wind.flowSin() + moveZ * wind.flowCos();
            moveX = turnedX;
        }
        float gust = LeafWind.gust(x, z, FrameClock.animationSeconds());
        float carry = LeafWind.carry(wind.strength(), gust) * LeafWind.lettingGo(ageTicks);
        double[] steered = {
            moveX + wind.windX() * carry,
            moveY + LeafWind.lift(wind.strength(), gust, moveY) * LeafWind.lettingGo(ageTicks),
            moveZ + wind.windZ() * carry
        };
        LEAVES_STEERED.increment();
        CARRIED_BLOCKS.add(Math.sqrt(wind.windX() * wind.windX() + wind.windZ() * wind.windZ()) * carry);
        NANOS.add(System.nanoTime() - started);
        return steered;
    }

    /** The colour a leaf block without falling leaves of its own drops them in: its tint, or its texture's colour if it has none. */
    private static int ownLeafColour(BlockState state, Level level, BlockPos pos) {
        int tint = level.getClientLeafTintColor(pos);
        if (tint != -1 || !(level instanceof ClientLevel clientLevel)) {
            return tint;
        }
        return LeafColours.leaves(state, clientLevel, pos);
    }

    /** Vanilla's rule: a leaf only falls if the block below doesn't close the leaves' underside. */
    private static boolean openBelow(Level level, BlockPos pos) {
        BlockPos belowPos = pos.below();
        BlockState below = level.getBlockState(belowPos);
        return !Block.isFaceFull(below.getCollisionShape(level, belowPos), Direction.UP);
    }

    /**
     * QA: leaves added, leaf moves steered, the milliseconds spent and the blocks the wind carried
     * the leaves on average per move, since the last call, which resets them.
     */
    public static double[] takeReadings() {
        long steered = LEAVES_STEERED.sumThenReset();
        double carried = CARRIED_BLOCKS.sumThenReset();
        return new double[] {LEAVES_ADDED.sumThenReset(), steered, NANOS.sumThenReset() / 1.0e6, steered == 0 ? 0.0 : carried / steered};
    }
}
