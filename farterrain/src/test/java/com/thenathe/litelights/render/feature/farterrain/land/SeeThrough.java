package com.thenathe.litelights.render.feature.farterrain.land;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Looks for holes in far land's meshes: three by three tiles of one level meshed as the session
 * meshes them (each against its neighbours' edge tops), then straight lines of sight cast at the
 * middle tile from the open sky. Water and plants are see-through; an opaque face stops a line
 * when the line crosses its plane from the side it faces. A line that goes into a whole voxel
 * without crossing such a face has looked through the land's shell: a hole, through which the
 * game would show the sky or land far behind.
 *
 * <p>Each hole is named by what the line passed through before it ({@link #kindOf}), so a hole
 * can be told apart by cause: the edge between two tiles, dark air entered from block-lit air or
 * from water, water with no light in it, and so on.
 */
public final class SeeThrough {
    public static final int TILES = 3;
    public static final int SPAN = TileVoxels.SIZE * TILES;

    /** A hole: the voxel the line went into, how it got there, and the line's direction. */
    public record Hole(int x, int y, int z, String kind, double dx, double dy, double dz) {
    }

    private final int height;
    private final TileVoxels[] tiles;
    private final byte[][] kinds;
    private final FarMesh[] meshes;
    private final int[] tops = new int[SPAN * SPAN];
    private final long[] faces;
    /** Water's faces: far water is drawn over what lies behind its surface, so a line through it is covered. */
    private final long[] waterFaces;

    private static EdgeHollows hollowsAt(EdgeHollows[] hollows, int tx, int tz) {
        return tx < 0 || tz < 0 || tx >= TILES || tz >= TILES ? null : hollows[tx + tz * TILES];
    }

    private SeeThrough(TileVoxels[] tiles, FaceLooks looks, boolean caveCulling, boolean withHollows) {
        this.tiles = tiles;
        int rows = 0;
        for (TileVoxels tile : tiles) {
            if (tile != null) {
                rows = tile.height;
            }
        }
        height = rows;
        kinds = new byte[tiles.length][];
        meshes = new FarMesh[tiles.length];
        faces = new long[(int) (((long) SPAN * SPAN * height * 6 + 63) >>> 6)];
        waterFaces = new long[faces.length];
        FarMesher mesher = new FarMesher();
        EdgeHollows[] hollows = new EdgeHollows[tiles.length];
        for (int i = 0; i < tiles.length; i++) {
            hollows[i] = tiles[i] == null || !withHollows ? null : mesher.edgeHollows(tiles[i], looks, caveCulling);
        }
        for (int i = 0; i < tiles.length; i++) {
            if (tiles[i] == null) {
                continue;
            }
            kinds[i] = tiles[i].kinds(looks);
            int tx = i % TILES;
            int tz = i / TILES;
            EdgeHollows across = EdgeHollows.across(hollowsAt(hollows, tx, tz - 1), hollowsAt(hollows, tx, tz + 1), hollowsAt(hollows, tx - 1, tz),
                hollowsAt(hollows, tx + 1, tz));
            meshes[i] = mesher.mesh(tiles[i], outside(i, looks), across, looks, caveCulling, FarMesher.NO_LIGHT_FLOOR, false);
            addFaces(i, meshes[i]);
        }
        for (int z = 0; z < SPAN; z++) {
            for (int x = 0; x < SPAN; x++) {
                int top = TileVoxels.UNKNOWN_TOP;
                TileVoxels tile = tileAt(x, z);
                if (tile != null) {
                    top = tile.top(x % TileVoxels.SIZE, z % TileVoxels.SIZE, looks);
                }
                tops[x + z * SPAN] = top;
            }
        }
    }

    /** Three by three tiles of one level, west to east then north to south; null for land never seen. */
    public static SeeThrough of(TileVoxels[] tiles, FaceLooks looks, boolean caveCulling) {
        return of(tiles, looks, caveCulling, true);
    }

    /** As above; without {@code withHollows} each tile is meshed knowing only the tops across its edges, as up to 1.3.3. */
    public static SeeThrough of(TileVoxels[] tiles, FaceLooks looks, boolean caveCulling, boolean withHollows) {
        if (tiles.length != TILES * TILES) {
            throw new IllegalArgumentException("Nine tiles, not " + tiles.length);
        }
        return new SeeThrough(tiles, looks, caveCulling, withHollows);
    }

    public FarMesh mesh(int tileX, int tileZ) {
        return meshes[tileX + tileZ * TILES];
    }

    private EdgeTops outside(int i, BlockKinds looks) {
        int tx = i % TILES;
        int tz = i / TILES;
        int[][] tops = new int[4][];
        tops[EdgeTops.NORTH] = edge(tx, tz - 1, EdgeTops.SOUTH, looks);
        tops[EdgeTops.SOUTH] = edge(tx, tz + 1, EdgeTops.NORTH, looks);
        tops[EdgeTops.WEST] = edge(tx - 1, tz, EdgeTops.EAST, looks);
        tops[EdgeTops.EAST] = edge(tx + 1, tz, EdgeTops.WEST, looks);
        return new EdgeTops(tops);
    }

    private int[] edge(int tx, int tz, int side, BlockKinds looks) {
        if (tx < 0 || tz < 0 || tx >= TILES || tz >= TILES || tiles[tx + tz * TILES] == null) {
            return EdgeTops.UNKNOWN.tops()[side];
        }
        return tiles[tx + tz * TILES].edgeTops(looks).tops()[side];
    }

    /** Every opaque face the mesh draws whole, by voxel and direction. */
    private void addFaces(int i, FarMesh mesh) {
        int originX = (i % TILES) * TileVoxels.SIZE;
        int originZ = (i / TILES) * TileVoxels.SIZE;
        int[] quads = mesh.quads();
        addFaces(originX, originZ, quads, mesh.firstQuad()[FarMesh.WATER], mesh.quadCount()[FarMesh.WATER], waterFaces);
        for (int face = 0; face < 6; face++) {
            addFaces(originX, originZ, quads, mesh.firstQuad()[face], mesh.quadCount()[face], faces);
        }
    }

    private void addFaces(int originX, int originZ, int[] quads, int first, int count, long[] into) {
        for (int q = first; q < first + count; q++) {
            int offset = q * FarQuad.INTS;
            if (FarQuad.detail(quads, offset) && !wholeFace(FarQuad.part(quads, offset))) {
                continue;
            }
            int x = FarQuad.x(quads, offset);
            int y = FarQuad.y(quads, offset);
            int z = FarQuad.z(quads, offset);
            int extentA = FarQuad.extentA(quads, offset);
            int extentB = FarQuad.extentB(quads, offset);
            int face = FarQuad.face(quads, offset);
            for (int a = 0; a < extentA; a++) {
                for (int b = 0; b < extentB; b++) {
                    int vx = x;
                    int vy = y;
                    int vz = z;
                    if (face == FarQuad.UP || face == FarQuad.DOWN) {
                        vx += a;
                        vz += b;
                    } else if (face == FarQuad.NORTH || face == FarQuad.SOUTH) {
                        vx += a;
                        vy += b;
                    } else {
                        vz += a;
                        vy += b;
                    }
                    setFace(into, originX + vx, vy, originZ + vz, face);
                }
            }
        }
    }

    private static boolean wholeFace(int part) {
        return FarQuad.partSpansA(part) && FarQuad.partSpansB(part) && (part >>> 16 & 15) == 0;
    }

    private long faceBit(int x, int y, int z, int face) {
        return (((long) y * SPAN + z) * SPAN + x) * 6 + face;
    }

    private void setFace(long[] into, int x, int y, int z, int face) {
        if (y < 0 || y >= height) {
            return;
        }
        long bit = faceBit(x, y, z, face);
        into[(int) (bit >>> 6)] |= 1L << (bit & 63);
    }

    public boolean hasFace(int x, int y, int z, int face) {
        return hasFace(faces, x, y, z, face);
    }

    private boolean hasFace(long[] in, int x, int y, int z, int face) {
        long bit = faceBit(x, y, z, face);
        return (in[(int) (bit >>> 6)] & 1L << (bit & 63)) != 0;
    }

    private TileVoxels tileAt(int x, int z) {
        return tiles[x / TileVoxels.SIZE + z / TileVoxels.SIZE * TILES];
    }

    private int tileIndex(int x, int z) {
        return x / TileVoxels.SIZE + z / TileVoxels.SIZE * TILES;
    }

    /** What a voxel is to a line of sight: S open sky, L sky-lit air, B air lit by blocks only, D dark air, W water, X whole, ? unseen. */
    char medium(int x, int y, int z) {
        TileVoxels tile = tileAt(x, z);
        if (tile == null) {
            return '?';
        }
        int lx = x % TileVoxels.SIZE;
        int lz = z % TileVoxels.SIZE;
        if (!tile.known(lx, lz)) {
            return '?';
        }
        int index = TileVoxels.index(lx, y, lz);
        byte kind = kinds[tileIndex(x, z)][index];
        if (kind == BlockKinds.WATER) {
            return 'W';
        }
        if (kind == BlockKinds.SOLID) {
            return 'X';
        }
        if (y > tops[x + z * SPAN]) {
            return 'S';
        }
        int light = tile.light[index] & 0xFF;
        if (light == 0) {
            return 'D';
        }
        return tile.skyLight(index) > 0 ? 'L' : 'B';
    }

    /**
     * Casts {@code rays} lines of sight from the open sky at random voxels of the middle tile near
     * its land's surface, at elevations from {@code minPitch} to {@code maxPitch} degrees.
     */
    public List<Hole> cast(Random random, int rays, double minPitch, double maxPitch) {
        List<Hole> holes = new ArrayList<>();
        for (int ray = 0; ray < rays; ray++) {
            int tx = TileVoxels.SIZE + random.nextInt(TileVoxels.SIZE);
            int tz = TileVoxels.SIZE + random.nextInt(TileVoxels.SIZE);
            int top = tops[tx + tz * SPAN];
            if (top < 0) {
                continue;
            }
            int depth = Math.max(4, 48 >> Math.min(tiles[4].level, 3));
            double ty = Math.max(0, top - random.nextInt(depth)) + random.nextDouble();
            double yaw = random.nextDouble() * Math.PI * 2;
            double pitch = Math.toRadians(minPitch + random.nextDouble() * (maxPitch - minPitch));
            double dx = Math.cos(yaw) * Math.cos(pitch);
            double dz = Math.sin(yaw) * Math.cos(pitch);
            double dy = -Math.sin(pitch);
            Hole hole = castOne(tx + random.nextDouble(), ty, tz + random.nextDouble(), dx, dy, dz);
            if (hole != null) {
                holes.add(hole);
            }
        }
        return holes;
    }

    /** One line of sight toward (x, y, z) along (dx, dy, dz), from where it enters the three tiles' box. */
    public Hole castOne(double targetX, double targetY, double targetZ, double dx, double dy, double dz) {
        double far = 4 * SPAN + height;
        double ox = targetX - dx * far;
        double oy = targetY - dy * far;
        double oz = targetZ - dz * far;
        double enter = 0;
        double leave = Double.MAX_VALUE;
        double[] origin = {ox, oy, oz};
        double[] direction = {dx, dy, dz};
        double[] limit = {SPAN, height, SPAN};
        for (int axis = 0; axis < 3; axis++) {
            if (Math.abs(direction[axis]) < 1e-12) {
                if (origin[axis] < 0 || origin[axis] > limit[axis]) {
                    return null;
                }
                continue;
            }
            double t0 = (0 - origin[axis]) / direction[axis];
            double t1 = (limit[axis] - origin[axis]) / direction[axis];
            enter = Math.max(enter, Math.min(t0, t1));
            leave = Math.min(leave, Math.max(t0, t1));
        }
        if (enter >= leave) {
            return null;
        }
        double px = ox + dx * (enter + 1e-7);
        double py = oy + dy * (enter + 1e-7);
        double pz = oz + dz * (enter + 1e-7);
        int x = clamp((int) Math.floor(px), SPAN);
        int y = clamp((int) Math.floor(py), height);
        int z = clamp((int) Math.floor(pz), SPAN);
        if (medium(x, y, z) != 'S') {
            // The line starts inside land at the box's side: no view from outside.
            return null;
        }
        int stepX = dx > 0 ? 1 : -1;
        int stepY = dy > 0 ? 1 : -1;
        int stepZ = dz > 0 ? 1 : -1;
        double deltaX = Math.abs(1 / dx);
        double deltaY = Math.abs(1 / dy);
        double deltaZ = Math.abs(1 / dz);
        double maxX = (dx > 0 ? x + 1 - px : px - x) * deltaX;
        double maxY = (dy > 0 ? y + 1 - py : py - y) * deltaY;
        double maxZ = (dz > 0 ? z + 1 - pz : pz - z) * deltaZ;
        StringBuilder path = new StringBuilder();
        List<Boolean> edges = new ArrayList<>();
        char last = 'S';
        for (int steps = 0; steps < 4 * (SPAN * 2 + height); steps++) {
            int face;
            int nx = x;
            int ny = y;
            int nz = z;
            if (maxX < maxY && maxX < maxZ) {
                nx += stepX;
                maxX += deltaX;
                face = stepX > 0 ? FarQuad.WEST : FarQuad.EAST;
            } else if (maxY < maxZ) {
                ny += stepY;
                maxY += deltaY;
                face = stepY > 0 ? FarQuad.DOWN : FarQuad.UP;
            } else {
                nz += stepZ;
                maxZ += deltaZ;
                face = stepZ > 0 ? FarQuad.NORTH : FarQuad.SOUTH;
            }
            if (nx < 0 || nz < 0 || nx >= SPAN || nz >= SPAN || ny < 0 || ny >= height) {
                return null;
            }
            if (hasFace(nx, ny, nz, face) || hasFace(waterFaces, nx, ny, nz, face)) {
                return null;
            }
            boolean acrossEdge = tileIndex(x, z) != tileIndex(nx, nz);
            char next = medium(nx, ny, nz);
            if (next == 'X') {
                if (!inMiddle(nx, nz) && !inMiddle(x, z)) {
                    return null;
                }
                return new Hole(nx, ny, nz, kindOf(path, edges, last, acrossEdge), dx, dy, dz);
            }
            if (next == '?') {
                return null;
            }
            if (next != last || acrossEdge) {
                path.append(next);
                edges.add(acrossEdge);
            }
            last = next;
            x = nx;
            y = ny;
            z = nz;
        }
        return null;
    }

    private static boolean inMiddle(int x, int z) {
        return x >= TileVoxels.SIZE && x < 2 * TileVoxels.SIZE && z >= TileVoxels.SIZE && z < 2 * TileVoxels.SIZE;
    }

    /**
     * A hole's cause, as far as the line tells it: where the line first went into dark air and from
     * what ("dark from B", "dark from W at edge"); without dark air, the medium the line went into
     * the land from ("solid from L at edge").
     */
    private static String kindOf(CharSequence path, List<Boolean> edges, char last, boolean acrossEdge) {
        for (int i = 0; i < path.length(); i++) {
            if (path.charAt(i) == 'D') {
                char before = i == 0 ? 'S' : path.charAt(i - 1);
                if (before == 'D') {
                    before = i > 1 ? path.charAt(i - 2) : 'S';
                }
                return "dark from " + before + (edges.get(i) ? " at edge" : "");
            }
        }
        return "solid from " + last + (acrossEdge ? " at edge" : "");
    }

    private static int clamp(int value, int size) {
        return Math.max(0, Math.min(size - 1, value));
    }

    /** Holes counted by kind, most first. */
    public static Map<String, Integer> byKind(List<Hole> holes) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (Hole hole : holes) {
            counts.merge(hole.kind(), 1, Integer::sum);
        }
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort((a, b) -> b.getValue() - a.getValue());
        Map<String, Integer> result = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : sorted) {
            result.put(entry.getKey(), entry.getValue());
        }
        return result;
    }
}
