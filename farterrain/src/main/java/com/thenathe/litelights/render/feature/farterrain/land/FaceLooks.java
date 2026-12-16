package com.thenathe.litelights.render.feature.farterrain.land;

/** How a block's faces look, by palette id: what the mesher needs beyond {@link BlockKinds}. */
public interface FaceLooks extends BlockKinds {
    /**
     * The appearance (a sprite of the block atlas, FarAppearances) of one face, 1 to 65535, or of
     * a plant's cards ({@link FarQuad#CARD}).
     */
    int appearance(int state, int face);

    /** The face's tint in this biome, 0xRRGGBB; 0xFFFFFF for none. */
    int tint(int state, int face, int biome);

    /** How the block is drawn at full detail (level 0). */
    FarShape shape(int state);

    /** The light the block gives off, 0 to 15. */
    int lightEmission(int state);

    /** The colour of that light far away, 0xRRGGBB. */
    int lightColour(int state);

    /**
     * Whether the block's top is drawn with far water, as ice over water (FarAppearances.FLAG_ICE):
     * its appearance carries the flag and its tint is the biome's water colour.
     */
    default boolean iceTop(int state) {
        return false;
    }

    /**
     * Whether the block's sides may take its top's look where a slope goes on in it (Grass on all
     * sides): a grass block, mycelium or podzol with no snow on it.
     */
    default boolean grassy(int state) {
        return false;
    }

    /**
     * Whether the block is a thin cover (a snow layer or a carpet) that the store folds onto the
     * solid block under it ({@link Covers}): its voxel then stands for that block with the cover on top.
     */
    default boolean cover(int state) {
        return false;
    }

    /** The layers of snow a snow layer block holds, an eighth of a block each, 1 to 7; 0 for anything else. */
    default int snowLayers(int state) {
        return 0;
    }
}
