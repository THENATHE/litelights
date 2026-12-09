package com.thenathe.litelights.render.feature.particles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.QuadParticleFeatureRenderer;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import org.junit.jupiter.api.Test;

/**
 * Fire's decals in vanilla's feature renderer (DecalSubmits): soot before the veins, and no particle
 * group beyond the one the veins need, so a mod that draws extra particles at the end of every
 * particle group (AsyncParticles) draws them no more often than without fire.
 */
class DecalSubmitsTest {
    @Test
    void decalsAddOneSolidGroupAndNoTranslucentOne() {
        for (boolean improvedTransparency : new boolean[] {false, true}) {
            SubmitNodeStorage storage = new SubmitNodeStorage();
            storage.setUseImprovedTransparency(improvedTransparency);
            // Vanilla's own particles and LiteLights' slices, in order 0 as always.
            storage.submitQuadParticleGroup(new QuadParticleRenderState());
            DecalSubmits.submit(storage, decalBatch(), decalBatch());

            String with = improvedTransparency ? " with Improved Transparency" : "";
            assertEquals(2, ordersWithParticles(storage, collection -> collection.solid), "solid groups" + with);
            assertEquals(1, ordersWithParticles(storage, collection -> collection.afterTerrain), "translucent groups" + with);
        }
    }

    @Test
    void sootGoesBeforeTheVeins() {
        SubmitNodeStorage storage = new SubmitNodeStorage();
        ParticleBatch soot = decalBatch();
        ParticleBatch veins = decalBatch();
        DecalSubmits.submit(storage, soot, veins);

        List<Object> drawn = new ArrayList<>();
        for (SubmitNodeCollection collection : storage.getSubmitsPerOrder().values()) {
            collection.solid.sortInto((submit, strictlyOrdered) -> drawn.add(((QuadParticleFeatureRenderer.Submit) submit).particles()));
        }
        assertEquals(List.of(soot, veins), drawn);
    }

    @Test
    void noDecalsNoGroups() {
        SubmitNodeStorage storage = new SubmitNodeStorage();
        DecalSubmits.submit(storage, new ParticleBatch(), new ParticleBatch());
        assertTrue(storage.getSubmitsPerOrder().isEmpty());
    }

    /** A batch with one quad in it, so it counts as not empty. */
    private static ParticleBatch decalBatch() {
        ParticleBatch batch = new ParticleBatch();
        batch.add(SingleQuadParticle.Layer.OPAQUE, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f, 0.0f, 1.0f, -1, 0xF000F0);
        return batch;
    }

    /** How many submit orders hold particles in the given phase: each is a particle group vanilla draws. */
    private static int ordersWithParticles(SubmitNodeStorage storage, Function<SubmitNodeCollection, FeatureRenderPhase<? super SubmitNode>> phase) {
        int orders = 0;
        for (SubmitNodeCollection collection : storage.getSubmitsPerOrder().values()) {
            boolean[] particles = {false};
            phase.apply(collection).sortInto((submit, strictlyOrdered) -> particles[0] |= submit instanceof QuadParticleFeatureRenderer.Submit);
            if (particles[0]) {
                orders++;
            }
        }
        return orders;
    }
}
