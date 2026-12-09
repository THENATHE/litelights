package com.thenathe.litelights.render.feature.skyfog;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.thenathe.litelights.render.pipeline.GuardedRenderPass;
import java.nio.ByteBuffer;
import java.util.Arrays;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.MappableRingBuffer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.oit.OitRenderPassProvider;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One layer of LiteLights clouds. It draws through vanilla's cloud pipelines and vanilla's face
 * format with one more byte (vanilla's three signed bytes per face, then the cell's storm shade),
 * expanded into quads in the vertex shader, which LiteLights replaces with its own lit version, so
 * Improved Transparency and every graphics API work as for vanilla clouds. The layer gives its
 * cell width negated in the cloud uniform, which tells the shader the faces are four bytes;
 * vanilla's own renderer, drawing with the same shader when LiteLights isn't in charge, gives it
 * positive with three.
 *
 * <p>The face list is rebuilt only when the camera moves into another cell, crosses the layer, the
 * weather moves the cover a step, or the style changes, never per frame; between rebuilds only the
 * small offset uniform is written.
 *
 * <p>The cells come from the layer's own repeating map at the cover the weather asks for, or,
 * grouped where Almanac's weather is, from {@link GroupedClouds} ({@link #prepareGrouped}).
 */
final class CloudLayer implements AutoCloseable {
    private static final int UNIFORM_SIZE = new Std140SizeCalculator().putVec4().putVec3().putVec3().get();
    private static final int FLAG_INSIDE_FACE = 16;
    private static final int FLAG_USE_TOP_COLOR = 32;
    /** Bytes a face: vanilla's three, then the cell's storm shade. */
    static final int FACE_BYTES = 4;
    /** The most a storm shade byte holds: fully dark (clouds.vsh's STORM_CLOUD_DARKEST). */
    static final int MOST_SHADE = 127;
    /** Where a cell's storm shade sits in its {@link CellFlags}, above the flags. */
    static final int SHADE_SHIFT = 8;
    /** Faces are stored as half the cell offset in a signed byte, so the radius can't pass this. */
    private static final int LARGEST_RADIUS_CELLS = 255;

    private static final Direction[] DIRECTIONS = Direction.values();

    enum CameraSide { ABOVE, INSIDE, BELOW }

    /**
     * The flags of the cell {@code (x, z)}, from CloudShapes and GroupedClouds, with its storm shade
     * (0 to {@link #MOST_SHADE}) from {@link #SHADE_SHIFT} up.
     */
    @FunctionalInterface
    interface CellFlags {
        int at(int x, int z);
    }

    /**
     * A face list written off the render thread (GroupedClouds' worker), for one set of cells, camera
     * cell, side of the layer and style; used if the layer still wants exactly that when it takes it.
     */
    record Faces(short[] cells, int centreX, int centreZ, CameraSide side, boolean fancy, int radiusCells, byte[] data) {
        boolean fits(short @Nullable [] wantedCells, int wantedX, int wantedZ, CameraSide wantedSide, boolean wantedFancy, int wantedRadius) {
            return cells == wantedCells && centreX == wantedX && centreZ == wantedZ && side == wantedSide && fancy == wantedFancy
                && radiusCells == wantedRadius;
        }
    }

    private final CloudShapes.CoverMap map;
    private final float cellSize;
    private final float thickness;
    private final float blocksPerTick;
    private final float offsetZ;
    private final float opacity;
    private final MappableRingBuffer info;
    private @Nullable MappableRingBuffer faces;

    private boolean needsRebuild = true;
    private int builtCellX = Integer.MIN_VALUE;
    private int builtCellZ = Integer.MIN_VALUE;
    private CameraSide builtSide = CameraSide.INSIDE;
    private @Nullable CloudStatus builtStatus;
    private short @Nullable [] builtGroupedCells;
    private byte @Nullable [] builtMapCells;
    private int builtShade;
    private float builtCellSize;
    private GroupedClouds.@Nullable Grid grid;
    private short @Nullable [] groupedCells;
    /** The map's cells at this frame's cover, and the storm shade of every one of them, when the layer draws its own map. */
    private byte @Nullable [] mapCells;
    private int mapShade;
    private @Nullable Faces prebuilt;
    private int quadCount;
    private float relativeBottom;

    /**
     * @param map the layer's own map from {@link CloudShapes}, at every cover
     * @param cellSize width of a cell in blocks
     * @param thickness height of a cell in blocks (Fancy)
     * @param blocksPerTick how fast the wind carries the layer along X
     * @param offsetZ a fixed shift along Z, so layers don't line up
     * @param opacity multiplies the cloud colour's alpha
     */
    CloudLayer(String name, CloudShapes.CoverMap map, float cellSize, float thickness, float blocksPerTick, float offsetZ, float opacity) {
        this.map = map;
        this.cellSize = cellSize;
        this.thickness = thickness;
        this.blocksPerTick = blocksPerTick;
        this.offsetZ = offsetZ;
        this.opacity = opacity;
        this.info = new MappableRingBuffer(() -> "LiteLights clouds (" + name + ") info", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE, UNIFORM_SIZE);
    }

    /** How tall the layer's cells are with Fancy clouds, in blocks. */
    float thickness() {
        return thickness;
    }

    /** Height of the layer's middle above the camera (negative when the camera is above it). */
    float middleAboveCamera() {
        return relativeBottom + thickness * 0.5f;
    }

    /**
     * Before the frame's translucent pass: rebuild the face list if needed and write the offset.
     *
     * @param storminess how far the weather has closed in, 0 (fair) to 1 (a storm): the share of the map under cloud
     * @param shade      every cell's storm shade, 0 to 1
     */
    void prepare(int color, CloudStatus status, float bottomY, int rangeChunks, Vec3 camera, long gameTime, float partialTicks,
                 float storminess, float shade) {
        // The wind moves the layer along X; the map repeats every size cells.
        // Cell sizes and speeds are chosen so a whole number of ticks carries the wind once across
        // the map, so the wrap below is seamless.
        int size = map.size();
        double mapBlocks = size * (double) cellSize;
        long ticksPerMap = Math.round(mapBlocks / blocksPerTick);
        double drift = (gameTime % ticksPerMap + partialTicks) * blocksPerTick;
        double cloudX = camera.x + drift;
        double cloudZ = camera.z + offsetZ;
        cloudX -= Math.floor(cloudX / mapBlocks) * mapBlocks;
        cloudZ -= Math.floor(cloudZ / mapBlocks) * mapBlocks;
        int cellX = Mth.floor(cloudX / cellSize);
        int cellZ = Mth.floor(cloudZ / cellSize);
        float withinX = (float) (cloudX - cellX * cellSize);
        float withinZ = (float) (cloudZ - cellZ * cellSize);
        grid = null;
        groupedCells = null;
        prebuilt = null;
        mapCells = map.cellsSoon(CloudShapes.CoverMap.step(storminess));
        mapShade = shadeByte(shade);
        place(color, status, bottomY, rangeChunks, camera, cellSize, cellX, cellZ, withinX, withinZ);
    }

    /**
     * As {@link #prepare}, with the cells grouped where Almanac's weather is: {@code cells} is the
     * grid's lower or upper layer, placed where Almanac's wind has carried it by {@code weatherTick};
     * {@code faces}, if they fit, are copied in rather than written here.
     */
    void prepareGrouped(int color, CloudStatus status, float bottomY, int rangeChunks, Vec3 camera, GroupedClouds.Grid groupedGrid,
                        short[] cells, @Nullable Faces faces, double weatherTick) {
        double cloudX = camera.x - groupedGrid.originX(weatherTick);
        double cloudZ = camera.z - groupedGrid.originZ(weatherTick);
        float gridCellSize = (float) groupedGrid.cellSize();
        int cellX = Mth.floor(cloudX / gridCellSize);
        int cellZ = Mth.floor(cloudZ / gridCellSize);
        float withinX = (float) (cloudX - cellX * (double) gridCellSize);
        float withinZ = (float) (cloudZ - cellZ * (double) gridCellSize);
        grid = groupedGrid;
        groupedCells = cells;
        prebuilt = faces;
        mapCells = null;
        place(color, status, bottomY, rangeChunks, camera, gridCellSize, cellX, cellZ, withinX, withinZ);
    }

    private void place(int color, CloudStatus status, float bottomY, int rangeChunks, Vec3 camera, float drawnCellSize, int cellX, int cellZ,
                       float withinX, float withinZ) {
        int radiusCells = radiusCells(rangeChunks, drawnCellSize);
        int facesSize = largestFaceBytes(radiusCells);
        if (faces == null || faces.size() != facesSize) {
            if (faces != null) {
                faces.close();
            }
            faces = new MappableRingBuffer(() -> "LiteLights cloud faces",
                GpuBuffer.USAGE_UNIFORM_TEXEL_BUFFER | GpuBuffer.USAGE_MAP_WRITE, facesSize);
            needsRebuild = true;
        }

        relativeBottom = (float) (bottomY - camera.y);
        CameraSide side = sideOf(relativeBottom, thickness);

        if (needsRebuild || cellX != builtCellX || cellZ != builtCellZ || side != builtSide || status != builtStatus
            || groupedCells != builtGroupedCells || mapCells != builtMapCells || mapShade != builtShade || drawnCellSize != builtCellSize) {
            needsRebuild = false;
            builtCellX = cellX;
            builtCellZ = cellZ;
            builtSide = side;
            builtStatus = status;
            builtGroupedCells = groupedCells;
            builtMapCells = mapCells;
            builtShade = mapShade;
            builtCellSize = drawnCellSize;
            faces.rotate();
            boolean fancy = status == CloudStatus.FANCY;
            try (GpuBufferSlice.MappedView view = faces.currentBuffer().map(false, true)) {
                ByteBuffer data = view.data();
                Faces ready = prebuilt;
                if (ready != null && ready.fits(groupedCells, cellX, cellZ, side, fancy, radiusCells)) {
                    data.put(ready.data());
                } else {
                    writeFaces(data, cellFlags(), side, cellX, cellZ, fancy, radiusCells);
                }
                quadCount = data.position() / FACE_BYTES;
            }
        }

        if (quadCount > 0) {
            RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).requestIndexCount(6 * quadCount);
            // A fresh slot for every prepare, not every frame: the level can be drawn twice in one
            // frame (a screenshot, mods that render the world again), and the mapping is
            // unsynchronized. Rewriting the slot the previous draw still reads let its three
            // Improved Transparency stages see different wind offsets, so faces across the wind
            // failed the later stages' depth test and turned near black.
            info.rotate();
            try (GpuBufferSlice.MappedView view = info.currentBuffer().map(false, true)) {
                Std140Builder.intoBuffer(view.data())
                    .putVec4(ARGB.redFloat(color), ARGB.greenFloat(color), ARGB.blueFloat(color), ARGB.alphaFloat(color) * opacity)
                    .putVec3(-withinX, relativeBottom, -withinZ)
                    .putVec3(-drawnCellSize, status == CloudStatus.FANCY ? thickness : 0.0f, drawnCellSize);
            }
        }
    }

    void render(CloudStatus status, RenderPass pass) {
        if (quadCount == 0 || faces == null) {
            return;
        }
        pass.pushDebugGroup(() -> "LiteLights clouds");
        RenderSystem.bindDefaultUniforms(pass);
        draw(pass, status == CloudStatus.FANCY ? RenderPipelines.CLOUDS : RenderPipelines.FLAT_CLOUDS);
        pass.popDebugGroup();
    }

    void renderOit(CloudStatus status, OitStage stage, GpuTextureView mainDepth, OitRenderPassProvider.Parameters parameters) {
        if (quadCount == 0 || faces == null) {
            return;
        }
        RenderPipeline pipeline = (status == CloudStatus.FANCY ? RenderPipelines.OIT_CLOUDS : RenderPipelines.OIT_FLAT_CLOUDS).getPipeline(stage);
        try (RenderPass pass = GuardedRenderPass.own(OitRenderPassProvider.createRenderPass(stage, () -> "LiteLights clouds", parameters))) {
            if (stage == OitStage.DEPTH_BOUNDS) {
                // As vanilla does: the cloud pass starts from the scene's depth.
                pass.setPipeline(RenderSystem.getCompiledPipeline(RenderPipelines.BLIT_DEPTH_DURING_DEPTH_BOUNDS));
                pass.setUniform("InSampler", mainDepth, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                pass.draw(3, 1, 0, 0);
            }
            draw(pass, pipeline);
        }
    }

    private void draw(RenderPass pass, RenderPipeline pipeline) {
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(RenderSystem.getModelViewMatrixCopy());
        RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        pass.setUniform("DynamicTransforms", transforms);
        pass.setIndexBuffer(indices.getBuffer(), indices.type());
        pass.setVertexBuffer(0, null);
        pass.setUniform("CloudInfo", info.currentBuffer());
        pass.setUniform("CloudFaces", faces.currentBuffer());
        pass.drawIndexed(6 * quadCount, 1, 0, 0, 0);
    }

    @Override
    public void close() {
        info.close();
        if (faces != null) {
            faces.close();
        }
    }

    /** Where the camera is against a layer whose bottom is {@code relativeBottom} above it. */
    static CameraSide sideOf(float relativeBottom, float thickness) {
        return relativeBottom + thickness < 0.0f ? CameraSide.ABOVE : (relativeBottom > 0.0f ? CameraSide.BELOW : CameraSide.INSIDE);
    }

    /** How many cells round the camera the layer reaches, for vanilla's cloud distance. */
    static int radiusCells(int rangeChunks, float cellSize) {
        return Math.min(Mth.ceil(rangeChunks * 16 / cellSize), LARGEST_RADIUS_CELLS);
    }

    static int largestFaceBytes(int radiusCells) {
        // At most half the cells in the square can hold cloud with four open sides, plus the
        // interior faces of the nine cells around the camera.
        int cellsInSquare = (radiusCells + 1) * 2 * (radiusCells + 1) * 2;
        int faces = cellsInSquare / 2 * 4 + 54;
        return faces * FACE_BYTES;
    }

    /** A storm shade, 0 to 1, as its byte. */
    static int shadeByte(float shade) {
        return Math.round(Math.clamp(shade, 0.0f, 1.0f) * MOST_SHADE);
    }

    private CellFlags cellFlags() {
        GroupedClouds.Grid groupedGrid = grid;
        short[] grouped = groupedCells;
        if (groupedGrid != null && grouped != null) {
            return (x, z) -> groupedGrid.cell(grouped, x, z);
        }
        byte[] cells = mapCells;
        int size = map.size();
        int shade = mapShade << SHADE_SHIFT;
        return (x, z) -> cells[Math.floorMod(x, size) + Math.floorMod(z, size) * size] | shade;
    }

    /**
     * The face list for a set of grouped cells, written through {@code scratch} (at least
     * {@link #largestFaceBytes} long) into an array of its own; any thread.
     */
    static Faces facesFor(GroupedClouds.Grid groupedGrid, short[] cells, CameraSide side, int centreX, int centreZ, boolean fancy,
                          int radiusCells, ByteBuffer scratch) {
        ByteBuffer data = scratch.clear();
        writeFaces(data, (x, z) -> groupedGrid.cell(cells, x, z), side, centreX, centreZ, fancy, radiusCells);
        return new Faces(cells, centreX, centreZ, side, fancy, radiusCells, Arrays.copyOf(data.array(), data.position()));
    }

    /**
     * Writes the visible faces, nearest cells first (rings of growing distance), so with depth
     * writes on the near faces hide the far ones and the layer doesn't show its insides.
     */
    private static void writeFaces(ByteBuffer data, CellFlags flags, CameraSide side, int centreX, int centreZ, boolean fancy,
                                   int radiusCells) {
        int radiusSquared = radiusCells * radiusCells;
        for (int ring = 0; ring <= 2 * radiusCells; ring++) {
            for (int x = -ring; x <= ring; x++) {
                int z = ring - Math.abs(x);
                if (z > radiusCells || x * x + z * z > radiusSquared) {
                    continue;
                }
                if (z != 0) {
                    addCell(data, side, flags.at(centreX + x, centreZ - z), x, -z, fancy);
                }
                addCell(data, side, flags.at(centreX + x, centreZ + z), x, z, fancy);
            }
        }
    }

    private static void addCell(ByteBuffer data, CameraSide side, int flags, int x, int z, boolean fancy) {
        if ((flags & CloudShapes.FILLED) == 0) {
            return;
        }
        byte shade = (byte) (flags >>> SHADE_SHIFT);
        if (!fancy) {
            putFace(data, x, z, Direction.DOWN, FLAG_USE_TOP_COLOR, shade);
            return;
        }
        if (side != CameraSide.BELOW) {
            putFace(data, x, z, Direction.UP, 0, shade);
        }
        if (side != CameraSide.ABOVE) {
            putFace(data, x, z, Direction.DOWN, 0, shade);
        }
        // Side faces only where the neighbour is empty and the face looks toward the camera.
        if ((flags & CloudShapes.NORTH_OPEN) != 0 && z > 0) {
            putFace(data, x, z, Direction.NORTH, 0, shade);
        }
        if ((flags & CloudShapes.SOUTH_OPEN) != 0 && z < 0) {
            putFace(data, x, z, Direction.SOUTH, 0, shade);
        }
        if ((flags & CloudShapes.WEST_OPEN) != 0 && x > 0) {
            putFace(data, x, z, Direction.WEST, 0, shade);
        }
        if ((flags & CloudShapes.EAST_OPEN) != 0 && x < 0) {
            putFace(data, x, z, Direction.EAST, 0, shade);
        }
        if (Math.abs(x) <= 1 && Math.abs(z) <= 1) {
            // Inside a cloud: draw its faces from the inside too.
            for (Direction direction : DIRECTIONS) {
                putFace(data, x, z, direction, FLAG_INSIDE_FACE, shade);
            }
        }
    }

    private static void putFace(ByteBuffer data, int x, int z, Direction direction, int flags, byte shade) {
        int packed = direction.get3DDataValue() | flags | (x & 1) << 7 | (z & 1) << 6;
        data.put((byte) (x >> 1)).put((byte) (z >> 1)).put((byte) packed).put(shade);
    }
}
