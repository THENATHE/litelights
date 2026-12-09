package com.thenathe.layeredclouds;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Which chunks of each level are drawn round the camera, and how wide their boxes are: the grid's
 * own cells near the camera, and boxes twice as wide each time the distance doubles past
 * {@link #FINE_CELLS} cells, out to the reach. Chosen as a quadtree over fixed chunks of cloud
 * space, so a chunk at a given width is the same chunk whenever it is chosen. A box seen far off
 * is about as big on screen as a near one, so the far clouds cost about what the near ones do.
 *
 * <p>Since 1.4.0 the player chooses how far the full-size boxes reach (the detail, a percentage of
 * {@link #FINE_CELLS}); 100 % is what every earlier version drew.
 */
public final class LayeredChunks {
    /** Boxes stay the grid's own size out to about this many cells from the camera. */
    static final int FINE_CELLS = 160;
    /**
     * The detail, as a percentage of {@link #FINE_CELLS}: how far the full-size boxes reach before they widen with the
     * distance. Each step up puts more boxes in view, roughly the square of the percentage's growth near the camera.
     *
     * @since 1.4.0
     */
    public static final int DEFAULT_DETAIL = 100;
    /** @since 1.4.0 */
    public static final int LEAST_DETAIL = 50;
    /** @since 1.4.0 */
    public static final int MOST_DETAIL = 300;
    /** The widest boxes, as a shift: 16 cells. */
    static final int WIDEST_SHIFT = 4;

    private LayeredChunks() {
    }

    /** A chosen chunk and, for its four borders (north, south, west, east), whether the chunk beside is drawn at another width. */
    public record Chosen(ChunkKey key, boolean[] openSides) {
    }

    /**
     * The chunks of one grid to draw.
     *
     * @param cameraX the camera in cloud space
     * @param reach   how far the clouds reach, in blocks
     */
    public static List<Chosen> select(int grid, double cameraX, double cameraZ, double reach) {
        return select(grid, cameraX, cameraZ, reach, DEFAULT_DETAIL);
    }

    /**
     * The chunks of one grid to draw, with the full-size boxes reaching {@code detail} percent of {@link #FINE_CELLS}.
     *
     * @since 1.4.0
     */
    public static List<Chosen> select(int grid, double cameraX, double cameraZ, double reach, int detail) {
        double fineCells = FINE_CELLS * Math.clamp(detail, LEAST_DETAIL, MOST_DETAIL) / 100.0;
        int cell = LayeredLevels.grid(grid).cell();
        double topWidth = (double) ChunkKey.CELLS * (1 << WIDEST_SHIFT) * cell;
        int fromX = (int) Math.floor((cameraX - reach) / topWidth);
        int toX = (int) Math.floor((cameraX + reach) / topWidth);
        int fromZ = (int) Math.floor((cameraZ - reach) / topWidth);
        int toZ = (int) Math.floor((cameraZ + reach) / topWidth);
        List<ChunkKey> keys = new ArrayList<>();
        for (int z = fromZ; z <= toZ; z++) {
            for (int x = fromX; x <= toX; x++) {
                split(new ChunkKey(grid, WIDEST_SHIFT, x, z), cameraX, cameraZ, reach, fineCells, keys);
            }
        }
        Set<ChunkKey> chosen = new HashSet<>(keys);
        List<Chosen> result = new ArrayList<>(keys.size());
        for (ChunkKey key : keys) {
            boolean[] open = {
                !chosen.contains(key.beside(0, -1)), !chosen.contains(key.beside(0, 1)),
                !chosen.contains(key.beside(-1, 0)), !chosen.contains(key.beside(1, 0))
            };
            result.add(new Chosen(key, open));
        }
        return result;
    }

    private static void split(ChunkKey key, double cameraX, double cameraZ, double reach, double fineCells, List<ChunkKey> into) {
        double distance = distanceTo(key, cameraX, cameraZ);
        if (distance > reach) {
            return;
        }
        int cell = LayeredLevels.grid(key.grid()).cell();
        // A chunk splits into four of half its box width while the camera is nearer than the
        // distance at which the narrower boxes would end.
        if (key.shift() > 0 && distance < fineCells * cell * (1 << (key.shift() - 1))) {
            int childShift = key.shift() - 1;
            for (int dz = 0; dz < 2; dz++) {
                for (int dx = 0; dx < 2; dx++) {
                    split(new ChunkKey(key.grid(), childShift, key.x() * 2 + dx, key.z() * 2 + dz), cameraX, cameraZ, reach, fineCells,
                        into);
                }
            }
            return;
        }
        into.add(key);
    }

    /** How far the camera is from the nearest point of a chunk, across the ground. */
    static double distanceTo(ChunkKey key, double cameraX, double cameraZ) {
        double minX = key.minX();
        double minZ = key.minZ();
        double width = key.widthBlocks();
        double dx = Math.max(0.0, Math.max(minX - cameraX, cameraX - (minX + width)));
        double dz = Math.max(0.0, Math.max(minZ - cameraZ, cameraZ - (minZ + width)));
        return Math.sqrt(dx * dx + dz * dz);
    }
}
