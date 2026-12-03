package com.thenathe.litelights.render.feature.skyfog;

import com.thenathe.litelights.LiteLightsClient;
import com.thenathe.litelights.render.feature.climate.LocalClimate;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The vanilla-style clouds (Flat and Fancy) gathered where Almanac's weather is, with an Almanac
 * that gives its clouds as cells ({@link AlmanacCells}): a deck over each storm, frayed at its edge,
 * thin fair-weather clumps elsewhere, carried by Almanac's wind, cell for cell what Almanac draws
 * when LiteLights doesn't. The row still says Flat or Fancy (the owner, 2026-12-02: "automatically
 * selected, but presented as vanilla"); without such an Almanac, nothing changes.
 *
 * <p>The cells are asked for on a thread of their own (about a microsecond a cell): those within
 * {@link #NEAR_RADIUS} cells of the camera whenever the camera or the wind has carried it into
 * another cell, or half a second has passed (the storms move), and those out to the layer's whole
 * range every five seconds or once the camera has gone {@link #FAR_MOVED} cells, so the layer never
 * ends in a square short of its range. The thread also lays the answers out as the layers' cells,
 * so the render thread only swaps them in. Render thread for everything but the work.
 */
final class GroupedClouds {
    /** Almanac's cells are vanilla's size, twelve blocks. */
    static final float CELL_SIZE = 12.0f;
    static final int NEAR_RADIUS = 64;
    private static final double NEAR_EVERY_TICKS = 10.0;
    private static final double FAR_EVERY_TICKS = 100.0;
    static final int FAR_MOVED = 16;
    /** A cell whose cloud is at least this dark is drawn as storm cloud (darker all over). */
    static final float STORM_SHADE = 0.35f;
    /** CloudLayer's flag for a storm cell, beside CloudShapes' FILLED and open sides. */
    static final byte STORM = 32;
    /** The second layer keeps about this share of the storm cells (deck and edge), and no fair-weather ones. */
    static final double UPPER_KEEPS = 0.5;

    /**
     * The layers' cells round a centre cell, {@code 2 * radius + 1} a side, in the wind's frame:
     * cell {@code (i, j)} starts at {@code originX + 12 i} once the wind has carried the clouds to
     * {@code originX}; the origin moves with the wind between answers ({@link #originX(double)}).
     */
    record Grid(int centreX, int centreZ, int radius, double cellSize, byte[] lower, byte[] upper, double originX, double originZ,
                double weatherTick, double windX, double windZ, CloudLayer.@Nullable Faces lowerFaces, CloudLayer.@Nullable Faces upperFaces) {
        /** No cells: while the first answer is on its way, so the even layers don't show for a moment. */
        static final Grid BLANK = new Grid(0, 0, 0, 12.0, new byte[1], new byte[1], 0.0, 0.0, 0.0, 0.0, 0.0, null, null);

        Grid withFaces(CloudLayer.@Nullable Faces lowerList, CloudLayer.@Nullable Faces upperList) {
            return new Grid(centreX, centreZ, radius, cellSize, lower, upper, originX, originZ, weatherTick, windX, windZ, lowerList, upperList);
        }

        int side() {
            return 2 * radius + 1;
        }

        byte flags(byte[] cells, int cellX, int cellZ) {
            int i = cellX - centreX + radius;
            int j = cellZ - centreZ + radius;
            int side = side();
            return i < 0 || j < 0 || i >= side || j >= side ? 0 : cells[i + j * side];
        }

        /** Where the wind has carried the clouds by a weather tick, along x. */
        double originX(double tick) {
            return originX + windX * (tick - weatherTick);
        }

        double originZ(double tick) {
            return originZ + windZ * (tick - weatherTick);
        }
    }

    private final ExecutorService worker = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "LiteLights grouped clouds");
        thread.setDaemon(true);
        return thread;
    });
    private final AtomicBoolean working = new AtomicBoolean();
    private volatile @Nullable Grid ready;
    /** Goes up whenever what was asked is forgotten, so an answer still on its way is thrown away. */
    private final AtomicInteger generation = new AtomicInteger();
    private @Nullable Grid shown;
    private @Nullable ClientLevel level;
    private int askedCellX = Integer.MIN_VALUE;
    private int askedCellZ = Integer.MIN_VALUE;
    private double askedTick = Double.NEGATIVE_INFINITY;
    private int farCellX = Integer.MIN_VALUE;
    private int farCellZ = Integer.MIN_VALUE;
    private double farTick = Double.NEGATIVE_INFINITY;
    private int askedRadius;
    private double tickNow;
    // The worker's own: the last answer out to the whole range, and the generation it was asked in.
    private AlmanacCells.@Nullable Answer far;
    private int farGeneration;
    // The worker's own: where face lists are written before they are copied out.
    private @Nullable ByteBuffer scratch;

    /** Whether an Almanac that gives its clouds as cells is installed, whatever the level. */
    static boolean possible() {
        return LocalClimate.fromAlmanac() && AlmanacCells.present();
    }

    /**
     * What the layers will draw, for the worker to write their face lists ahead: where the camera is
     * against each layer, the style, whether the second layer shows, and the layers' reach in cells.
     */
    record Wish(CloudLayer.CameraSide lowerSide, CloudLayer.CameraSide upperSide, boolean fancy, boolean twoLayers, int radiusCells) {
    }

    /**
     * Before the layers are prepared each frame: asks for cells when they are due, takes up new ones,
     * and returns the cells to draw ({@link Grid#BLANK} until the first answer), or null to draw
     * LiteLights' own even layers (no such Almanac, or no regional weather here).
     *
     * @param wish what the layers will draw, so the worker can write their faces ahead
     */
    @Nullable Grid update(ClientLevel current, Vec3 camera, Wish wish, float partialTicks) {
        if (!possible() || !AlmanacCells.regional(current)) {
            forget();
            return null;
        }
        double tick = AlmanacCells.weatherTick(current, partialTicks);
        if (Double.isNaN(tick)) {
            tickNow = 0.0;
            return Grid.BLANK;
        }
        tickNow = tick;
        if (current != level) {
            forget();
            level = current;
        }
        Grid fresh = ready;
        if (fresh != null) {
            shown = fresh;
        }
        // A cell more than the layer reaches, as the camera may have moved on a cell since the answer.
        int radius = Math.min(wish.radiusCells() + 1, 512);
        Grid grid = shown;
        double originX = grid != null ? grid.originX(tick) : 0.0;
        double originZ = grid != null ? grid.originZ(tick) : 0.0;
        double cellSize = grid != null ? grid.cellSize() : 12.0;
        int cellX = (int) Math.floor((camera.x - originX) / cellSize);
        int cellZ = (int) Math.floor((camera.z - originZ) / cellSize);
        boolean farDue = grid == null || radius != askedRadius || Math.abs(cellX - farCellX) > FAR_MOVED || Math.abs(cellZ - farCellZ) > FAR_MOVED
            || tick - farTick >= FAR_EVERY_TICKS || tick < farTick;
        boolean nearDue = cellX != askedCellX || cellZ != askedCellZ || tick - askedTick >= NEAR_EVERY_TICKS || tick < askedTick;
        if ((farDue || nearDue) && working.compareAndSet(false, true)) {
            askedCellX = cellX;
            askedCellZ = cellZ;
            askedTick = tick;
            askedRadius = radius;
            if (farDue) {
                farCellX = cellX;
                farCellZ = cellZ;
                farTick = tick;
            }
            ClientLevel asking = current;
            double x = camera.x;
            double z = camera.z;
            boolean wholeRange = farDue;
            int asked = generation.get();
            worker.execute(() -> {
                try {
                    work(asking, x, z, radius, wholeRange, asked, wish);
                } catch (RuntimeException failed) {
                    LiteLightsClient.LOG.warn("Grouped clouds: Almanac's cells couldn't be had", failed);
                } finally {
                    working.set(false);
                }
            });
        }
        return grid != null ? grid : Grid.BLANK;
    }

    /** The weather tick of the last {@link #update}, where the wind has carried the cells to this frame. */
    double weatherTick() {
        return tickNow;
    }

    /**
     * On the worker: asks for the cells and lays them out as the layers' cells. The whole-range
     * answer reaches {@link #FAR_MOVED} cells beyond the layer, so it still covers the layer until the
     * camera has gone far enough to ask again.
     */
    private void work(ClientLevel asking, double x, double z, int radius, boolean wholeRange, int asked, Wish wish) {
        if (wholeRange || far == null || farGeneration != asked) {
            far = AlmanacCells.ask(asking, x, z, Math.min(radius + FAR_MOVED + 2, 512));
            farGeneration = asked;
        }
        AlmanacCells.Answer near = radius <= NEAR_RADIUS ? far : AlmanacCells.ask(asking, x, z, NEAR_RADIUS);
        if (near == null) {
            return;
        }
        double[] wind = AlmanacCells.wind(asking, near.weatherTick());
        Grid earlier = ready;
        Grid laidOut = sameCellsAs(layOut(near, far, radius, wind[0], wind[1]), earlier);
        laidOut = withFaces(laidOut, earlier, x, z, wish);
        if (generation.get() == asked) {
            ready = laidOut;
        }
    }

    /**
     * The layers' cells round the near answer's middle, out to {@code radius}: the near answer where
     * it reaches, the whole-range answer beyond (both are on the wind's grid, so a cell is the same
     * cell in either), each cell's open sides and whether it is storm cloud; the second layer the
     * storm cells only, about half of them.
     */
    static Grid layOut(AlmanacCells.Answer near, AlmanacCells.@Nullable Answer far, int radius, double windX, double windZ) {
        int centreX = near.firstCellX() + near.width() / 2;
        int centreZ = near.firstCellZ() + near.depth() / 2;
        int side = 2 * radius + 1;
        // One cell of margin all round, so the edge cells know their neighbours.
        int padded = side + 2;
        byte[] kinds = new byte[padded * padded];
        float[] shades = new float[padded * padded];
        for (int j = 0; j < padded; j++) {
            for (int i = 0; i < padded; i++) {
                int cellX = centreX - radius - 1 + i;
                int cellZ = centreZ - radius - 1 + j;
                AlmanacCells.Answer source = inside(near, cellX, cellZ) ? near : far;
                if (source == null || !inside(source, cellX, cellZ)) {
                    continue;
                }
                int at = (cellX - source.firstCellX()) + (cellZ - source.firstCellZ()) * source.width();
                kinds[i + j * padded] = source.kinds()[at];
                shades[i + j * padded] = source.shades()[at];
            }
        }
        byte[] lower = new byte[side * side];
        byte[] upper = new byte[side * side];
        boolean[] high = new boolean[padded * padded];
        for (int j = 0; j < padded; j++) {
            for (int i = 0; i < padded; i++) {
                byte kind = kinds[i + j * padded];
                if (kind == AlmanacCells.Answer.EDGE || kind == AlmanacCells.Answer.DECK) {
                    high[i + j * padded] = keepsUpper(centreX - radius - 1 + i, centreZ - radius - 1 + j);
                }
            }
        }
        for (int j = 0; j < side; j++) {
            for (int i = 0; i < side; i++) {
                int at = (i + 1) + (j + 1) * padded;
                if (kinds[at] != AlmanacCells.Answer.NONE) {
                    int flags = sides(kinds, at, padded);
                    if (shades[at] >= STORM_SHADE) {
                        flags |= STORM;
                    }
                    lower[i + j * side] = (byte) flags;
                }
                if (high[at]) {
                    upper[i + j * side] = (byte) (sidesOf(high, at, padded) | STORM);
                }
            }
        }
        return new Grid(centreX, centreZ, radius, near.cellSize(), lower, upper, near.originX(), near.originZ(), near.weatherTick(),
            windX, windZ, null, null);
    }

    /**
     * The new grid holding the earlier grid's arrays when its cells are the same: most refreshes
     * change nothing (the fair-weather clumps ride the wind's grid, and storms change shape slowly),
     * and the layers build their faces again only for other arrays. The origin is still the new one.
     */
    static Grid sameCellsAs(Grid laidOut, @Nullable Grid earlier) {
        if (earlier == null || earlier.centreX() != laidOut.centreX() || earlier.centreZ() != laidOut.centreZ()
            || earlier.radius() != laidOut.radius()) {
            return laidOut;
        }
        byte[] lower = Arrays.equals(earlier.lower(), laidOut.lower()) ? earlier.lower() : laidOut.lower();
        byte[] upper = Arrays.equals(earlier.upper(), laidOut.upper()) ? earlier.upper() : laidOut.upper();
        return new Grid(laidOut.centreX(), laidOut.centreZ(), laidOut.radius(), laidOut.cellSize(), lower, upper, laidOut.originX(),
            laidOut.originZ(), laidOut.weatherTick(), laidOut.windX(), laidOut.windZ(), null, null);
    }

    /**
     * The grid with the layers' face lists written for the camera's cell now, so the render thread
     * only copies them in when it takes the cells up (writing them there took a millisecond or more
     * at a long cloud distance, at every refresh that changed a cell). Lists the earlier grid already
     * holds for the same cells and wish are kept.
     */
    private Grid withFaces(Grid grid, @Nullable Grid earlier, double x, double z, Wish wish) {
        int cellX = (int) Math.floor((x - grid.originX()) / grid.cellSize());
        int cellZ = (int) Math.floor((z - grid.originZ()) / grid.cellSize());
        CloudLayer.Faces lowerList = facesFor(grid, grid.lower(), earlier != null ? earlier.lowerFaces() : null, wish.lowerSide(), cellX, cellZ,
            wish);
        CloudLayer.Faces upperList = wish.twoLayers()
            ? facesFor(grid, grid.upper(), earlier != null ? earlier.upperFaces() : null, wish.upperSide(), cellX, cellZ, wish)
            : null;
        return grid.withFaces(lowerList, upperList);
    }

    private CloudLayer.Faces facesFor(Grid grid, byte[] cells, CloudLayer.@Nullable Faces earlier, CloudLayer.CameraSide side, int cellX,
                                      int cellZ, Wish wish) {
        if (earlier != null && earlier.fits(cells, cellX, cellZ, side, wish.fancy(), wish.radiusCells())) {
            return earlier;
        }
        int needed = CloudLayer.largestFaceBytes(wish.radiusCells());
        if (scratch == null || scratch.capacity() < needed) {
            scratch = ByteBuffer.allocate(needed);
        }
        return CloudLayer.facesFor(grid, cells, side, cellX, cellZ, wish.fancy(), wish.radiusCells(), scratch);
    }

    private static boolean inside(AlmanacCells.Answer answer, int cellX, int cellZ) {
        int i = cellX - answer.firstCellX();
        int j = cellZ - answer.firstCellZ();
        return i >= 0 && j >= 0 && i < answer.width() && j < answer.depth();
    }

    private static int sides(byte[] kinds, int at, int padded) {
        int flags = CloudShapes.FILLED;
        flags |= kinds[at - padded] == AlmanacCells.Answer.NONE ? CloudShapes.NORTH_OPEN : 0;
        flags |= kinds[at + 1] == AlmanacCells.Answer.NONE ? CloudShapes.EAST_OPEN : 0;
        flags |= kinds[at + padded] == AlmanacCells.Answer.NONE ? CloudShapes.SOUTH_OPEN : 0;
        flags |= kinds[at - 1] == AlmanacCells.Answer.NONE ? CloudShapes.WEST_OPEN : 0;
        return flags;
    }

    private static int sidesOf(boolean[] cloud, int at, int padded) {
        int flags = CloudShapes.FILLED;
        flags |= !cloud[at - padded] ? CloudShapes.NORTH_OPEN : 0;
        flags |= !cloud[at + 1] ? CloudShapes.EAST_OPEN : 0;
        flags |= !cloud[at + padded] ? CloudShapes.SOUTH_OPEN : 0;
        flags |= !cloud[at - 1] ? CloudShapes.WEST_OPEN : 0;
        return flags;
    }

    /**
     * Whether a storm cell is in the second layer too: blobs a few cells across, from a hash of the
     * cell's place on the wind's grid in blocks of three, so the upper layer is broken cloud over the
     * storms that keeps its shape as it travels.
     */
    static boolean keepsUpper(int cellX, int cellZ) {
        return hash(Math.floorDiv(cellX, 3), Math.floorDiv(cellZ, 3)) < UPPER_KEEPS;
    }

    /** A number in [0, 1) fixed to a place on the wind's grid. */
    private static double hash(long x, long z) {
        long hash = x * 0x9E3779B97F4A7C15L ^ z * 0xC2B2AE3D27D4EB4FL;
        hash ^= hash >>> 31;
        hash *= 0xBF58476D1CE4E5B9L;
        hash ^= hash >>> 29;
        return (hash >>> 11) * 0x1.0p-53;
    }

    private void forget() {
        generation.incrementAndGet();
        level = null;
        shown = null;
        ready = null;
        askedCellX = Integer.MIN_VALUE;
        askedTick = Double.NEGATIVE_INFINITY;
        farTick = Double.NEGATIVE_INFINITY;
    }
}
