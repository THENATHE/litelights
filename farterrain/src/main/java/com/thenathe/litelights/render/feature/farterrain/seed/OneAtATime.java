package com.thenathe.litelights.render.feature.farterrain.seed;

import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.levelgen.placement.PlacedFeature;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * The world-generation work predicted land runs on several workers that isn't safe to run side by
 * side (seedgen-techniques, feature item 2): the game's structures keep shared state in their
 * pieces, so their layout and building go one at a time across all workers, unless C2ME is loaded,
 * which makes the game's own structure code safe on several threads. Structures and features
 * whose code is a mod's go one at a time either way, since nothing vouches for them. The game's
 * own features stay parallel, as they always were.
 */
final class OneAtATime {
    private static final ReentrantLock LOCK = new ReentrantLock();
    private static final boolean C2ME = loaded("c2me");

    private OneAtATime() {
    }

    private static boolean loaded(String mod) {
        try {
            return FabricLoader.getInstance().isModLoaded(mod);
        } catch (RuntimeException | LinkageError noLoader) {
            // Unit tests run without a loaded game: no C2ME there.
            return false;
        }
    }

    private static boolean games(Object code) {
        return code.getClass().getName().startsWith("net.minecraft.");
    }

    /** Whether this structure's layout and pieces wait their turn. */
    static boolean waits(Structure structure) {
        return !C2ME || !games(structure);
    }

    /** Whether this feature waits its turn: only a mod's feature code does. */
    static boolean waits(PlacedFeature feature) {
        return !games(feature.feature().value());
    }

    /** The work's answer, worked out after any other worker's waiting work if {@code waits}. */
    static <T> T get(boolean waits, Supplier<T> work) {
        if (!waits) {
            return work.get();
        }
        LOCK.lock();
        try {
            return work.get();
        } finally {
            LOCK.unlock();
        }
    }

    /** Runs the work, after any other worker's waiting work if {@code waits}. */
    static void run(boolean waits, Runnable work) {
        get(waits, () -> {
            work.run();
            return null;
        });
    }
}
