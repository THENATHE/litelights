package com.thenathe.litelights.render.feature.clouds;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.thenathe.litelights.LiteLightsClient;
import com.thenathe.litelights.clouds.volume.CloudMap;
import com.thenathe.litelights.clouds.volume.CloudNoiseVolume;
import com.thenathe.litelights.render.LiteLightsRenderer;
import com.thenathe.litelights.render.RenderSettings;
import com.thenathe.litelights.render.pipeline.GuardedRenderPass;
import com.thenathe.litelights.render.timing.AbTiming;
import com.thenathe.litelights.render.post.PostPipelines;
import com.thenathe.litelights.render.post.PostTexture;
import java.nio.ByteBuffer;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Draws the volumetric Dynamic clouds into the main target, before translucent terrain: a march
 * through the clouds at a fraction of the screen's resolution ({@code shaders/clouds/volume_march.fsh}),
 * blended with the frames before so its steps' pattern averages out ({@code volume_resolve.fsh}),
 * laid over the picture at full resolution keeping the edges of what stands in front
 * ({@code volume_composite.fsh}), then the cloud's depth written where it hides more than half of
 * what is behind ({@code volume_depth.fsh}), so water, glass and particles drawn after sort against
 * it as they did against the cubes. How fine the march is comes from the Cloud quality row
 * ({@link Quality}). Render thread only.
 */
final class CloudVolume implements AutoCloseable {
    /**
     * One step of the Cloud quality row.
     *
     * @param divisor      the march's resolution: the screen's divided by this
     * @param steps        the most steps along a line of sight
     * @param growth       how much longer each step gets with distance (a share of the distance)
     * @param lightSamples how many times the cloud is read toward the sun at each step
     * @param shortest     the shortest step, in blocks
     * @param detailReach  how far out the finest heads are worn in, in blocks
     */
    record Quality(int divisor, int steps, float growth, int lightSamples, float shortest, float detailReach) {
        static Quality of(RenderSettings.CloudQuality quality) {
            return switch (quality) {
                case LOW -> new Quality(4, 40, 0.07f, 1, 10.0f, 1.0f);
                case MEDIUM -> new Quality(2, 56, 0.05f, 2, 8.0f, 1_500.0f);
                case HIGH -> new Quality(2, 88, 0.035f, 3, 6.0f, 2_500.0f);
                case ULTRA -> new Quality(1, 128, 0.025f, 4, 4.0f, 4_000.0f);
            };
        }
    }

    /** How much light a block of solid low cloud takes away: about 22 blocks of sight deep in one (0.05 until a little more softness was asked for). */
    static final float EXTINCTION = 0.045f;
    /** The shape noise repeats every this many blocks; its billows are a quarter of it (about 80 blocks). */
    static final float NOISE_PERIOD = 320.0f;
    /** How much of each frame's march goes into what is shown; the rest is the frames before. */
    private static final float NEW_SHARE = 0.18f;
    /** A camera that moved farther than this in a frame starts the blend afresh, in blocks. */
    private static final double MOVED_TOO_FAR = 48.0;
    /**
     * Clouds not drawn for this long (another choice for a while, a menu) start the blend afresh.
     * Two seconds: at a quarter of a second, a hitch in play (a chunk loading, the collector) threw the
     * history away and the clouds broke into the march's speckle for a few frames ("clouds flicker
     * sometimes"); after a shorter pause the last frames still fit, held to this frame's range.
     */
    private static final long PAUSE_NANOS = 2_000_000_000L;
    /** The near map is used whole within this share of its half-width from its middle, and has handed over to the far map by this. */
    private static final float NEAR_WHOLE = 0.7f;
    private static final float NEAR_HANDED_OVER = 0.9f;

    private static final BindGroupLayout INFO_LAYOUT = BindGroupLayout.builder()
        .withUniform("CloudVolumeInfo", UniformType.UNIFORM_BUFFER)
        .build();
    private static final int INFO_SIZE = infoSize();
    /** How much a block of a storm's rain at full strength dims what is behind it (the curtains under distant storms). */
    static final float RAIN_EXTINCTION = 0.0011f;
    /** The curtains begin this far from the camera: the rain round it is the weather particles'. */
    static final float RAIN_NEAR = 96.0f;
    /** For the A/B timing tool: side B reads the noise at every step in the clouds' heights, as up to 1.1.9, rather than striding where the cells say no cloud can be. */
    static final String NO_CELLS_SWITCH = "clouds.no_cells";
    /** Where a cell holds no cloud, its heights are these, in blocks over the floor (bottom over top). */
    private static final float NO_CLOUD = 1.0e9f;
    /**
     * Room round the heights the maps hold cloud at, in blocks: the shader hangs a heaped cloud's base
     * up to 80 blocks below its span's (and any span's up to 60) and raises a heaped top by a twentieth
     * of its thickness, so the march must look a little beyond what the maps say.
     */
    private static final float HELD_BELOW = 100.0f;
    private static final float HELD_ABOVE = 100.0f;
    /** The volume info block's size: eleven vec4s, then two for each storm's rain (RainCurtains). */
    private static int infoSize() {
        Std140SizeCalculator size = new Std140SizeCalculator();
        for (int i = 0; i < 11 + RainCurtains.MOST * 2; i++) {
            size.putVec4();
        }
        return size.get();
    }

    /** For the A/B timing tool: side B marches through every height, as up to 1.1.9. */
    static final String EVERY_HEIGHT_SWITCH = "clouds.every_height";
    private static final int PUSH_BYTES = 16;
    /** The picture times what shows through the cloud, plus the cloud's light; alpha (bloom's mask) kept. */
    private static final BlendFunction OVER = new BlendFunction(BlendFactor.ONE, BlendFactor.SRC_ALPHA, BlendFactor.ZERO, BlendFactor.ONE);

    static final RenderPipeline MARCH = PostPipelines.fullScreen("cloud_volume_march", LiteLightsClient.id("clouds/volume_march"),
            PostPipelines.samplers("SceneDepth", "NearMap", "FarMap", "CloudNoise", "CloudLumps", "NearCells", "FarCells"),
            new ColorTargetState(Optional.empty(), GpuFormat.RGBA32_FLOAT, PostPipelines.WRITE_RGBA), 0)
        .withBindGroupLayout(INFO_LAYOUT)
        .build();
    static final RenderPipeline RESOLVE = PostPipelines.fullScreen("cloud_volume_resolve", LiteLightsClient.id("clouds/volume_resolve"),
            PostPipelines.samplers("CloudMarch", "CloudHistory"), new ColorTargetState(Optional.empty(), GpuFormat.RGBA32_FLOAT, PostPipelines.WRITE_RGBA),
            PUSH_BYTES)
        .build();
    static final RenderPipeline COMPOSITE = PostPipelines.fullScreen("cloud_volume_composite", LiteLightsClient.id("clouds/volume_composite"),
            PostPipelines.samplers("CloudMarch", "SceneDepth"), new ColorTargetState(Optional.of(OVER), GpuFormat.RGBA8_UNORM, PostPipelines.WRITE_RGB),
            PUSH_BYTES)
        .build();
    static final RenderPipeline DEPTH = PostPipelines.fullScreen("cloud_volume_depth", LiteLightsClient.id("clouds/volume_depth"),
            PostPipelines.samplers("CloudMarch"), new ColorTargetState(Optional.empty(), GpuFormat.RGBA8_UNORM, ColorTargetState.WRITE_NONE),
            PUSH_BYTES)
        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true))
        .build();

    private final PostTexture[] marches = new PostTexture[5];
    /** Two resolved results a resolution, taking turns: this frame's and the last. */
    private final PostTexture[][] resolved = new PostTexture[5][];
    private int frameNumber;
    /** Frames blended since the blend started afresh: until there are enough, each counts as much as those before together. */
    private int framesSinceAfresh;
    private int lastDivisor;
    private int lastWidth;
    private int lastHeight;
    private long lastDrawNanos;
    private double lastCameraX;
    private double lastCameraY;
    private double lastCameraZ;
    private final MappableRingBuffer info = new MappableRingBuffer(() -> "LiteLights cloud volume info",
        GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE, INFO_SIZE);
    private @Nullable GpuTexture noise;
    private @Nullable GpuTextureView noiseView;
    private @Nullable GpuTexture lumps;
    private @Nullable GpuTextureView lumpsView;
    /** The near and far maps' cells ({@link CloudMap#cellBottom}), of both builds being blended, and the maps they were made for. */
    private final CellTexture nearCells = new CellTexture("near");
    private final CellTexture farCells = new CellTexture("far");
    /** The last draw's resolved clouds, as the composite read them: for what is drawn after the clouds (the distant fireworks). */
    private @Nullable GpuTextureView lastResolved;

    /** The two noise atlases: the billows and warps every cloud takes, and the heaped and storm clouds' lumps. */
    record NoiseAtlases(byte[] billows, byte[] lumps) {
    }

    /** Whether the noise atlases are up (they are made on a worker first). */
    boolean ready() {
        return noiseView != null && lumpsView != null;
    }

    /** Puts the noise atlases up, once. */
    void uploadNoise(NoiseAtlases atlases) {
        if (noise != null) {
            return;
        }
        noise = upload("LiteLights cloud noise", atlases.billows());
        noiseView = RenderSystem.getDevice().createTextureView(noise);
        lumps = upload("LiteLights cloud lumps", atlases.lumps());
        lumpsView = RenderSystem.getDevice().createTextureView(lumps);
    }

    private static GpuTexture upload(String name, byte[] atlas) {
        var device = RenderSystem.getDevice();
        GpuTexture texture = device.createTexture(name, GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST, GpuFormat.RGBA8_UNORM,
            CloudNoiseVolume.ATLAS_SIZE, CloudNoiseVolume.ATLAS_SIZE, 1, 1);
        ByteBuffer staging = MemoryUtil.memAlloc(atlas.length);
        try {
            staging.put(atlas).flip();
            device.createCommandEncoder().writeToTexture(texture, staging, 0, 0, 0, 0, CloudNoiseVolume.ATLAS_SIZE, CloudNoiseVolume.ATLAS_SIZE);
        } finally {
            MemoryUtil.memFree(staging);
        }
        return texture;
    }

    /**
     * What one frame's draw needs to know, all camera-relative.
     *
     * @param near      the near map to read (blended between builds), its corner
     * @param nearMiddleX the middle the near map hands over to the far one round, camera-relative:
     *                  the two builds' middles blended as their maps are, so the ring where the
     *                  far map takes over moves smoothly rather than jumping at each new build
     * @param floorY    the clouds' floor, camera-relative y
     * @param fadeStart where the reach's fade starts, in blocks
     * @param noiseX    the camera in the noise's frame (cloud space, wrapped by its period)
     */
    record Frame(GpuTextureView near, CloudMap nearMap, double nearCornerX, double nearCornerZ, GpuTextureView far, CloudMap farMap,
                 double farCornerX, double farCornerZ, float floorY, float fadeStart, float reach, float red, float green, float blue,
                 float moonlight, double noiseX, double noiseY, double noiseZ, Quality quality, float[] heldHeights,
                 double nearMiddleX, double nearMiddleZ, CloudMap nearBefore, @Nullable CloudMap farBefore, float[] rainAreas, int rainCount) {
    }

    /**
     * Each band's lowest bottom and highest top over the given maps (the near and far maps of both
     * builds being blended), in blocks over the floor, bottom then top per band: the only heights
     * the march need look at for that band.
     */
    static float[] heldHeights(CloudMap... maps) {
        float[] held = new float[CloudMap.Band.values().length * 2];
        for (CloudMap.Band band : CloudMap.Band.values()) {
            float lowest = Float.POSITIVE_INFINITY;
            float highest = Float.NEGATIVE_INFINITY;
            for (CloudMap map : maps) {
                if (map != null) {
                    lowest = Math.min(lowest, map.heldBottom(band));
                    highest = Math.max(highest, map.heldTop(band));
                }
            }
            held[band.ordinal() * 2] = lowest;
            held[band.ordinal() * 2 + 1] = highest;
        }
        return held;
    }

    /**
     * Marches, blends with the frames before, lays the clouds over the main target and writes their
     * depth. Call with no render pass open.
     *
     * @param cameraX the camera in world space: a camera that jumped starts the blend afresh
     */
    void draw(RenderTarget mainTarget, Frame frame, double cameraX, double cameraY, double cameraZ) {
        GpuTextureView colour = mainTarget.getColorTextureView();
        GpuTextureView depth = mainTarget.getDepthTextureView();
        if (colour == null || depth == null || noiseView == null || lumpsView == null) {
            return;
        }
        int divisor = frame.quality.divisor;
        PostTexture march = marches[divisor];
        if (march == null) {
            march = new PostTexture("cloud volume 1/" + divisor, GpuFormat.RGBA32_FLOAT, divisor);
            marches[divisor] = march;
        }
        GpuTextureView marched = march.ensure(mainTarget.width, mainTarget.height);
        if (resolved[divisor] == null) {
            resolved[divisor] = new PostTexture[] {
                new PostTexture("cloud volume resolved A 1/" + divisor, GpuFormat.RGBA32_FLOAT, divisor),
                new PostTexture("cloud volume resolved B 1/" + divisor, GpuFormat.RGBA32_FLOAT, divisor)
            };
        }
        frameNumber = (frameNumber + 1) & 63;
        PostTexture[] turns = resolved[divisor];
        GpuTextureView history = turns[(frameNumber + 1) & 1].ensure(mainTarget.width, mainTarget.height);
        GpuTextureView result = turns[frameNumber & 1].ensure(mainTarget.width, mainTarget.height);
        double moved = Math.abs(cameraX - lastCameraX) + Math.abs(cameraY - lastCameraY) + Math.abs(cameraZ - lastCameraZ);
        long now = System.nanoTime();
        boolean afresh = now - lastDrawNanos > PAUSE_NANOS || divisor != lastDivisor || mainTarget.width != lastWidth
            || mainTarget.height != lastHeight || moved > MOVED_TOO_FAR;
        lastDrawNanos = now;
        framesSinceAfresh = afresh ? 0 : framesSinceAfresh + 1;
        // Afresh, the first frames are averaged evenly (1, 1/2, 1/3 ...) down to the usual share, so
        // the speckle of a single march settles in five frames rather than fading out over twenty.
        float newShare = Math.max(NEW_SHARE, 1.0f / (framesSinceAfresh + 1));
        lastDivisor = divisor;
        lastWidth = mainTarget.width;
        lastHeight = mainTarget.height;
        lastCameraX = cameraX;
        lastCameraY = cameraY;
        lastCameraZ = cameraZ;
        writeInfo(frame);
        GpuTextureView nearCellView = nearCells.show(frame.nearBefore, frame.nearMap);
        GpuTextureView farCellView = farCells.show(frame.farBefore, frame.farMap);
        var nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        var linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        try (RenderPass pass = GuardedRenderPass.open(() -> "LiteLights cloud volume march", marched, Optional.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            LiteLightsRenderer.get().bindWorldUniforms(pass);
            pass.setPipeline(RenderSystem.getCompiledPipeline(MARCH));
            pass.setUniform("SceneDepth", depth, nearest);
            pass.setUniform("NearMap", frame.near, linear);
            pass.setUniform("FarMap", frame.far, linear);
            pass.setUniform("CloudNoise", noiseView, linear);
            pass.setUniform("CloudLumps", lumpsView, linear);
            pass.setUniform("NearCells", nearCellView, nearest);
            pass.setUniform("FarCells", farCellView, nearest);
            pass.setUniform("CloudVolumeInfo", info.currentBuffer());
            pass.draw(3, 1, 0, 0);
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            ByteBuffer push = stack.malloc(PUSH_BYTES);
            push.putFloat(0, newShare).putFloat(4, 0.0f).putFloat(8, 0.0f).putFloat(12, 0.0f);
            try (RenderPass pass = GuardedRenderPass.open(() -> "LiteLights cloud volume resolve", result, Optional.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                LiteLightsRenderer.get().bindWorldUniforms(pass);
                pass.setPipeline(RenderSystem.getCompiledPipeline(RESOLVE));
                pass.setUniform("CloudMarch", marched, nearest);
                pass.setUniform("CloudHistory", history, nearest);
                pass.pushConstants(push);
                pass.draw(3, 1, 0, 0);
            }
            push.putFloat(0, divisor);
            try (RenderPass pass = GuardedRenderPass.open(() -> "LiteLights cloud volume composite", colour, Optional.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                LiteLightsRenderer.get().bindWorldUniforms(pass);
                pass.setPipeline(RenderSystem.getCompiledPipeline(COMPOSITE));
                pass.setUniform("CloudMarch", result, nearest);
                pass.setUniform("SceneDepth", depth, nearest);
                pass.pushConstants(push);
                pass.draw(3, 1, 0, 0);
            }
            try (RenderPass pass = GuardedRenderPass.open(() -> "LiteLights cloud volume depth", colour, Optional.empty(), depth,
                    OptionalDouble.empty())) {
                RenderSystem.bindDefaultUniforms(pass);
                LiteLightsRenderer.get().bindWorldUniforms(pass);
                pass.setPipeline(RenderSystem.getCompiledPipeline(DEPTH));
                pass.setUniform("CloudMarch", result, nearest);
                pass.pushConstants(push);
                pass.draw(3, 1, 0, 0);
            }
        }
        lastResolved = result;
    }

    /**
     * The clouds the last draw laid over the picture, at the march's resolution ({@link #lastDivisor}):
     * their light, and the distance to their front plus the share of what lies behind that shows
     * through, packed as {@code volume_composite.fsh} reads them. Null before the first draw.
     */
    @Nullable GpuTextureView lastResolved() {
        return lastResolved;
    }

    /** The screen's pixels per marched pixel at the last draw. */
    int lastDivisor() {
        return lastDivisor;
    }

    private void writeInfo(Frame frame) {
        float nearHalf = frame.nearMap.spanBlocks() * 0.5f;
        float nearCentreX = (float) frame.nearMiddleX;
        float nearCentreZ = (float) frame.nearMiddleZ;
        Quality quality = frame.quality;
        float[] held = new float[8];
        boolean everyHeight = AbTiming.flipped(EVERY_HEIGHT_SWITCH);
        for (int band = 0; band < 4; band++) {
            float bottom = frame.heldHeights[band * 2];
            float top = frame.heldHeights[band * 2 + 1];
            boolean holds = top >= bottom;
            held[band * 2] = everyHeight ? -1.0e6f : holds ? bottom - HELD_BELOW : 1.0e6f;
            held[band * 2 + 1] = everyHeight ? 1.0e6f : holds ? top + HELD_ABOVE : -1.0e6f;
        }
        info.rotate();
        try (GpuBufferSlice.MappedView view = info.currentBuffer().map(false, true)) {
            Std140Builder builder = Std140Builder.intoBuffer(view.data());
            builder.putVec4((float) frame.nearCornerX, (float) frame.nearCornerZ, frame.nearMap.texelBlocks(), nearHalf * NEAR_WHOLE)
                .putVec4((float) frame.farCornerX, (float) frame.farCornerZ, frame.farMap.texelBlocks(), nearHalf * NEAR_HANDED_OVER)
                .putVec4(nearCentreX, nearCentreZ, frame.fadeStart, frame.reach)
                .putVec4(frame.floorY, EXTINCTION, NOISE_PERIOD, quality.detailReach)
                .putVec4(frame.red, frame.green, frame.blue, frame.moonlight)
                .putVec4((float) frame.noiseX, (float) frame.noiseY, (float) frame.noiseZ, frameNumber)
                .putVec4(quality.steps, quality.growth, quality.lightSamples, quality.shortest)
                .putVec4(held[0], held[1], held[2], held[3])
                .putVec4(held[4], held[5], held[6], held[7])
                .putVec4(AbTiming.flipped(NO_CELLS_SWITCH) ? 0.0f : 1.0f, CloudMap.CELL, frame.nearMap.cellClearance(), frame.farMap.cellClearance());
            builder.putVec4(frame.rainCount, RAIN_EXTINCTION, RAIN_NEAR, 0.0f);
            float[] rain = frame.rainAreas;
            for (int i = 0; i < RainCurtains.MOST * 2; i++) {
                int at = i * 4;
                builder.putVec4(rain[at], rain[at + 1], rain[at + 2], rain[at + 3]);
            }
        }
    }

    @Override
    public void close() {
        lastResolved = null;
        for (int i = 0; i < marches.length; i++) {
            if (marches[i] != null) {
                marches[i].close();
                marches[i] = null;
            }
            if (resolved[i] != null) {
                resolved[i][0].close();
                resolved[i][1].close();
                resolved[i] = null;
            }
        }
        info.close();
        nearCells.close();
        farCells.close();
        if (noiseView != null) {
            noiseView.close();
            noiseView = null;
        }
        if (noise != null) {
            noise.close();
            noise = null;
        }
        if (lumpsView != null) {
            lumpsView.close();
            lumpsView = null;
        }
        if (lumps != null) {
            lumps.close();
            lumps = null;
        }
    }

    /**
     * A map's cells as a small float texture ({@link CloudMap#CELLS} square, r the lowest bottom
     * and g the highest top a march may meet over each), for the pair of builds being blended:
     * the newer map's cells with the older one's over them, in the newer map's frame, so the cells
     * hold anything either build can draw while one blends into the other. Remade only when the
     * pair changes, about once a second.
     */
    private static final class CellTexture implements AutoCloseable {
        private final String label;
        private @Nullable GpuTexture texture;
        private @Nullable GpuTextureView view;
        private @Nullable CloudMap shownBefore;
        private @Nullable CloudMap shownAfter;

        CellTexture(String label) {
            this.label = label;
        }

        GpuTextureView show(@Nullable CloudMap before, CloudMap after) {
            var device = RenderSystem.getDevice();
            if (texture == null) {
                texture = device.createTexture("LiteLights cloud " + label + " cells", GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST,
                    GpuFormat.RGBA32_FLOAT, CloudMap.CELLS, CloudMap.CELLS, 1, 1);
                view = device.createTextureView(texture);
            }
            if (after != shownAfter || before != shownBefore) {
                shownAfter = after;
                shownBefore = before;
                ByteBuffer cells = MemoryUtil.memAlloc(CloudMap.CELLS * CloudMap.CELLS * 16);
                try {
                    fill(cells, before, after);
                    device.createCommandEncoder().writeToTexture(texture, cells, 0, 0, 0, 0, CloudMap.CELLS, CloudMap.CELLS);
                } finally {
                    MemoryUtil.memFree(cells);
                }
            }
            return view;
        }

        private static void fill(ByteBuffer cells, @Nullable CloudMap before, CloudMap after) {
            boolean blends = before != null && before != after && before.texelBlocks() == after.texelBlocks();
            for (int cellZ = 0; cellZ < CloudMap.CELLS; cellZ++) {
                for (int cellX = 0; cellX < CloudMap.CELLS; cellX++) {
                    float bottom = after.cellBottom(cellX, cellZ);
                    float top = after.cellTop(cellX, cellZ);
                    if (blends) {
                        // The older map's cells under this one: its corner is a whole number of texels off, so
                        // the cell may straddle two of its cells each way.
                        double beforeX = cellX + (after.originX() - before.originX()) / (double) CloudMap.CELL;
                        double beforeZ = cellZ + (after.originZ() - before.originZ()) / (double) CloudMap.CELL;
                        int firstX = (int) Math.floor(beforeX);
                        int firstZ = (int) Math.floor(beforeZ);
                        for (int z = firstZ; z <= firstZ + 1; z++) {
                            for (int x = firstX; x <= firstX + 1; x++) {
                                if (x >= 0 && z >= 0 && x < CloudMap.CELLS && z < CloudMap.CELLS) {
                                    bottom = Math.min(bottom, before.cellBottom(x, z));
                                    top = Math.max(top, before.cellTop(x, z));
                                }
                            }
                        }
                    }
                    boolean empty = top < bottom;
                    cells.putFloat(empty ? NO_CLOUD : bottom).putFloat(empty ? -NO_CLOUD : top).putFloat(0.0f).putFloat(0.0f);
                }
            }
            cells.flip();
        }

        @Override
        public void close() {
            if (view != null) {
                view.close();
                view = null;
            }
            if (texture != null) {
                texture.close();
                texture = null;
            }
            shownBefore = null;
            shownAfter = null;
        }
    }
}
