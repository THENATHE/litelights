package com.thenathe.litelights.render.feature.farterrain.land;

import java.util.Arrays;

/**
 * The open hollows along a tile's four edges: in each edge column, the air under the column's top
 * that isn't a closed cave (a lit cave, the shade under an overhang, an arch or a canopy) with the
 * light it holds. A tile knows only the tops of the columns across its edges ({@link EdgeTops}),
 * so it drew its side faces there only from the neighbour's top up: rock beside a hollow across the
 * edge had no face, and through the hollow one saw through the land. With these the rock's face
 * toward the hollow is drawn. A closed cave's dark air needs none: the tile holding it walls it off
 * at its own edge.
 *
 * <p>Worked out from a tile as stored ({@link FarMesher#edgeHollows}), never stored itself. Each
 * column with a hollow holds its rows from its lowest hollow up to its highest only.
 */
public final class EdgeHollows {
    /** No hollows anywhere: a tile meshed as it was before these were known. */
    public static final EdgeHollows NONE = new EdgeHollows(new short[4 * TileVoxels.SIZE][]);

    /** Tells closed dark air (a cave nobody sees into) by column and row. */
    interface ClosedAir {
        boolean closed(int column, int y);
    }

    /**
     * Per edge column (edge * 32 + place along it): null with no hollow, else {@code [lowest
     * hollow row, then per row from there up: 0 where it isn't hollow, else the air's light + 1]}.
     */
    private final short[][] rows;

    private EdgeHollows(short[][] rows) {
        this.rows = rows;
    }

    /** The hollows along the tile's own edges ({@link EdgeTops} order), from its kinds, its columns' tops and its closed air. */
    static EdgeHollows of(TileVoxels tile, byte[] kinds, int[] tops, ClosedAir closed) {
        short[][] rows = new short[4 * TileVoxels.SIZE][];
        boolean any = false;
        for (int edge = 0; edge < 4; edge++) {
            for (int along = 0; along < TileVoxels.SIZE; along++) {
                int x = edge == EdgeTops.WEST ? 0 : edge == EdgeTops.EAST ? TileVoxels.SIZE - 1 : along;
                int z = edge == EdgeTops.NORTH ? 0 : edge == EdgeTops.SOUTH ? TileVoxels.SIZE - 1 : along;
                short[] column = hollowsOf(tile, kinds, tops, closed, TileVoxels.column(x, z));
                rows[edge * TileVoxels.SIZE + along] = column;
                any |= column != null;
            }
        }
        return any ? new EdgeHollows(rows) : NONE;
    }

    private static short[] hollowsOf(TileVoxels tile, byte[] kinds, int[] tops, ClosedAir closed, int column) {
        int top = Math.min(tops[column], tile.height);
        int lowest = -1;
        int highest = -1;
        for (int y = top - 1; y >= 0; y--) {
            if (open(kinds, closed, column, y)) {
                highest = highest < 0 ? y : highest;
                lowest = y;
            }
        }
        if (lowest < 0) {
            return null;
        }
        short[] found = new short[highest - lowest + 2];
        found[0] = (short) lowest;
        for (int y = lowest; y <= highest; y++) {
            if (open(kinds, closed, column, y)) {
                found[1 + y - lowest] = (short) ((tile.light[column + y * TileVoxels.COLUMNS] & 0xFF) + 1);
            }
        }
        return found;
    }

    private static boolean open(byte[] kinds, ClosedAir closed, int column, int y) {
        return kinds[column + y * TileVoxels.COLUMNS] == BlockKinds.AIR && !closed.closed(column, y);
    }

    /**
     * What a tile sees across its edges: for each of its edges, the hollows of the neighbour's edge
     * facing it ({@code null} for a neighbour not known).
     */
    public static EdgeHollows across(EdgeHollows north, EdgeHollows south, EdgeHollows west, EdgeHollows east) {
        short[][] rows = new short[4 * TileVoxels.SIZE][];
        copyEdge(north, EdgeTops.SOUTH, rows, EdgeTops.NORTH);
        copyEdge(south, EdgeTops.NORTH, rows, EdgeTops.SOUTH);
        copyEdge(west, EdgeTops.EAST, rows, EdgeTops.WEST);
        copyEdge(east, EdgeTops.WEST, rows, EdgeTops.EAST);
        return new EdgeHollows(rows);
    }

    private static void copyEdge(EdgeHollows from, int fromEdge, short[][] into, int intoEdge) {
        if (from != null) {
            System.arraycopy(from.rows, fromEdge * TileVoxels.SIZE, into, intoEdge * TileVoxels.SIZE, TileVoxels.SIZE);
        }
    }

    /** The light of the hollow at this row of an edge column (0 to 255), or -1 where there is none. */
    public int light(int edge, int along, int row) {
        short[] column = rows[edge * TileVoxels.SIZE + along];
        if (column == null) {
            return -1;
        }
        int at = 1 + row - column[0];
        if (at < 1 || at >= column.length || column[at] == 0) {
            return -1;
        }
        return column[at] - 1;
    }

    /** Whether any edge has a hollow. */
    public boolean any() {
        for (short[] column : rows) {
            if (column != null) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof EdgeHollows hollows && Arrays.deepEquals(rows, hollows.rows);
    }

    @Override
    public int hashCode() {
        return Arrays.deepHashCode(rows);
    }
}
