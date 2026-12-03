package com.thenathe.litelights.farterrain.api;

import net.minecraft.world.level.block.state.BlockState;

/**
 * Changes a block as far terrain stores it from a chunk: for a block that stands for something
 * else from afar (a mod's block holding snow or lava inside it), or one far terrain should leave
 * out. Called on far terrain's storage thread for every block of every chunk stored, so it must be
 * fast, thread-safe and touch no world.
 */
@FunctionalInterface
public interface BlockRewrite {
    /**
     * The block to store at (x, y, z) in place of {@code state}: {@code state} itself to keep it,
     * another to store that one, air to leave it out.
     */
    BlockState rewrite(BlockState state, int x, int y, int z);
}
