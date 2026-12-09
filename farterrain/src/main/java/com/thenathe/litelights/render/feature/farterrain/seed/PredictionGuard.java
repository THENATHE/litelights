package com.thenathe.litelights.render.feature.farterrain.seed;

import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;

/**
 * Keeps features placed on predicted land away from the real world. In single player predicted
 * land answers {@code getLevel()} and {@code getServer()} with the integrated server's own (some
 * mods' feature code asks for them on every placement); while a LiteLights worker is placing
 * features, the paths from that level to real chunks, saved data and entities refuse instead of
 * loading, generating or changing anything ({@code mixin/farterrain/*Guard*}). The refusal is an
 * exception, so the feature that asked is left out and named, as any feature that fails is.
 */
public final class PredictionGuard {
    private static final ThreadLocal<boolean[]> PLACING = ThreadLocal.withInitial(() -> new boolean[1]);
    /** Threads placing now: the guarded paths look no further while this is 0. */
    private static final AtomicInteger PLACERS = new AtomicInteger();

    private PredictionGuard() {
    }

    /** What the real world answers a feature on predicted land with. */
    public static final class Refused extends RuntimeException {
        Refused(String what) {
            super("predicted land may not use the real world: " + what);
        }
    }

    /** From here until {@link #placed}, on this thread, the real world refuses. */
    static void placing() {
        boolean[] flag = PLACING.get();
        if (!flag[0]) {
            flag[0] = true;
            PLACERS.incrementAndGet();
        }
    }

    static void placed() {
        boolean[] flag = PLACING.get();
        if (flag[0]) {
            flag[0] = false;
            PLACERS.decrementAndGet();
        }
    }

    /**
     * Whether the guard is in place on this level. Its injections are optional, so another mod
     * reshaping those methods can't stop the game; this asks the two most likely to be reshaped
     * with calls that change nothing even if they aren't refused (a loaded chunk looked up, a block
     * set far over the world's top), on the calling thread.
     */
    static boolean holds(ServerLevel level) {
        boolean wasPlacing = PLACING.get()[0];
        placing();
        try {
            try {
                level.getChunkSource().getChunkNow(0, 0);
                return false;
            } catch (Refused expected) {
                // Refused, as it should be.
            }
            try {
                level.setBlock(new BlockPos(0, level.getMaxY() + 1024, 0), Blocks.AIR.defaultBlockState(), 0, 0);
                return false;
            } catch (Refused expected) {
                return true;
            }
        } finally {
            if (!wasPlacing) {
                placed();
            }
        }
    }

    /** Called first by every guarded path into the real world; throws on a placing thread. */
    public static void refuse(String what) {
        if (PLACERS.get() > 0 && PLACING.get()[0]) {
            throw new Refused(what);
        }
    }
}
