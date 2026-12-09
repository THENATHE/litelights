package com.thenathe.litelights.render.shadow;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.thenathe.litelights.mixin.render.FeatureRenderDispatcherAccessor;
import com.thenathe.litelights.mixin.render.PreparedFrameAccessor;
import com.thenathe.litelights.mixin.render.PreparedGroupAccessor;
import com.thenathe.litelights.render.pipeline.GuardedRenderPass;
import com.thenathe.litelights.render.pipeline.PassLayouts;
import com.thenathe.litelights.render.pipeline.UniformBinder;
import com.thenathe.litelights.render.timing.AbTiming;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollection;
import net.minecraft.client.renderer.SubmitNodeStorage;
import net.minecraft.client.renderer.feature.FeatureFrameContext;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.feature.FeatureRendererMap;
import net.minecraft.client.renderer.feature.FeatureRendererType;
import net.minecraft.client.renderer.feature.GizmoFeatureRenderer;
import net.minecraft.client.renderer.feature.LeashFeatureRenderer;
import net.minecraft.client.renderer.feature.QuadParticleFeatureRenderer;
import net.minecraft.client.renderer.feature.ShapeOutlineFeatureRenderer;
import net.minecraft.client.renderer.feature.TextFeatureRenderer;
import net.minecraft.client.renderer.feature.phase.FeatureRenderPhase;
import net.minecraft.client.renderer.feature.submit.SubmitNode;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.lwjgl.system.MemoryStack;

/**
 * The small shadow map around the player for entities (mobs, the player's own body, item frames,
 * block entities), redrawn every frame. Shaders take the darker of this map and the cached sun map,
 * so the cached map never has to include anything that moves.
 *
 * <p>Entities are not drawn again from scratch: the frame's prepared entity draws are replayed
 * through a {@link ShadowCasterPass}, with the projection swapped for the light's. The entity
 * shaders multiply by the view rotation, so the projection given to them is the light's matrix
 * times the inverse view rotation, which cancels it.
 */
public final class MobShadowMap implements AutoCloseable {
    /** Blocks from the camera that entity shadows reach. */
    public static final double RADIUS = 24.0;
    /** How far casters may sit in front of or behind the camera along the light, in blocks. */
    static final float DEPTH_RADIUS = 192.0f;

    private final int size;
    private final GpuTexture texture;
    private final GpuTextureView view;
    private final GpuBuffer projectionBuffer;
    private final Matrix4f inverseViewRotation = new Matrix4f();
    private final LightSpace space = new LightSpace();
    private final Matrix4f cameraRelative = new Matrix4f();
    private final Matrix4f entityProjection = new Matrix4f();
    private final ShadowCasterPass casterPass = new ShadowCasterPass();
    /**
     * The phases replayed this frame. The same phase object can sit in several fields (with Improved
     * Transparency every translucent field is the one OIT phase), so each is replayed once.
     */
    private final Set<FeatureRenderPhase<?>> replayed = Collections.newSetFromMap(new IdentityHashMap<>());
    /** The map was cleared with nothing drawn into it, so it reads as fully lit wherever it is placed. */
    private boolean clearedEmpty;
    /** Whether last frame's replay drew any caster (QA). */
    private boolean drewCasters;
    private final List<PreparedGroupAccessor> castingGroups = new ArrayList<>();
    /**
     * Kinds of prepared group that never cast a shadow: they draw with particle, text, line and
     * debug shaders, which have no depth-only variant (PipelineVariants.casterVariant), so every one
     * of their draws would be dropped. Kinds drawn with the entity, item or block shaders stay.
     */
    private static final Set<FeatureRendererType<?>> NEVER_CASTS = Set.of(QuadParticleFeatureRenderer.TYPE, TextFeatureRenderer.TYPE,
        ShapeOutlineFeatureRenderer.TYPE, GizmoFeatureRenderer.TYPE, LeashFeatureRenderer.TYPE);
    /** A/B switch: side B replays every prepared group, the kinds that never cast included, as before cpu-121. */
    public static final String REPLAY_ALL = "shadows.mob_replay_all";
    private static volatile boolean recordingForQa;
    private static final Set<String> drawnTypesForQa = ConcurrentHashMap.newKeySet();
    private static final Set<String> replayNotesForQa = ConcurrentHashMap.newKeySet();

    /** A/B switch: side B draws the mob map every frame even with no entity to draw, as 1.1.9 did. */
    public static final String ALWAYS_DRAW = "shadows.mob_map_always";

    public MobShadowMap(int size) {
        this.size = size;
        var device = RenderSystem.getDevice();
        int usage = GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT | GpuTexture.USAGE_COPY_DST;
        texture = device.createTexture("LiteLights mob shadow", usage, GpuFormat.D32_FLOAT, size, size, 1, 1);
        GpuTextureView madeView = null;
        try {
            madeView = device.createTextureView(texture);
            projectionBuffer = device.createBuffer(() -> "LiteLights mob shadow projection",
                GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, RenderSystem.PROJECTION_MATRIX_UBO_SIZE);
        } catch (RuntimeException error) {
            // Nobody gets a half-made map to close, so free what was made before the throw.
            if (madeView != null) {
                madeView.close();
            }
            texture.close();
            throw error;
        }
        view = madeView;
    }

    public int size() {
        return size;
    }

    public double blocksPerTexel() {
        return RADIUS * 2.0 / size;
    }

    public GpuTextureView view() {
        return view;
    }

    /** The camera-relative-to-clip matrix of the last draw, for the LiteFrame block. */
    public Matrix4f cameraRelativeMatrix() {
        return cameraRelative;
    }

    /**
     * Places the map around the camera. Done before the frame's uniforms are written, so the
     * shaders and the replayed draws agree on the matrix.
     */
    public void place(Vector3f light, Vector3d camera, boolean zeroToOneDepth) {
        space.set(light, camera, RADIUS, size, DEPTH_RADIUS, zeroToOneDepth);
        space.cameraRelative(camera.x, camera.y, camera.z, cameraRelative);
    }

    /**
     * Replays the frame's solid and translucent entity draws into the map.
     *
     * <p>The translucent draws are replayed without an OIT stage even with Improved Transparency on:
     * each draw then sets its render type's own pipeline, which every render type has, instead of the
     * OIT stage's pipeline, which only render types built for Improved Transparency have. The map is
     * depth only, so nothing is lost: the caster variants drop the OIT defines either way. Asking for
     * a stage made a modded render type without OIT pipelines (Wakes' wakes) throw inside the pass.
     *
     * @param viewRotation the camera rotation the prepared draws were recorded with
     */
    public void draw(FeatureRenderDispatcher.PreparedFrame frame, Matrix4fc viewRotation, UniformBinder binder) {
        PreparedFrameAccessor accessor = (PreparedFrameAccessor) (Object) frame;
        FeatureFrameContext context = accessor.litelights$context();
        SubmitNodeStorage storage = accessor.litelights$submitNodeStorage();
        if (context == null || storage == null) {
            return;
        }
        boolean replayAll = AbTiming.flipped(REPLAY_ALL);
        collectCastingGroups(accessor, storage, replayAll);
        if (recordingForQa) {
            noteForQa("orders " + storage.getSubmitsPerOrder().size() + ", phases prepared " + accessor.litelights$groupsByPhase().size()
                + ", casting groups " + castingGroups.size());
        }
        boolean anyDraws = !castingGroups.isEmpty();
        if (!anyDraws && clearedEmpty && !AbTiming.flipped(ALWAYS_DRAW)) {
            // Nothing that can cast this frame and the map is already empty: nothing to clear or draw.
            drewCasters = false;
            return;
        }
        clearedEmpty = !anyDraws;
        entityProjection.set(cameraRelative).mul(inverseViewRotation.set(viewRotation).invert());
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer data = Std140Builder.onStack(stack, RenderSystem.PROJECTION_MATRIX_UBO_SIZE).putMat4f(entityProjection).get();
            RenderSystem.getDevice().createCommandEncoder().writeToBuffer(projectionBuffer.slice(), data);
        }

        RenderPassDescriptor.Builder targets = PassLayouts.descriptor(() -> "LiteLights mob shadow", view);
        targets.withAttachment(view, 1.0f);
        RenderPassDescriptor descriptor = targets.build();
        try (RenderPass pass = GuardedRenderPass.open(descriptor)) {
            RenderSystem.bindDefaultUniforms(pass);
            binder.bindForShadowCasters(pass);
            casterPass.start(pass);
            casterPass.lockUniform("Projection", projectionBuffer.slice());
            FeatureRendererMap renderers = ((FeatureRenderDispatcherAccessor) Minecraft.getInstance().gameRenderer.featureRenderDispatcher())
                .litelights$featureRenderers();
            List<SubmitNode> submits = accessor.litelights$allSubmits();
            for (int i = 0; i < castingGroups.size(); i++) {
                PreparedGroupAccessor group = castingGroups.get(i);
                int drawsBefore = casterPass.drawCount();
                group.litelights$execute(context, null, casterPass, renderers, submits);
                if (recordingForQa && casterPass.drawCount() > drawsBefore) {
                    drawnTypesForQa.add(group.litelights$featureType().toString());
                    describeForQa(group, submits);
                }
            }
            drewCasters = casterPass.drewAnything();
        } finally {
            castingGroups.clear();
            replayed.clear();
        }
    }

    /**
     * The prepared groups of the phases the map replays (solid and translucent entity draws), in the
     * order the game draws them, less those of a kind that never casts ({@link #NEVER_CASTS}):
     * replaying them only to drop every draw cost the render thread for nothing. Side B of the A/B
     * switch keeps them.
     */
    private void collectCastingGroups(PreparedFrameAccessor accessor, SubmitNodeStorage storage, boolean keepAll) {
        // Every frame starts afresh: the game keeps its collections (and so their phase objects) from frame
        // to frame, and a phase left marked from a frame that returned early would never be replayed again.
        castingGroups.clear();
        replayed.clear();
        Map<FeatureRenderPhase<?>, ? extends List<?>> prepared = accessor.litelights$groupsByPhase();
        for (SubmitNodeCollection collection : storage.getSubmitsPerOrder().values()) {
            addCastingGroups(prepared, collection.solid, keepAll);
            addCastingGroups(prepared, collection.translucentModels, keepAll);
            addCastingGroups(prepared, collection.translucentBlocksAndItems, keepAll);
        }
    }

    private void addCastingGroups(Map<FeatureRenderPhase<?>, ? extends List<?>> prepared, FeatureRenderPhase<?> phase, boolean keepAll) {
        List<?> groups = prepared.get(phase);
        if (groups == null || !replayed.add(phase)) {
            return;
        }
        for (Object entry : groups) {
            PreparedGroupAccessor group = (PreparedGroupAccessor) entry;
            if (keepAll || !NEVER_CASTS.contains(group.litelights$featureType())) {
                castingGroups.add(group);
            }
        }
    }

    /** QA: what the submits of a group that drew were, as their records print (item submits say how the item is shown). */
    private static void describeForQa(PreparedGroupAccessor group, List<SubmitNode> submits) {
        for (int i = group.litelights$fromInclusive(); i <= group.litelights$toInclusive() && i < submits.size() && drawnTypesForQa.size() < 24; i++) {
            SubmitNode submit = submits.get(i);
            String text = submit.getClass().getSimpleName();
            if (submit instanceof net.minecraft.client.renderer.feature.ItemFeatureRenderer.Submit item) {
                text += " " + item.displayContext() + " at " + Math.round(Math.sqrt(item.distanceToCameraSq())) + " blocks";
            }
            drawnTypesForQa.add(text);
        }
    }

    /** QA: records which kinds of prepared group drew into the map, until asked. */
    public static void recordDrawnTypesForQa(boolean on) {
        recordingForQa = on;
        drawnTypesForQa.clear();
        replayNotesForQa.clear();
    }

    static boolean recordingForQa() {
        return recordingForQa;
    }

    /** QA: a note on how the replay went (what it found, what it dropped), kept while recording. */
    static void noteForQa(String note) {
        if (replayNotesForQa.size() < 32) {
            replayNotesForQa.add(note);
        }
    }

    public static Set<String> replayNotesForQa() {
        return Set.copyOf(replayNotesForQa);
    }

    public static Set<String> drawnTypesForQa() {
        return Set.copyOf(drawnTypesForQa);
    }

    /** QA: whether last frame's replay drew any caster into the map. */
    public boolean drewCasters() {
        return drewCasters;
    }

    @Override
    public void close() {
        view.close();
        texture.close();
        projectionBuffer.close();
    }
}
