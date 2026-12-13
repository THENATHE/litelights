package com.thenathe.litelights.render.feature.farterrain.land;

import com.thenathe.litelights.api.LiteLightsMod;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.jspecify.annotations.Nullable;

/**
 * Keeps the animated block sprites far land draws moving under Sodium's "Animate Only Visible
 * Textures". With that option on, Sodium animates only the sprites its own visible chunk sections
 * use, and far land reads the block atlas straight from the texture, so far water, lava, magma and
 * the like would hold a still frame whenever no near section shows the same sprite. Each frame far
 * land draws, the animated sprites of the meshes in its draw lists are marked active through
 * Sodium's public sprite API ({@code SpriteUtil.markSpriteActive}), exactly as Sodium marks its own.
 *
 * <p>Only the meshes actually drawn count, so nothing Sodium would rightly leave still is animated.
 * The list is worked out again only when the draw lists are (they are kept while nothing changes)
 * or when the atlas is stitched again. Without Sodium nothing here runs, and the Sodium class is
 * never loaded: vanilla animates every sprite anyway. Render thread only.
 */
final class AnimatedFarSprites {
    private static final boolean SODIUM = FabricLoader.getInstance().isModLoaded("sodium");

    /** The appearance ids of the meshes in this frame's draw lists. */
    private final IntOpenHashSet drawnIds = new IntOpenHashSet();
    /** The animated sprites among them, marked each frame far land draws. */
    private final List<TextureAtlasSprite> toMark = new ArrayList<>();
    private boolean listStale = true;
    private int atlasGeneration = -1;
    private boolean failed;
    private long marks;

    /** Whether there is anything to do here at all: Sodium is installed and its API answered. */
    static boolean wanted() {
        return SODIUM;
    }

    /** The draw lists are being made again: forget the ids of the meshes in the old ones. */
    void listsCleared() {
        drawnIds.clear();
        listStale = true;
    }

    /** A mesh's appearances, as it goes into the draw lists. */
    void meshDrawn(int @Nullable [] appearanceIds) {
        if (appearanceIds == null) {
            return;
        }
        for (int id : appearanceIds) {
            drawnIds.add(id);
        }
    }

    /**
     * Marks the drawn animated sprites active for Sodium. Called once a frame far land draws; the
     * list is rebuilt only after the draw lists or the atlas changed.
     */
    void markDrawn(FarAppearances appearances, TextureAtlas atlas, int currentAtlasGeneration) {
        if (!SODIUM || failed) {
            return;
        }
        try {
            if (listStale || currentAtlasGeneration != atlasGeneration) {
                rebuild(appearances, atlas);
                atlasGeneration = currentAtlasGeneration;
                listStale = false;
            }
            for (int i = 0, count = toMark.size(); i < count; i++) {
                SodiumSprites.markActive(toMark.get(i));
            }
            marks += toMark.size();
        } catch (LinkageError | RuntimeException problem) {
            // A Sodium whose sprite API isn't what LiteLights was built against: leave the
            // animation to Sodium for the rest of the session rather than fail far land.
            failed = true;
            LiteLightsMod.LOG.warn("LiteLights: couldn't mark far land's animated textures for Sodium; they may stand still far away", problem);
        }
    }

    private void rebuild(FarAppearances appearances, TextureAtlas atlas) {
        toMark.clear();
        var ids = drawnIds.iterator();
        while (ids.hasNext()) {
            FarAppearances.Appearance appearance = appearances.appearance(ids.nextInt());
            if (appearance == null) {
                continue;
            }
            TextureAtlasSprite sprite = atlas.getSprite(appearance.sprite());
            if (SodiumSprites.animated(sprite) && !toMark.contains(sprite)) {
                toMark.add(sprite);
            }
        }
    }

    /** For the QA probe: how many sprites are marked each frame, and how many marks so far. */
    String describe() {
        return SODIUM ? (failed ? "failed" : toMark.size() + " animated of " + drawnIds.size() + " drawn appearances, " + marks + " marks")
            : "no Sodium";
    }

    /** Every distinct appearance id in a mesh's quads (lights carry none), or null for none. */
    static int @Nullable [] appearanceIds(FarMesh mesh) {
        if (!SODIUM || mesh.isEmpty()) {
            return null;
        }
        IntOpenHashSet ids = new IntOpenHashSet();
        int[] quads = mesh.quads();
        int end = mesh.firstQuad()[FarMesh.LIGHTS];
        for (int quad = 0; quad < end; quad++) {
            int appearance = FarQuad.appearance(quads, quad * FarQuad.INTS);
            if (appearance != 0) {
                ids.add(appearance);
            }
        }
        return ids.isEmpty() ? null : ids.toIntArray();
    }

    /** The only class that names Sodium; loaded the first time far land marks a sprite with Sodium installed. */
    private static final class SodiumSprites {
        static void markActive(TextureAtlasSprite sprite) {
            net.caffeinemc.mods.sodium.api.texture.SpriteUtil.INSTANCE.markSpriteActive(sprite);
        }

        static boolean animated(TextureAtlasSprite sprite) {
            return net.caffeinemc.mods.sodium.api.texture.SpriteUtil.INSTANCE.hasAnimation(sprite);
        }
    }
}
