package com.thenathe.litelights.render.compat;

import com.thenathe.litelights.LiteLightsClient;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Block spaces that Joinery shares between several small blocks, for the shadow casters. The world
 * stores one block of such a space, the host; Joinery keeps the others, and any piece, the host
 * included, may stand away from its normal place (four fence posts in the corners of one space are
 * a host moved into one corner and three pieces in the others).
 *
 * <p>Optional: without Joinery 0.2.0 or later ({@link JoineryVersion}) nothing here does anything,
 * and {@link JoineryPieces}, the one class that names Joinery, is never loaded. Should a call into
 * Joinery fail, that is logged once and Joinery isn't asked again: from then on everything goes as
 * without it. This only changes what casts a shadow; nothing in the world is touched.
 */
public final class SharedSpaces {
    /** What Joinery is asked; {@link JoineryPieces} in the game, something simpler in the tests. */
    interface Lookup {
        /** Hands every piece of the space to {@code visitor}, the host first; returns how many, 0 for an ordinary block. */
        int forEachPiece(Level level, BlockPos pos, BlockState host, PieceVisitor visitor);
    }

    /** One piece of a shared space: its block and how far it stands from its normal place, in blocks. */
    @FunctionalInterface
    public interface PieceVisitor {
        void piece(BlockState state, float x, float y, float z);
    }

    private static volatile @Nullable SharedSpaces instance;

    private final @Nullable Lookup lookup;
    private volatile boolean active;

    SharedSpaces(@Nullable Lookup lookup) {
        this.lookup = lookup;
        this.active = lookup != null;
    }

    public static SharedSpaces get() {
        SharedSpaces spaces = instance;
        if (spaces == null) {
            spaces = create();
            instance = spaces;
        }
        return spaces;
    }

    private static synchronized SharedSpaces create() {
        if (instance != null) {
            return instance;
        }
        if (!JoineryVersion.supported()) {
            return new SharedSpaces(null);
        }
        try {
            SharedSpaces spaces = new SharedSpaces(JoineryPieces.create());
            LiteLightsClient.LOG.info("Shadows take the pieces of Joinery {}'s shared block spaces",
                JoineryVersion.installedName().orElse("?"));
            return spaces;
        } catch (LinkageError changedApi) {
            LiteLightsClient.LOG.warn("Joinery's API isn't as LiteLights knows it ({}); its shared block spaces cast only their host's shadow",
                changedApi.toString());
            return new SharedSpaces(null);
        }
    }

    /** Whether Joinery is there to be asked: installed, new enough, and no call into it has failed. */
    public boolean active() {
        return active;
    }

    /**
     * Every piece of the space at {@code pos}, from any thread. {@code host} is the block there, which a
     * worker takes from its own copy of the section; the level is only handed to Joinery, which
     * reads its own data from it. Returns 0 for an ordinary block, and whenever Joinery isn't asked.
     */
    public int forEachPiece(Level level, BlockPos pos, BlockState host, PieceVisitor visitor) {
        if (!active) {
            return 0;
        }
        try {
            return lookup.forEachPiece(level, pos, host, visitor);
        } catch (RuntimeException | LinkageError failure) {
            switchOff(failure);
            return 0;
        }
    }

    /**
     * Whether a block update that leaves the block as it was should still rebuild its section's
     * casters. Joinery's client says a space changed by updating it to the same block when only its
     * other pieces changed. The block itself decides, not the space: when the last piece goes, the
     * space is an ordinary block again by the time the update comes. Blocks with a block entity
     * (signs, chests), which make almost all other such updates, are never a host, so they are left
     * alone.
     */
    public boolean rebuildsUnchangedBlock(BlockState state) {
        return active && !state.hasBlockEntity();
    }

    private synchronized void switchOff(Throwable failure) {
        if (!active) {
            return;
        }
        active = false;
        LiteLightsClient.LOG.warn("Asking Joinery for a shared block space failed; its spaces cast only their host's shadow from now on", failure);
    }
}
