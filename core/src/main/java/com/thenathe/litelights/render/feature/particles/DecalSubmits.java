package com.thenathe.litelights.render.feature.particles;

import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.QuadParticleFeatureRenderer;

/**
 * How fire's decals are handed to vanilla's feature renderer: soot first, the ember veins over it,
 * in as few particle groups as that order allows.
 *
 * <p>Vanilla draws each submit order's particles as a group of their own, once in the solid phase
 * and once in the translucent one (Improved Transparency's included), and draws a group even when
 * none of its layers belongs in that phase. Within one group it draws the layers in identity-hash
 * order, so soot and veins can't share a group and keep their order (fire097). Every extra group is
 * drawn work, and AsyncParticles, which draws the particles it builds on the graphics card at the
 * end of each particle group, would draw them once per group: blended ones visibly twice.
 *
 * <p>So the soot goes in order 0 with every other particle (it writes no depth and lies on a block
 * face, so what is drawn before or after it in that group doesn't change it), and the veins go in
 * order 1, in the solid phase only (their layer is solid, so a translucent group of theirs would be
 * empty). That is one extra solid group on frames with veins, and no extra translucent group.
 */
final class DecalSubmits {
    /** The veins' submit order: after order 0, where the soot is. */
    static final int EMBER_VEIN_ORDER = 1;

    private DecalSubmits() {
    }

    /** Submits this frame's decals; an empty batch adds nothing. */
    static void submit(SubmitNodeCollector collector, ParticleBatch burnMarks, ParticleBatch emberVeins) {
        if (!burnMarks.isEmpty()) {
            collector.submitQuadParticleGroup(burnMarks);
        }
        if (!emberVeins.isEmpty()) {
            OrderedSubmitNodeCollector veinOrder = collector.order(EMBER_VEIN_ORDER);
            if (veinOrder instanceof SubmitNodeCollection collection) {
                collection.solid.submit(new QuadParticleFeatureRenderer.Submit(emberVeins, false));
            } else {
                // Another collector than vanilla's (a mod wrapping it): its own routing, an empty translucent group included.
                veinOrder.submitQuadParticleGroup(emberVeins);
            }
        }
    }
}
