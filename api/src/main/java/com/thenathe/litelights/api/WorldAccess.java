package com.thenathe.litelights.api;

import java.util.OptionalLong;
import org.jspecify.annotations.Nullable;

/** The world the player is in. */
public interface WorldAccess {
    /** The world and dimension the player is in now, or null outside a world. Client thread. */
    @Nullable WorldIdentity current();

    /**
     * The world's hashed seed as vanilla makes it (BiomeManager.obfuscateSeed), when this client can know it: in single
     * player, or on a server whose seed it has learnt ({@link #learnSeed}). 26.4's servers no longer send it. Client thread.
     */
    OptionalLong seedHash();

    /** The seed of the server the player is on, as the server itself gave it (the seed helper's reply). Client thread. */
    void learnSeed(long seed);
}
