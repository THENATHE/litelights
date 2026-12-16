package com.thenathe.litelights.render.feature.farterrain.land;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Turns a tile's voxels into quads. A face is drawn where a whole voxel meets something that
 * doesn't cover it (water where water meets air), and faces alike (same appearance, tint and
 * light) are merged greedily into rectangles, slice by slice, one direction at a time.
 *
 * <p><b>Full detail.</b> At level 0 a block that isn't a whole voxel is drawn in its own shape
 * ({@link FarShape}): each of its boxes' faces, merged along an axis only where they cover the
 * whole block across it (a row of slab tops is one quad, a row of fence posts is not), and a
 * plant as two crossed cards in a bucket of their own ({@link FarMesh#CARDS}). Coarser levels
 * are whole voxels only.
 *
 * <p><b>Under water.</b> Water is see-through, so the land under water open to the sky is drawn
 * too (not under ice), lit as the water over it is: sky light fades a level a block down through water, so the floor of deep water goes
 * dark and is left out like a closed cave, where the water's own depth colour hides it anyway.
 * Deep water is capped where its light runs out ({@link #DEEP_CAP_MIN_BLOCKS} down at least) by a
 * level face of the tile's commonest sea floor block in a deep floor's dim light, so neither lit
 * caves under the sea floor nor anything beyond shows through the water. A column with nothing
 * solid under its water gets no cap.
 * Water's faces go in a bucket of their own ({@link FarMesh#WATER}).
 *
 * <p><b>Lights.</b> Every block that gives off a strong light, and at coarse levels (where torches
 * and lanterns are gone) every voxel lit almost fully by one, is gathered into cells of four voxels
 * a side, and each cell becomes one point ({@link FarMesh#LIGHTS}) at its brightest light, as
 * strong as the lights in it together, so a village, a lava lake or a lit cave mouth shows at
 * night at any distance.
 *
 * <p><b>Caves.</b> In a dimension with sky light, a face whose air has no light at all (no sky
 * light, no block light) belongs to a closed cave nobody far away can see, and is left out. That
 * keeps the quads to the land's outer shell. Where such dark air meets air the sky lights (a cave
 * mouth, an arch or an overhang, as far in as the light reaches), the dark air is closed there by
 * a face of the tile's commonest rock, unlit: seen from outside, the cave goes dark rather than
 * open onto the sky behind the hill, whose faces turned away are never drawn. Dark air on the
 * tile's edge is closed the same way toward any land seen across it, whose light this tile can't
 * see: a cave lit from the neighbour's side ends in a wall at the edge instead of a hole.
 * Dark air within {@link #SHADE_REACH_BLOCKS} of sky-lit air, under its column's top, is shade
 * rather than a closed cave: the shade under an overhang, a floating platform or a broad arch, and
 * the first stretch of a cave past its mouth's light. Its faces are drawn as they are, unlit, so
 * the shade under a wide overhang reads as dark ground with the light beyond it rather than as a
 * dark block, and a cave's wall stands that much further in. Dark air straight under a thin cover
 * ({@link #THIN_COVER_BLOCKS}, on the three finest levels) is shade however far it lies from the
 * light: the middle of a floating platform or a broad roof whose shade runs across tiles, where
 * the walk can't follow it.
 *
 * <p><b>Steps.</b> At coarse levels a voxel's top is drawn where its land really ends (its inset,
 * {@link TileVoxels#inset}), so two whole voxels side by side can end at different heights. The
 * higher one's side is drawn against the lower one there, down to the row's bottom, so a slope
 * within one row of voxels is a staircase, not a stack of loose planes.
 *
 * <p><b>Borders.</b> A face on a tile's edge looks across at the neighbour tile's edge column
 * ({@link EdgeTops}). It is drawn from the neighbour's top up (the neighbour's own top row
 * included, which the neighbour covers when both are drawn at this level and which closes the
 * crack when the neighbour is drawn coarser); water's only above the neighbour's top, as a skirt
 * under see-through water would show through it. Under the neighbour's top it is drawn where the
 * neighbour's edge column is hollow ({@link EdgeHollows}: a cave or the shade under an overhang
 * running up to the edge), lit as the hollow's air, so the rock at the far side of a hollow that
 * ends on the edge has its face and nobody sees through the land there. Toward land never seen,
 * the edge is a wall down to {@link #UNSEEN_WALL_BLOCKS} under the column's top, like the edge of
 * the game's own land, and below that a curtain of rock down past the tile's lowest lit cave: the
 * column's own blocks where they are solid and the tile's commonest rock across a cave's mouth, so
 * no lit cave deeper than the wall shows from outside.
 *
 * <p><b>Snow at its height.</b> On the two finest levels ({@link #SNOW_LEVELS}) the snow a column was
 * seen with raises its top by its layers, an eighth of a block each (FarQuad's snow), the top edges
 * of that voxel's sides with it: a thin cover folded onto the block under it ({@link Covers}), and at
 * level 0 deeper snow standing on a whole block too, meshed as that block's snow rather than as a
 * box of its own. Where a top meets a lower one in the same row (less snow, or ice, which far snow
 * never raises) its side is drawn down to the row's bottom, behind the neighbour, as a coarse
 * level's step is, so no gap opens. A shaped block standing open to the sky among such snow (stairs,
 * slabs, walls) gets a layer on its tops, as the near fake snow gives it. Further out a layer is under
 * a pixel and snow stays a look.
 */
public final class FarMesher {
    /** How far down a wall toward land never seen reaches, in blocks. */
    public static final int UNSEEN_WALL_BLOCKS = 16;
    /** How far dark air next to sky-lit air counts as shade, drawn as it is, in blocks (a voxel at least). */
    public static final int SHADE_REACH_BLOCKS = 16;
    /**
     * Dark air whose cover overhead is this thick or thinner, in blocks, is shade wherever it is: a
     * roof, platform or canopy rather than a cave's rock. In whole voxels, so only on levels 0 to 2.
     */
    public static final int THIN_COVER_BLOCKS = 4;
    /** Deep water is capped only this far under its surface or further, so a cap never sits at the surface. */
    static final int DEEP_CAP_MIN_BLOCKS = 8;
    /**
     * The light of the cap over deep water: sky light 4, the little that the near terrain's deep
     * floors show under near water (far_land.fsh, lite_far_deep_floor).
     */
    static final int DEEP_CAP_LIGHT = 4 << 4;
    /**
     * The levels whose snow is meshed at its height: 0 and 1, about the first kilometre, where a
     * layer of snow is still more than a pixel.
     */
    static final int SNOW_LEVELS = 2;
    /** Columns this far round a shaped block, and rows above or below it, are looked at for snow that would lie on it too. */
    static final int SNOWED_REACH = 2;
    private static final long FACE = 1L << 63;
    /** Where a face key keeps a top's snow in eighths ({@link FarQuad#MAX_SNOW} at most), or a detail face's snowed flag. */
    private static final int SNOW_SHIFT = 60;
    private static final int[] OPPOSITE = {FarQuad.UP, FarQuad.DOWN, FarQuad.SOUTH, FarQuad.NORTH, FarQuad.EAST, FarQuad.WEST};
    /** A whole plant card: corner to corner, the block's full height. */
    private static final int CARD_PART = FarQuad.detailPart(0, 16, 0, 16, 0);

    private int[] output = new int[4096 * FarQuad.INTS];
    private int quads;
    private long[] mask = new long[0];
    /** Per mask cell, a detail face's place within its block ({@link FarQuad#detailPart}). */
    private int[] parts = new int[0];
    /** The tile being meshed: each voxel's kind. */
    private byte[] kinds = new byte[0];
    /** At level 0, each voxel's shape type ({@link FarShape}); null at coarser levels. */
    private byte[] shapes;
    /** At level 0, the voxels drawn as boxes, in index order. */
    private int[] partials = new int[0];
    private int partialCount;
    private int[] sliceStarts = new int[0];
    private int[] bySlice = new int[0];
    /** The lowest row the curtain toward land never seen reaches; above every row when there is none. */
    private int curtainBottom;
    /** The rock the curtain shows across a cave's mouth: the tile's commonest solid block underground. */
    private int curtainRock;
    /**
     * Per column, bit sets over its rows ({@link #words} longs a column): where a whole voxel is,
     * where water is, where anything is that isn't air; and the faces one direction may have, so
     * only those are looked at. Most voxels are buried, and testing each in six directions was
     * nearly all of meshing's time.
     */
    private int words;
    private long[] wholeBits = new long[0];
    private long[] waterBits = new long[0];
    /** Whole voxels whose top is ice drawn with far water (FaceLooks.iceTop). */
    private long[] iceBits = new long[0];
    private long[] filledBits = new long[0];
    private long[] candidates = new long[0];
    /**
     * With cave culling: air with no light at all, and air the sky lights. Once the shade is
     * found ({@link #spreadShade}), dark air in the shade moves from the first to the second, so
     * the first is closed dark air and the second open air.
     */
    private long[] darkBits = new long[0];
    private long[] skyLitBits = new long[0];
    /** Dark air in the shade ({@link #SHADE_REACH_BLOCKS}), and a scratch copy while finding it. */
    private long[] shadeBits = new long[0];
    private long[] shadeScratch = new long[0];
    /** Water voxels whose top is the cap over deep water. */
    private long[] capBits = new long[0];
    /**
     * At level 0, whole voxels whose top doesn't end at their row's top (snow seen on it, or a snow
     * layer over air): their sides may show a step. Coarse levels look at every top for steps anyway.
     */
    private long[] snowBits = new long[0];
    /** At level 0, per column, the row of its top if snow was seen on it, else -1: what snows a shaped block ({@link #snowedShape}). */
    private int[] snowRows = new int[TileVoxels.COLUMNS];
    private boolean anySnowRows;
    /** The cap's look: the tile's commonest block under deep water; 0 with no cap. */
    private int capBlock;
    private boolean grassSides;
    /** The hollows in the edge columns across each edge, whose rock faces this tile draws. */
    private EdgeHollows across = EdgeHollows.NONE;
    /** The tile the air bits above (dark, sky-lit, shade) were last worked out for, and its columns' tops; null when stale. */
    private TileVoxels openAirTile;
    private int[] openAirTops;
    /** The tile's commonest solid block underground, for its curtain and its caves' walls; -1 until wanted. */
    private int commonRock;

    /**
     * @param outside      per edge (EdgeTops order), the tops of the columns across it, in this
     *                     tile's rows; {@link EdgeTops#UNKNOWN} where nothing is known
     * @param caveCulling  leave out faces on unlit air (dimensions with sky light)
     */
    public FarMesh mesh(TileVoxels tile, EdgeTops outside, FaceLooks looks, boolean caveCulling) {
        return mesh(tile, outside, looks, caveCulling, NO_LIGHT_FLOOR);
    }

    /**
     * As above, with no light points from light sources below {@code lightFloorY} (a world height:
     * the sea level in dimensions with sky light, so lava and lit caves under the sea and under
     * lakes don't glow through the water; {@link #NO_LIGHT_FLOOR} for none).
     */
    public FarMesh mesh(TileVoxels tile, EdgeTops outside, FaceLooks looks, boolean caveCulling, int lightFloorY) {
        return mesh(tile, outside, looks, caveCulling, lightFloorY, false);
    }

    /**
     * As above; with {@code grassSides} (Grass on all sides) a grass block's side takes the top's
     * look where the slope goes on in grass ({@link #slopeGoesOn}).
     */
    public FarMesh mesh(TileVoxels tile, EdgeTops outside, FaceLooks looks, boolean caveCulling, int lightFloorY, boolean grassSides) {
        return mesh(tile, outside, EdgeHollows.NONE, looks, caveCulling, lightFloorY, grassSides);
    }

    /**
     * As above, knowing the hollows of the edge columns across each edge ({@link EdgeHollows#across}),
     * so the rock beside a hollow across an edge has its face under the neighbour's top too.
     */
    public FarMesh mesh(TileVoxels tile, EdgeTops outside, EdgeHollows across, FaceLooks looks, boolean caveCulling, int lightFloorY,
                        boolean grassSides) {
        this.grassSides = grassSides;
        this.across = across;
        commonRock = -1;
        quads = 0;
        int[] firstQuad = new int[FarMesh.BUCKETS];
        int[] quadCount = new int[FarMesh.BUCKETS];
        kinds = tile.kinds(looks);
        shapes = tile.level == 0 ? shapeTypes(tile, looks) : null;
        if (shapes != null) {
            foldStandingSnow(tile, looks);
        }
        int[] tops = columnTops(tile, kinds);
        int lowest = Integer.MAX_VALUE;
        int highest = Integer.MIN_VALUE;
        partialCount = 0;
        clearBits(tile);
        capBlock = 0;
        for (int y = 0; y < tile.height; y++) {
            int word = y >>> 6;
            long bit = 1L << (y & 63);
            for (int column = 0; column < TileVoxels.COLUMNS; column++) {
                int index = column + y * TileVoxels.COLUMNS;
                byte kind = kinds[index];
                if (kind != BlockKinds.AIR || (shapes != null && shapes[index] != FarShape.NONE)) {
                    lowest = Math.min(lowest, y);
                    highest = Math.max(highest, y);
                }
                if (kind == BlockKinds.AIR && caveCulling) {
                    if (tile.light[index] == 0) {
                        darkBits[column * words + word] |= bit;
                    } else if (tile.skyLight(index) > 0) {
                        skyLitBits[column * words + word] |= bit;
                    }
                } else if (kind != BlockKinds.AIR) {
                    int at = column * words + word;
                    filledBits[at] |= bit;
                    if (kind == BlockKinds.WATER) {
                        waterBits[at] |= bit;
                    } else if (shapes == null || shapes[index] == FarShape.FULL) {
                        wholeBits[at] |= bit;
                        if (looks.iceTop(tile.states[index])) {
                            iceBits[at] |= bit;
                        }
                        // Only a voxel open above can carry snow: buried ones are skipped cheaply.
                        boolean openAbove = index + TileVoxels.COLUMNS >= kinds.length || kinds[index + TileVoxels.COLUMNS] == BlockKinds.AIR;
                        if (tile.level == 0 && openAbove && surfaceEighths(tile, looks, index) != 8) {
                            snowBits[at] |= bit;
                        }
                    }
                }
                if (shapes != null && shapes[index] == FarShape.BOXES) {
                    if (partialCount == partials.length) {
                        partials = Arrays.copyOf(partials, Math.max(256, partialCount * 2));
                    }
                    partials[partialCount++] = index;
                }
            }
        }
        if (lowest == Integer.MAX_VALUE) {
            return new FarMesh(new int[0], firstQuad, quadCount, 0, 0);
        }
        // The quad layout holds 1,024 rows; a taller world (a data pack's) loses its top at level 0.
        highest = Math.min(highest, FarQuad.MAX_ROWS - 1);
        lowest = Math.min(lowest, highest);
        int kept = 0;
        for (int i = 0; i < partialCount; i++) {
            if (partials[i] / TileVoxels.COLUMNS <= highest) {
                partials[kept++] = partials[i];
            }
        }
        partialCount = kept;
        if (caveCulling) {
            spreadShade(tile, tops);
            prepareDeepCaps(tile, tops);
        }
        if (partialCount > 0) {
            findSnowRows(tile, looks, tops);
        }
        openAirTile = tile;
        openAirTops = tops;
        prepareCurtain(tile, outside, tops);
        for (int face = 0; face < 6; face++) {
            firstQuad[face] = quads;
            meshDirection(tile, outside, looks, caveCulling, tops, face, lowest, highest, false);
            if (partialCount > 0) {
                meshPartials(tile, outside, looks, caveCulling, tops, face, lowest, highest);
            }
            quadCount[face] = quads - firstQuad[face];
        }
        firstQuad[FarMesh.CARDS] = quads;
        if (shapes != null) {
            meshCards(tile, looks, caveCulling, lowest, highest);
        }
        quadCount[FarMesh.CARDS] = quads - firstQuad[FarMesh.CARDS];
        firstQuad[FarMesh.WATER] = quads;
        for (int face = 0; face < 6; face++) {
            meshDirection(tile, outside, looks, caveCulling, tops, face, lowest, highest, true);
        }
        quadCount[FarMesh.WATER] = quads - firstQuad[FarMesh.WATER];
        firstQuad[FarMesh.LIGHTS] = quads;
        meshLights(tile, looks, lowest, highest, lightFloorY);
        quadCount[FarMesh.LIGHTS] = quads - firstQuad[FarMesh.LIGHTS];
        return new FarMesh(Arrays.copyOf(output, quads * FarQuad.INTS), firstQuad, quadCount, lowest, highest);
    }

    /** Sizes the bit sets for the tile's height and clears them. */
    private void clearBits(TileVoxels tile) {
        openAirTile = null;
        words = (tile.height + 63) >>> 6;
        int bitCount = TileVoxels.COLUMNS * words;
        if (wholeBits.length < bitCount) {
            wholeBits = new long[bitCount];
            waterBits = new long[bitCount];
            iceBits = new long[bitCount];
            filledBits = new long[bitCount];
            candidates = new long[bitCount];
            darkBits = new long[bitCount];
            skyLitBits = new long[bitCount];
            shadeBits = new long[bitCount];
            shadeScratch = new long[bitCount];
            capBits = new long[bitCount];
            snowBits = new long[bitCount];
        } else {
            Arrays.fill(wholeBits, 0, bitCount, 0L);
            Arrays.fill(waterBits, 0, bitCount, 0L);
            Arrays.fill(iceBits, 0, bitCount, 0L);
            Arrays.fill(filledBits, 0, bitCount, 0L);
            Arrays.fill(darkBits, 0, bitCount, 0L);
            Arrays.fill(skyLitBits, 0, bitCount, 0L);
            Arrays.fill(shadeBits, 0, bitCount, 0L);
            Arrays.fill(capBits, 0, bitCount, 0L);
            Arrays.fill(snowBits, 0, bitCount, 0L);
        }
    }

    /**
     * The open hollows along the tile's edges ({@link EdgeHollows}) as this mesher sees the tile's
     * air: lit air and shade under each edge column's top, not the dark air of a closed cave, which
     * the tile walls off itself at its edges. Right after meshing the same tile this reuses what the
     * mesh found; otherwise it works out the tile's air and shade first.
     */
    public EdgeHollows edgeHollows(TileVoxels tile, FaceLooks looks, boolean caveCulling) {
        if (openAirTile != tile) {
            findOpenAir(tile, looks, caveCulling);
        }
        return EdgeHollows.of(tile, kinds, openAirTops, (column, y) -> hasBit(darkBits, column % TileVoxels.SIZE, y, column / TileVoxels.SIZE));
    }

    /** Only the part of meshing that sorts the tile's air into closed dark air and open air. */
    private void findOpenAir(TileVoxels tile, FaceLooks looks, boolean caveCulling) {
        kinds = tile.kinds(looks);
        int[] tops = columnTops(tile, kinds);
        clearBits(tile);
        if (caveCulling) {
            for (int y = 0; y < tile.height; y++) {
                int word = y >>> 6;
                long bit = 1L << (y & 63);
                for (int column = 0; column < TileVoxels.COLUMNS; column++) {
                    int index = column + y * TileVoxels.COLUMNS;
                    if (kinds[index] != BlockKinds.AIR) {
                        continue;
                    }
                    if (tile.light[index] == 0) {
                        darkBits[column * words + word] |= bit;
                    } else if (tile.skyLight(index) > 0) {
                        skyLitBits[column * words + word] |= bit;
                    }
                }
            }
            spreadShade(tile, tops);
        }
        openAirTile = tile;
        openAirTops = tops;
    }

    /** Each voxel's shape type, for code that asks about each voxel many times. */
    private static byte[] shapeTypes(TileVoxels tile, FaceLooks looks) {
        byte[] result = new byte[tile.states.length];
        int lastState = -1;
        byte lastType = FarShape.NONE;
        for (int i = 0; i < result.length; i++) {
            int state = tile.states[i];
            if (state != lastState) {
                lastState = state;
                lastType = state == 0 ? FarShape.NONE : (byte) looks.shape(state).type();
            }
            result[i] = lastType;
        }
        return result;
    }

    /** Each column's top row, as {@link TileVoxels#top} gives it. */
    private static int[] columnTops(TileVoxels tile, byte[] kinds) {
        int[] tops = new int[TileVoxels.COLUMNS];
        for (int column = 0; column < TileVoxels.COLUMNS; column++) {
            int x = column % TileVoxels.SIZE;
            int z = column / TileVoxels.SIZE;
            int top = TileVoxels.EMPTY_TOP;
            if (!tile.known(x, z)) {
                top = TileVoxels.UNKNOWN_TOP;
            } else {
                for (int y = tile.height - 1; y >= 0; y--) {
                    if (kinds[column + y * TileVoxels.COLUMNS] != BlockKinds.AIR) {
                        top = y;
                        break;
                    }
                }
            }
            tops[column] = top;
        }
        return tops;
    }

    private void ensureMask(int cells) {
        if (mask.length < cells) {
            mask = new long[cells];
            parts = new int[cells];
        }
    }

    private void meshDirection(TileVoxels tile, EdgeTops outside, FaceLooks looks, boolean caveCulling, int[] tops, int face,
                               int lowest, int highest, boolean water) {
        int size = TileVoxels.SIZE;
        boolean vertical = face == FarQuad.DOWN || face == FarQuad.UP;
        // Slices along the face's normal; within a slice, a is the first in-plane axis, b the second.
        int sliceCount = vertical ? highest - lowest + 1 : size;
        int extentA = size;
        int extentB = vertical ? size : highest - lowest + 1;
        ensureMask(extentA * extentB);
        findCandidates(tile, outside, face, water, lowest, highest);
        for (int slice = 0; slice < sliceCount; slice++) {
            int minB = Integer.MAX_VALUE;
            int maxB = -1;
            if (vertical) {
                int y = lowest + slice;
                int word = y >>> 6;
                long bit = 1L << (y & 63);
                for (int column = 0; column < TileVoxels.COLUMNS; column++) {
                    if ((candidates[column * words + word] & bit) == 0) {
                        continue;
                    }
                    int x = column % size;
                    int z = column / size;
                    long key = faceKey(tile, outside, looks, caveCulling, tops, face, x, y, z, water);
                    if (key != 0) {
                        mask[x + z * extentA] = key;
                        minB = Math.min(minB, z);
                        maxB = Math.max(maxB, z);
                    }
                }
            } else {
                boolean northSouth = face == FarQuad.NORTH || face == FarQuad.SOUTH;
                for (int a = 0; a < extentA; a++) {
                    int x = northSouth ? a : slice;
                    int z = northSouth ? slice : a;
                    int base = TileVoxels.column(x, z) * words;
                    for (int word = lowest >>> 6; word <= highest >>> 6; word++) {
                        long bits = candidates[base + word];
                        while (bits != 0) {
                            int y = (word << 6) + Long.numberOfTrailingZeros(bits);
                            bits &= bits - 1;
                            if (y < lowest || y > highest) {
                                continue;
                            }
                            long key = faceKey(tile, outside, looks, caveCulling, tops, face, x, y, z, water);
                            if (key != 0) {
                                int b = y - lowest;
                                mask[a + b * extentA] = key;
                                minB = Math.min(minB, b);
                                maxB = Math.max(maxB, b);
                            }
                        }
                    }
                }
            }
            if (maxB >= 0) {
                merge(face, slice, vertical, lowest, extentA, minB, maxB);
            }
        }
    }

    /**
     * Each column's rows that may have a face toward {@code face}: a whole voxel (or water) whose
     * neighbour that way isn't one that surely hides it. A column beside land never seen, or at
     * the tile's edge, takes every row, since its border faces, wall and curtain follow other
     * rules ({@link #faceKey} decides them all).
     */
    private void findCandidates(TileVoxels tile, EdgeTops outside, int face, boolean water, int lowest, int highest) {
        long[] source = water ? waterBits : wholeBits;
        long[] hiding = water ? filledBits : wholeBits;
        // Ice tops are drawn in the water pass, and in the land pass too.
        boolean iceTops = water && face == FarQuad.UP;
        for (int column = 0; column < TileVoxels.COLUMNS; column++) {
            int base = column * words;
            int x = column % TileVoxels.SIZE;
            int z = column / TileVoxels.SIZE;
            int neighbour = -1;
            if (face >= FarQuad.NORTH) {
                int nx = x + (face == FarQuad.WEST ? -1 : face == FarQuad.EAST ? 1 : 0);
                int nz = z + (face == FarQuad.NORTH ? -1 : face == FarQuad.SOUTH ? 1 : 0);
                boolean inside = nx >= 0 && nx < TileVoxels.SIZE && nz >= 0 && nz < TileVoxels.SIZE && tile.known(nx, nz);
                if (!inside) {
                    Arrays.fill(candidates, base, base + words, -1L);
                    continue;
                }
                neighbour = TileVoxels.column(nx, nz) * words;
            }
            for (int word = 0; word < words; word++) {
                long hidden;
                // Closed dark air with open air beside it toward the face: a cave's wall goes there.
                long caveWalls = 0L;
                if (face == FarQuad.UP) {
                    hidden = hiding[base + word] >>> 1 | (word + 1 < words ? hiding[base + word + 1] << 63 : 0L);
                    if (!water) {
                        caveWalls = darkBits[base + word] & (skyLitBits[base + word] >>> 1 | (word + 1 < words ? skyLitBits[base + word + 1] << 63 : 0L))
                            | capBits[base + word];
                    }
                } else if (face == FarQuad.DOWN) {
                    hidden = hiding[base + word] << 1 | (word > 0 ? hiding[base + word - 1] >>> 63 : 0L);
                    if (!water) {
                        caveWalls = darkBits[base + word] & (skyLitBits[base + word] << 1 | (word > 0 ? skyLitBits[base + word - 1] >>> 63 : 0L));
                    }
                } else if (!water && tile.level > 0) {
                    // A coarse neighbour's top voxel may end lower than this one (its inset):
                    // faceKey decides whether the step between them shows.
                    long above = hiding[neighbour + word] >>> 1 | (word + 1 < words ? hiding[neighbour + word + 1] << 63 : 0L);
                    hidden = hiding[neighbour + word] & above;
                    caveWalls = darkBits[base + word] & skyLitBits[neighbour + word];
                } else {
                    hidden = hiding[neighbour + word];
                    if (!water) {
                        caveWalls = darkBits[base + word] & skyLitBits[neighbour + word];
                        if (tile.level == 0) {
                            // A top with snow on it may stand over its neighbour's, and any top may be
                            // raised by far snow over ice beside it: faceKey decides whether the step shows.
                            hidden &= ~(snowBits[base + word] | snowBits[neighbour + word] | iceBits[neighbour + word]);
                        }
                    }
                }
                candidates[base + word] = (source[base + word] | (iceTops ? iceBits[base + word] : 0L)) & ~hidden | caveWalls;
            }
        }
    }

    /**
     * The face of voxel (x, y, z) toward {@code face} as a merge key, or 0 when there is none: of a
     * whole voxel in the solid pass, of water in the water pass.
     */
    private long faceKey(TileVoxels tile, EdgeTops outside, FaceLooks looks, boolean caveCulling, int[] tops, int face,
                         int x, int y, int z, boolean water) {
        int index = TileVoxels.index(x, y, z);
        byte kind = kinds[index];
        boolean whole = kind == BlockKinds.SOLID && (shapes == null || shapes[index] == FarShape.FULL);
        if (!water && face >= FarQuad.NORTH && y >= curtainBottom && towardUnseen(tile, outside, face, x, z)
            && y <= tops[TileVoxels.column(x, z)] - wallRows(tile)) {
            return curtainKey(tile, looks, face, x, y, z, whole ? tile.states[index] : curtainRock, tops);
        }
        if (!water && kind == BlockKinds.AIR) {
            return caveCulling ? caveWallKey(tile, outside, looks, tops, face, x, y, z) : 0;
        }
        if (!water && face == FarQuad.UP && kind == BlockKinds.WATER) {
            return hasBit(capBits, x, y, z) ? capKey(tile, looks, x, z) : 0;
        }
        int state = tile.states[index];
        boolean iceTop = face == FarQuad.UP && whole && looks.iceTop(state);
        // Ice's top is in both passes: far water's, shaded as the near ice is, and far land's, under
        // it, which stays a ring of chunks longer (FarLandSession.nearCover) and so keeps hiding what
        // lies beneath the near ice there, as far ice did before its top went to far water (far-122).
        if (water ? kind != BlockKinds.WATER && !iceTop : !whole) {
            return 0;
        }
        int nx = x;
        int ny = y;
        int nz = z;
        switch (face) {
            case FarQuad.DOWN -> ny--;
            case FarQuad.UP -> ny++;
            case FarQuad.NORTH -> nz--;
            case FarQuad.SOUTH -> nz++;
            case FarQuad.WEST -> nx--;
            default -> nx++;
        }
        int light;
        if (ny < 0) {
            return 0;
        }
        int ownTop = tops[TileVoxels.column(x, z)];
        if (nx < 0 || nx >= TileVoxels.SIZE || nz < 0 || nz >= TileVoxels.SIZE) {
            int neighbourTop = outside.top(edgeOf(face), alongEdge(face, x, z));
            int hollow = water ? -1 : hollowAcross(face, x, y, z, neighbourTop);
            if (hollow >= 0) {
                light = hollow;
            } else if (!borderFaceShown(tile, y, ownTop, neighbourTop) || (water && y == neighbourTop)) {
                return 0;
            } else {
                light = surfaceLight(tile, x, z, ownTop);
            }
        } else if (ny >= tile.height) {
            light = 0xF0;
        } else if (!tile.known(nx, nz)) {
            if (!borderFaceShown(tile, y, ownTop, TileVoxels.UNKNOWN_TOP)) {
                return 0;
            }
            light = surfaceLight(tile, x, z, ownTop);
        } else {
            int neighbourIndex = TileVoxels.index(nx, ny, nz);
            // The air whose light the face takes, if it is air: dark shade there is still drawn.
            boolean inShade;
            if (covers(tile, looks, neighbourIndex, OPPOSITE[face], water)) {
                if (water || !stepBeside(tile, looks, face, index, neighbourIndex, y == ownTop)) {
                    return 0;
                }
                light = lightOver(tile, nx, ny, nz, tops);
                inShade = ny + 1 < tile.height && hasBit(shadeBits, nx, ny + 1, nz);
            } else if (kinds[neighbourIndex] == BlockKinds.WATER && !openWater(tile, nx, nz, tops)) {
                // Under ice or anything else over the water: nobody sees this floor.
                return 0;
            } else {
                light = kinds[neighbourIndex] == BlockKinds.WATER ? underWaterLight(tile, nx, ny, nz, tops) : tile.light[neighbourIndex] & 0xFF;
                if (light == 0 && !water && face == FarQuad.UP && standingSnow(tile, looks, neighbourIndex)) {
                    // The snow folded onto this top may hold no light of its own; the air over it does.
                    light = lightOver(tile, nx, ny, nz, tops);
                }
                inShade = hasBit(shadeBits, nx, ny, nz);
            }
            if (caveCulling && light == 0 && !inShade) {
                return 0;
            }
        }
        int lookFace = face;
        int lookState = state;
        if (grassSides && face >= FarQuad.NORTH && looks.grassy(state) && slopeGoesOn(tile, outside, face, x, y, z, state)) {
            lookFace = FarQuad.UP;
        } else if (face == FarQuad.UP && !water && ny < tile.height && standingSnow(tile, looks, TileVoxels.index(x, ny, z))) {
            // Deep snow meshed as this block's snow: its top is the snow's.
            lookState = tile.states[TileVoxels.index(x, ny, z)];
        }
        int appearance = looks.appearance(lookState, lookFace);
        if (appearance == 0) {
            return 0;
        }
        int biome = tile.biomes[TileVoxels.column(x, z)];
        int tint = looks.tint(lookState, lookFace, biome) & 0xFFFFFF;
        // A coarse voxel's top is drawn where its land really ends, and on the snow levels raised by
        // the snow seen on it: the top face, and the top edge of the side faces of a column's top voxel.
        boolean topEdge = face == FarQuad.UP || (face != FarQuad.DOWN && y == ownTop);
        int inset = topEdge ? TileVoxels.inset(tile, index) : 0;
        int snow = 0;
        if (topEdge && !water && tile.level < SNOW_LEVELS) {
            inset += sunkBlocks(tile, looks, index);
            snow = snowOnTop(tile, looks, index);
        }
        // Under ice, the water below it.
        int depth = water && face == FarQuad.UP ? FarQuad.depthClass(iceTop ? (y > 0 ? waterDepth(tile, x, y - 1, z) : 0) : waterDepth(tile, x, y, z)) : 0;
        return FACE | (long) snow << SNOW_SHIFT | (long) depth << 56 | (long) inset << 48 | (long) appearance << 32 | (long) tint << 8 | light;
    }

    // --- Snow at its height, on the snow levels ---

    /**
     * Whether the voxel at {@code index} is a snow layer of three layers or more standing on a whole
     * block, at level 0: meshed as that block's snow ({@link #snowOnTop}), not as a box of its own,
     * so it lies at the same height as the covers round it and far snow can take its place.
     */
    private boolean standingSnow(TileVoxels tile, FaceLooks looks, int index) {
        if (tile.level != 0 || index < TileVoxels.COLUMNS) {
            return false;
        }
        int state = tile.states[index];
        int below = index - TileVoxels.COLUMNS;
        return state != 0 && looks.snowLayers(state) > 0 && !looks.cover(state)
            && kinds[below] == BlockKinds.SOLID && shapes[below] == FarShape.FULL;
    }

    /** Takes every standing snow layer ({@link #standingSnow}) out of the tile's kinds and shapes, as if folded onto the block under it. */
    private void foldStandingSnow(TileVoxels tile, FaceLooks looks) {
        int lastState = 0;
        boolean lastSnow = false;
        for (int index = TileVoxels.COLUMNS; index < tile.states.length; index++) {
            int state = tile.states[index];
            if (state == 0) {
                continue;
            }
            if (state != lastState) {
                lastState = state;
                lastSnow = looks.snowLayers(state) > 0 && !looks.cover(state);
            }
            if (lastSnow && standingSnow(tile, looks, index)) {
                kinds[index] = BlockKinds.AIR;
                shapes[index] = FarShape.NONE;
            }
        }
    }

    /**
     * The snow seen on a whole voxel's top, in eighths of a block, on the snow levels: a folded
     * cover's layers, at level 0 those of the deeper snow standing on it, at level 1 those of a voxel
     * of deeper snow ({@link #sunkBlocks} puts its top on the ground under it). 0 elsewhere.
     */
    private int snowOnTop(TileVoxels tile, FaceLooks looks, int index) {
        if (tile.level >= SNOW_LEVELS) {
            return 0;
        }
        int state = tile.states[index];
        if (looks.cover(state) || tile.level > 0) {
            return Math.min(looks.snowLayers(state), FarQuad.MAX_SNOW);
        }
        int above = index + TileVoxels.COLUMNS;
        return above < tile.states.length && standingSnow(tile, looks, above) ? Math.min(looks.snowLayers(tile.states[above]), FarQuad.MAX_SNOW) : 0;
    }

    /**
     * How far under a whole voxel's top the ground its snow lies on is, in whole blocks: a block
     * for a snow layer that is the voxel itself rather than lying on it (a cover over air, never
     * folded, at level 0; a voxel of deeper snow at level 1), else 0.
     */
    private int sunkBlocks(TileVoxels tile, FaceLooks looks, int index) {
        int state = tile.states[index];
        if (tile.level >= SNOW_LEVELS || looks.snowLayers(state) == 0) {
            return 0;
        }
        if (tile.level == 1) {
            return looks.cover(state) ? 0 : 1;
        }
        return looks.cover(state) && (index < TileVoxels.COLUMNS || kinds[index - TileVoxels.COLUMNS] != BlockKinds.SOLID) ? 1 : 0;
    }

    /**
     * Where a whole voxel's top ends within its row, in eighths of a block, the snow seen on it
     * included: a voxel's full height, less its inset and any sunk block, plus the snow. Anything
     * else counts as its row's full height.
     */
    private int surfaceEighths(TileVoxels tile, FaceLooks looks, int index) {
        int size = 1 << tile.level;
        if (kinds[index] != BlockKinds.SOLID || (shapes != null && shapes[index] != FarShape.FULL)) {
            return size * 8;
        }
        int inset = TileVoxels.inset(tile, index);
        if (tile.level >= SNOW_LEVELS) {
            return (size - inset) * 8;
        }
        return (size - inset - sunkBlocks(tile, looks, index)) * 8 + snowOnTop(tile, looks, index);
    }

    /** At level 0, each column's snowed top row ({@link #snowRows}). */
    private void findSnowRows(TileVoxels tile, FaceLooks looks, int[] tops) {
        anySnowRows = false;
        for (int column = 0; column < TileVoxels.COLUMNS; column++) {
            int top = tops[column];
            snowRows[column] = top >= 0 && top < tile.height && snowOnTop(tile, looks, column + top * TileVoxels.COLUMNS) > 0 ? top : -1;
            anySnowRows |= snowRows[column] >= 0;
        }
    }

    /**
     * Whether a shaped block (level 0) takes a layer of snow on its tops: open to the sky above, with
     * snow seen on a top within {@link #SNOWED_REACH} columns round it and as many rows of it. That
     * is snow lying there when the land was seen, which a stair or a slab can't hold, so it gets
     * the near fake snow's layer instead.
     */
    private boolean snowedShape(TileVoxels tile, int index) {
        if (!anySnowRows) {
            return false;
        }
        int above = index + TileVoxels.COLUMNS;
        if (above < kinds.length && (kinds[above] != BlockKinds.AIR || shapes[above] == FarShape.BOXES)) {
            return false;
        }
        int column = index % TileVoxels.COLUMNS;
        int x = column % TileVoxels.SIZE;
        int z = column / TileVoxels.SIZE;
        int y = index / TileVoxels.COLUMNS;
        for (int dz = -SNOWED_REACH; dz <= SNOWED_REACH; dz++) {
            int nz = z + dz;
            if (nz < 0 || nz >= TileVoxels.SIZE) {
                continue;
            }
            for (int dx = -SNOWED_REACH; dx <= SNOWED_REACH; dx++) {
                int nx = x + dx;
                if (nx < 0 || nx >= TileVoxels.SIZE) {
                    continue;
                }
                int row = snowRows[TileVoxels.column(nx, nz)];
                if (row >= 0 && Math.abs(row - y) <= SNOWED_REACH) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * How deep the water under a top face at (x, y, z) is, in blocks: the voxels of water down to
     * the floor (for far water's Plain look, which has no scene copy to measure it by). Water that
     * reaches the tile's bottom counts as deep.
     */
    private int waterDepth(TileVoxels tile, int x, int y, int z) {
        int deepest = FarQuad.WATER_DEPTHS[FarQuad.WATER_DEPTHS.length - 1];
        int size = 1 << tile.level;
        int voxels = 0;
        for (int below = y; below >= 0; below--) {
            if (kinds[TileVoxels.index(x, below, z)] != BlockKinds.WATER) {
                return Math.min(voxels * size, deepest);
            }
            voxels++;
            if (voxels * size >= deepest) {
                break;
            }
        }
        return deepest;
    }

    /**
     * Whether the land beside a side face goes on down in the same block, as LambdaBetterGrass's
     * fancy mode reads a slope: the block beside the side and one row down is this one, or at a
     * coarse level the one beside in the same row (where the side is the step down to its lower
     * top). Across the tile's edge only the neighbour's top is known: one row down, or level at a
     * coarse level, counts as the slope going on.
     */
    private boolean slopeGoesOn(TileVoxels tile, EdgeTops outside, int face, int x, int y, int z, int state) {
        int nx = x + (face == FarQuad.WEST ? -1 : face == FarQuad.EAST ? 1 : 0);
        int nz = z + (face == FarQuad.NORTH ? -1 : face == FarQuad.SOUTH ? 1 : 0);
        if (nx < 0 || nx >= TileVoxels.SIZE || nz < 0 || nz >= TileVoxels.SIZE) {
            int neighbourTop = outside.top(edgeOf(face), alongEdge(face, x, z));
            return neighbourTop == y - 1 || (tile.level > 0 && neighbourTop == y);
        }
        if (!tile.known(nx, nz)) {
            return false;
        }
        if (tile.level > 0 && tile.states[TileVoxels.index(nx, y, nz)] == state) {
            return true;
        }
        return y > 0 && tile.states[TileVoxels.index(nx, y - 1, nz)] == state;
    }

    /**
     * Whether the voxel at {@code index} hides the face of its neighbour that lies against its
     * {@code side}: a whole voxel does, a block drawn in its own shape where that shape covers the
     * side, and for water anything that isn't air.
     */
    private boolean covers(TileVoxels tile, FaceLooks looks, int index, int side, boolean water) {
        byte kind = kinds[index];
        if (water) {
            return kind != BlockKinds.AIR;
        }
        if (kind == BlockKinds.WATER) {
            return false;
        }
        if (shapes == null) {
            return kind == BlockKinds.SOLID;
        }
        return switch (shapes[index]) {
            case FarShape.FULL -> true;
            case FarShape.BOXES -> looks.shape(tile.states[index]).coversSide(side);
            default -> false;
        };
    }

    /**
     * Whether a voxel's side shows against a whole neighbour beside it: where the neighbour's land
     * ends lower in this row than this voxel's (a larger inset under open air or water, or on the
     * snow levels less snow seen on it), the step between the two tops is this voxel's side. Without
     * it the tops of a slope within one row of voxels are flat planes at different heights with gaps
     * between them. On the snow levels a top beside ice shows its side too: far snow may raise the
     * top but never the ice. The face reaches down to the row's bottom, behind the neighbour's top,
     * as a border face's skirt does.
     */
    private boolean stepBeside(TileVoxels tile, FaceLooks looks, int face, int index, int neighbourIndex, boolean ownTop) {
        if (face < FarQuad.NORTH || (tile.level == 0 && !ownTop)) {
            return false;
        }
        int above = neighbourIndex + TileVoxels.COLUMNS;
        if (above < kinds.length && kinds[above] == BlockKinds.SOLID) {
            return false;
        }
        if (ownTop && tile.level < SNOW_LEVELS && looks.iceTop(tile.states[neighbourIndex]) && !looks.iceTop(tile.states[index])) {
            return true;
        }
        int own = ownTop ? surfaceEighths(tile, looks, index) : 8 << tile.level;
        return surfaceEighths(tile, looks, neighbourIndex) < own;
    }

    /** The light over a voxel's top: in the air or water above it, or the open sky over the tile. */
    private int lightOver(TileVoxels tile, int x, int y, int z, int[] tops) {
        int above = y + 1;
        if (above >= tile.height) {
            return 0xF0;
        }
        int index = TileVoxels.index(x, above, z);
        return kinds[index] == BlockKinds.WATER ? underWaterLight(tile, x, above, z, tops) : tile.light[index] & 0xFF;
    }

    private static int edgeOf(int face) {
        return face == FarQuad.NORTH ? EdgeTops.NORTH : face == FarQuad.SOUTH ? EdgeTops.SOUTH
            : face == FarQuad.WEST ? EdgeTops.WEST : EdgeTops.EAST;
    }

    private static int alongEdge(int face, int x, int z) {
        return face == FarQuad.NORTH || face == FarQuad.SOUTH ? x : z;
    }

    /**
     * The light of the hollow across the edge beside voxel (x, y, z) toward {@code face}, under the
     * neighbour's top, or -1 where the column across is rock (or open sky, which the border faces
     * already meet) at that row.
     */
    private int hollowAcross(int face, int x, int y, int z, int neighbourTop) {
        if (neighbourTop == TileVoxels.UNKNOWN_TOP || y >= neighbourTop) {
            return -1;
        }
        return across.light(edgeOf(face), alongEdge(face, x, z), y);
    }

    /** Whether a border face at row y shows, with the column across the border topped at {@code neighbourTop}. */
    private static boolean borderFaceShown(TileVoxels tile, int y, int ownTop, int neighbourTop) {
        if (neighbourTop == TileVoxels.UNKNOWN_TOP) {
            return y > ownTop - wallRows(tile);
        }
        return y >= neighbourTop;
    }

    /** How many voxel rows the wall toward land never seen takes. */
    private static int wallRows(TileVoxels tile) {
        return Math.max(2, UNSEEN_WALL_BLOCKS >> tile.level);
    }

    // --- Where caves meet the light ---

    /**
     * The face closing a voxel of closed dark air (no light at all, past the shade) toward open
     * air beside it toward {@code face} (sky-lit, or shade), or 0: where a cave's shade runs out
     * past its mouth, under an overhang too wide for its shade to reach across, and at the tile's
     * edge toward any land seen across it, whose air this tile can't see. Unlit, of the tile's
     * commonest rock.
     */
    private long caveWallKey(TileVoxels tile, EdgeTops outside, FaceLooks looks, int[] tops, int face, int x, int y, int z) {
        if (!hasBit(darkBits, x, y, z)) {
            return 0;
        }
        // Air over its column's top is open sky, whatever light was stored for it: land stored
        // before the game had lit it holds no light at all, and walls there stood in the sky.
        if (y > tops[TileVoxels.column(x, z)]) {
            return 0;
        }
        int nx = x + (face == FarQuad.WEST ? -1 : face == FarQuad.EAST ? 1 : 0);
        int ny = y + (face == FarQuad.DOWN ? -1 : face == FarQuad.UP ? 1 : 0);
        int nz = z + (face == FarQuad.NORTH ? -1 : face == FarQuad.SOUTH ? 1 : 0);
        boolean skyLit;
        if (ny < 0) {
            return 0;
        } else if (nx < 0 || nx >= TileVoxels.SIZE || nz < 0 || nz >= TileVoxels.SIZE) {
            // Over the neighbour's top its air is open to the sky. Under it the neighbour may hold
            // a cave lit from its own side, which this tile can't see (predicted light stops at
            // tile edges), so the dark air is closed there too.
            skyLit = outside.top(edgeOf(face), alongEdge(face, x, z)) != TileVoxels.UNKNOWN_TOP;
        } else if (ny >= tile.height) {
            skyLit = true;
        } else if (!tile.known(nx, nz)) {
            return 0;
        } else {
            skyLit = hasBit(skyLitBits, nx, ny, nz);
        }
        if (!skyLit) {
            return 0;
        }
        int rock = commonRock(tile, tops);
        int appearance = rock == 0 ? 0 : looks.appearance(rock, face);
        if (appearance == 0) {
            return 0;
        }
        int tint = looks.tint(rock, face, tile.biomes[TileVoxels.column(x, z)]) & 0xFFFFFF;
        return FACE | (long) appearance << 32 | (long) tint << 8;
    }

    /** The tile's commonest solid block underground (every fourth row under the columns' tops), 0 if none. */
    private int commonRock(TileVoxels tile, int[] tops) {
        if (commonRock >= 0) {
            return commonRock;
        }
        Map<Integer, Integer> rock = new HashMap<>();
        for (int column = 0; column < TileVoxels.COLUMNS; column++) {
            int top = Math.min(tops[column], tile.height);
            for (int y = 0; y < top; y += 4) {
                int index = column + y * TileVoxels.COLUMNS;
                if (kinds[index] == BlockKinds.SOLID) {
                    rock.merge(tile.states[index], 1, Integer::sum);
                }
            }
        }
        commonRock = rock.isEmpty() ? 0 : Collections.max(rock.entrySet(), Map.Entry.comparingByValue()).getKey();
        return commonRock;
    }

    private boolean hasBit(long[] bits, int x, int y, int z) {
        return (bits[TileVoxels.column(x, z) * words + (y >>> 6)] & 1L << (y & 63)) != 0;
    }

    /**
     * Finds the shade: dark air under its column's top that a walk of at most
     * {@link #SHADE_REACH_BLOCKS} through dark air reaches from sky-lit air, a voxel a step in any
     * of the six directions, within the tile. It then counts as open air, not as a closed cave.
     * Dark air over its column's top stays as it was (land stored before the game had lit it).
     */
    private void spreadShade(TileVoxels tile, int[] tops) {
        int steps = Math.max(1, SHADE_REACH_BLOCKS >> tile.level);
        int bitCount = TileVoxels.COLUMNS * words;
        // Dark air under its column's top: what the shade may spread into, kept in the scratch.
        boolean anyDark = false;
        for (int column = 0; column < TileVoxels.COLUMNS; column++) {
            int top = tops[column];
            for (int word = 0; word < words; word++) {
                int firstRow = word << 6;
                long underTop = top < firstRow ? 0L : top - firstRow >= 63 ? -1L : (1L << (top - firstRow + 1)) - 1;
                long dark = darkBits[column * words + word] & underTop;
                shadeScratch[column * words + word] = dark;
                anyDark |= dark != 0;
            }
        }
        if (!anyDark) {
            return;
        }
        long[] spreadable = Arrays.copyOf(shadeScratch, bitCount);
        int thinVoxels = THIN_COVER_BLOCKS >> tile.level;
        if (thinVoxels > 0) {
            seedUnderThinCovers(tops, thinVoxels, spreadable);
        }
        for (int step = 0; step < steps; step++) {
            System.arraycopy(shadeBits, 0, shadeScratch, 0, bitCount);
            boolean grew = false;
            for (int column = 0; column < TileVoxels.COLUMNS; column++) {
                int x = column % TileVoxels.SIZE;
                int z = column / TileVoxels.SIZE;
                int base = column * words;
                for (int word = 0; word < words; word++) {
                    int at = base + word;
                    long room = spreadable[at] & ~shadeScratch[at];
                    if (room == 0) {
                        continue;
                    }
                    long open = skyLitBits[at] | shadeScratch[at];
                    long below = word > 0 ? (skyLitBits[at - 1] | shadeScratch[at - 1]) >>> 63 : 0L;
                    long above = word + 1 < words ? (skyLitBits[at + 1] | shadeScratch[at + 1]) << 63 : 0L;
                    long reach = open << 1 | below | open >>> 1 | above;
                    reach |= openBeside(tile, x - 1, z, word) | openBeside(tile, x + 1, z, word)
                        | openBeside(tile, x, z - 1, word) | openBeside(tile, x, z + 1, word);
                    long reached = room & reach;
                    if (reached != 0) {
                        shadeBits[at] |= reached;
                        grew = true;
                    }
                }
            }
            if (!grew) {
                break;
            }
        }
        for (int at = 0; at < bitCount; at++) {
            darkBits[at] &= ~shadeBits[at];
            skyLitBits[at] |= shadeBits[at];
        }
    }

    /**
     * Marks as shade the dark air ({@code spreadable}) in each column straight under a run of
     * cover, the column's top run or one with air over it, at most {@code thinVoxels} thick.
     */
    private void seedUnderThinCovers(int[] tops, int thinVoxels, long[] spreadable) {
        for (int column = 0; column < TileVoxels.COLUMNS; column++) {
            int base = column * words;
            int cover = 0;
            boolean underThin = false;
            for (int y = tops[column]; y >= 0; y--) {
                int at = base + (y >>> 6);
                long bit = 1L << (y & 63);
                boolean air = ((darkBits[at] | skyLitBits[at]) & bit) != 0;
                if (!air) {
                    cover++;
                    underThin = false;
                    continue;
                }
                if (cover > 0) {
                    underThin = cover <= thinVoxels;
                    cover = 0;
                }
                if (underThin && (spreadable[at] & bit) != 0) {
                    shadeBits[at] |= bit;
                }
            }
        }
    }

    /** Open air (sky-lit, or shade found by the last step) in a column beside, within the tile. */
    private long openBeside(TileVoxels tile, int x, int z, int word) {
        if (x < 0 || x >= TileVoxels.SIZE || z < 0 || z >= TileVoxels.SIZE || !tile.known(x, z)) {
            return 0L;
        }
        int at = TileVoxels.column(x, z) * words + word;
        return skyLitBits[at] | shadeScratch[at];
    }

    /**
     * Finds where deep water is capped: in each column of open water over something solid, the
     * first water voxel down with no light left in it, if it lies {@link #DEEP_CAP_MIN_BLOCKS} or
     * more under the surface; and the cap's block, the commonest block those columns' water lies on.
     */
    private void prepareDeepCaps(TileVoxels tile, int[] tops) {
        int size = 1 << tile.level;
        Map<Integer, Integer> floors = null;
        for (int column = 0; column < TileVoxels.COLUMNS; column++) {
            int top = tops[column];
            int x = column % TileVoxels.SIZE;
            int z = column / TileVoxels.SIZE;
            if (top < 0 || top >= tile.height || kinds[column + top * TileVoxels.COLUMNS] != BlockKinds.WATER) {
                continue;
            }
            int cap = -1;
            int y = top;
            while (y >= 0 && kinds[column + y * TileVoxels.COLUMNS] == BlockKinds.WATER) {
                if (cap < 0 && (top - y) * size >= DEEP_CAP_MIN_BLOCKS && underWaterLight(tile, x, y, z, tops) == 0) {
                    cap = y;
                }
                y--;
            }
            if (cap < 0 || y < 0 || kinds[column + y * TileVoxels.COLUMNS] != BlockKinds.SOLID) {
                // Shallow or lit to the floor, or water over nothing solid: no cap.
                continue;
            }
            capBits[column * words + (cap >>> 6)] |= 1L << (cap & 63);
            if (floors == null) {
                floors = new HashMap<>();
            }
            floors.merge(tile.states[column + y * TileVoxels.COLUMNS], 1, Integer::sum);
        }
        if (floors != null) {
            capBlock = Collections.max(floors.entrySet(), Map.Entry.comparingByValue()).getKey();
        }
    }

    /** The cap over deep water at column (x, z): the tile's one cap block, so caps merge wide. */
    private long capKey(TileVoxels tile, FaceLooks looks, int x, int z) {
        int appearance = capBlock == 0 ? 0 : looks.appearance(capBlock, FarQuad.UP);
        if (appearance == 0) {
            return 0;
        }
        int tint = looks.tint(capBlock, FarQuad.UP, tile.biomes[TileVoxels.column(x, z)]) & 0xFFFFFF;
        return FACE | (long) appearance << 32 | (long) tint << 8 | DEEP_CAP_LIGHT;
    }

    // --- The curtain toward land never seen ---

    /**
     * Finds how deep this tile's curtain must reach (one row under its lowest lit cave) and its
     * rock, for a tile with land never seen beside it; none otherwise.
     */
    private void prepareCurtain(TileVoxels tile, EdgeTops outside, int[] tops) {
        curtainBottom = Integer.MAX_VALUE;
        curtainRock = 0;
        if (!bordersUnseen(tile, outside)) {
            return;
        }
        int lowestLit = Integer.MAX_VALUE;
        for (int column = 0; column < TileVoxels.COLUMNS; column++) {
            int top = tops[column];
            for (int y = 0; y < top && y < tile.height && y < lowestLit; y++) {
                int index = column + y * TileVoxels.COLUMNS;
                if (kinds[index] == BlockKinds.AIR && tile.light[index] != 0) {
                    lowestLit = y;
                }
            }
        }
        int rock = commonRock(tile, tops);
        if (lowestLit == Integer.MAX_VALUE || rock == 0) {
            return;
        }
        curtainBottom = Math.max(0, lowestLit - 1);
        curtainRock = rock;
    }

    /** Whether any column of the tile, or across its edges, was never seen. */
    private static boolean bordersUnseen(TileVoxels tile, EdgeTops outside) {
        for (int edge = 0; edge < 4; edge++) {
            for (int i = 0; i < TileVoxels.SIZE; i++) {
                if (outside.top(edge, i) == TileVoxels.UNKNOWN_TOP) {
                    return true;
                }
            }
        }
        for (long word : tile.known) {
            if (word != -1L) {
                return true;
            }
        }
        return false;
    }

    /** Whether the column beside (x, z) toward {@code face} (a side) was never seen. */
    private static boolean towardUnseen(TileVoxels tile, EdgeTops outside, int face, int x, int z) {
        int nx = x + (face == FarQuad.WEST ? -1 : face == FarQuad.EAST ? 1 : 0);
        int nz = z + (face == FarQuad.NORTH ? -1 : face == FarQuad.SOUTH ? 1 : 0);
        if (nx < 0 || nx >= TileVoxels.SIZE || nz < 0 || nz >= TileVoxels.SIZE) {
            return outside.top(edgeOf(face), alongEdge(face, x, z)) == TileVoxels.UNKNOWN_TOP;
        }
        return !tile.known(nx, nz);
    }

    /** A face of the curtain: this rock, lit as the wall above it. */
    private long curtainKey(TileVoxels tile, FaceLooks looks, int face, int x, int y, int z, int rock, int[] tops) {
        if (rock == 0) {
            return 0;
        }
        int appearance = looks.appearance(rock, face);
        if (appearance == 0) {
            return 0;
        }
        int column = TileVoxels.column(x, z);
        int tint = looks.tint(rock, face, tile.biomes[column]) & 0xFFFFFF;
        return FACE | (long) appearance << 32 | (long) tint << 8 | surfaceLight(tile, x, z, tops[column]);
    }

    /** Whether the column's top is water, open to the sky (not frozen over or built over). */
    private boolean openWater(TileVoxels tile, int x, int z, int[] tops) {
        int top = tops[TileVoxels.column(x, z)];
        return top >= 0 && kinds[TileVoxels.index(x, top, z)] == BlockKinds.WATER;
    }

    /**
     * The light in a water voxel, for the land under it. At level 0 the engine's own; a coarse
     * voxel's light byte holds its inset instead, so there the sky light over the water's surface
     * fades a level a block down, as the engine's does.
     */
    private static int underWaterLight(TileVoxels tile, int x, int y, int z, int[] tops) {
        if (tile.level == 0) {
            return tile.light[TileVoxels.index(x, y, z)] & 0xFF;
        }
        int top = tops[TileVoxels.column(x, z)];
        int surfaceSky = surfaceLight(tile, x, z, top) >> 4;
        int sky = Math.max(0, surfaceSky - (top - y) * (1 << tile.level));
        return sky << 4;
    }

    /** The light over a column's top: what a face in the open beside it gets. */
    private static int surfaceLight(TileVoxels tile, int x, int z, int top) {
        int above = top + 1;
        if (top < 0 || above >= tile.height) {
            return 0xF0;
        }
        int light = tile.light[TileVoxels.index(x, above, z)] & 0xFF;
        return light == 0 ? 0xF0 : light;
    }

    // --- Full detail: blocks in their own shapes, and plants ---

    /**
     * The light a block drawn in its own shape (or a plant) takes: its own cell's, or the cell's
     * above when the engine kept none in it. -1 for one in a closed cave, which is left out; 0
     * for one in the shade, which is drawn unlit.
     */
    private int detailLight(TileVoxels tile, int index, boolean caveCulling) {
        int light = tile.light[index] & 0xFF;
        if (light != 0 || !caveCulling) {
            return light;
        }
        int above = index + TileVoxels.COLUMNS;
        if (above < kinds.length && kinds[above] != BlockKinds.SOLID) {
            light = tile.light[above] & 0xFF;
        }
        if (light != 0) {
            return light;
        }
        int column = index % TileVoxels.COLUMNS;
        int y = index / TileVoxels.COLUMNS;
        return (shadeBits[column * words + (y >>> 6)] & 1L << (y & 63)) != 0 ? 0 : -1;
    }

    /** The faces toward {@code face} of every block drawn in its own shape, box by box. */
    private void meshPartials(TileVoxels tile, EdgeTops outside, FaceLooks looks, boolean caveCulling, int[] tops, int face,
                              int lowest, int highest) {
        boolean vertical = face == FarQuad.DOWN || face == FarQuad.UP;
        int sliceCount = vertical ? highest - lowest + 1 : TileVoxels.SIZE;
        int extentA = TileVoxels.SIZE;
        ensureMask(extentA * (vertical ? TileVoxels.SIZE : highest - lowest + 1));
        sortPartialsBySlice(face, vertical, lowest, sliceCount);
        for (int slice = 0; slice < sliceCount; slice++) {
            int first = sliceStarts[slice];
            int end = sliceStarts[slice + 1];
            if (first == end) {
                continue;
            }
            int minA = Integer.MAX_VALUE;
            int maxA = -1;
            int minB = Integer.MAX_VALUE;
            int maxB = -1;
            int boxes = 0;
            for (int i = first; i < end; i++) {
                int index = bySlice[i];
                int a = cellA(index, face);
                int b = cellB(index, face, lowest);
                minA = Math.min(minA, a);
                maxA = Math.max(maxA, a);
                minB = Math.min(minB, b);
                maxB = Math.max(maxB, b);
                boxes = Math.max(boxes, looks.shape(tile.states[index]).boxCount());
            }
            for (int box = 0; box < boxes; box++) {
                boolean any = false;
                for (int i = first; i < end; i++) {
                    int index = bySlice[i];
                    FarShape shape = looks.shape(tile.states[index]);
                    if (box >= shape.boxCount()) {
                        continue;
                    }
                    int cell = cellA(index, face) + cellB(index, face, lowest) * extentA;
                    long key = boxFaceKey(tile, outside, looks, caveCulling, tops, face, index, shape, box);
                    if (key != 0) {
                        mask[cell] = key;
                        parts[cell] = boxPart(shape.boxes(), box * 6, face);
                        any = true;
                    }
                }
                if (any) {
                    mergeDetail(face, slice, vertical, lowest, extentA, minA, maxA, minB, maxB);
                }
            }
        }
    }

    /** Groups the partial voxels by their slice along {@code face}'s normal (a counting sort). */
    private void sortPartialsBySlice(int face, boolean vertical, int lowest, int sliceCount) {
        if (sliceStarts.length < sliceCount + 1) {
            sliceStarts = new int[sliceCount + 1];
        }
        if (bySlice.length < partialCount) {
            bySlice = new int[partials.length];
        }
        Arrays.fill(sliceStarts, 0, sliceCount + 1, 0);
        for (int i = 0; i < partialCount; i++) {
            sliceStarts[sliceOf(partials[i], face, vertical, lowest) + 1]++;
        }
        for (int slice = 0; slice < sliceCount; slice++) {
            sliceStarts[slice + 1] += sliceStarts[slice];
        }
        int[] next = Arrays.copyOf(sliceStarts, sliceCount);
        for (int i = 0; i < partialCount; i++) {
            int index = partials[i];
            bySlice[next[sliceOf(index, face, vertical, lowest)]++] = index;
        }
    }

    private static int sliceOf(int index, int face, boolean vertical, int lowest) {
        if (vertical) {
            return index / TileVoxels.COLUMNS - lowest;
        }
        int column = index % TileVoxels.COLUMNS;
        return face == FarQuad.NORTH || face == FarQuad.SOUTH ? column / TileVoxels.SIZE : column % TileVoxels.SIZE;
    }

    private static int cellA(int index, int face) {
        int column = index % TileVoxels.COLUMNS;
        return face == FarQuad.WEST || face == FarQuad.EAST ? column / TileVoxels.SIZE : column % TileVoxels.SIZE;
    }

    private static int cellB(int index, int face, int lowest) {
        if (face == FarQuad.DOWN || face == FarQuad.UP) {
            return index % TileVoxels.COLUMNS / TileVoxels.SIZE;
        }
        return index / TileVoxels.COLUMNS - lowest;
    }

    /** One box's face toward {@code face} as a merge key, or 0 when hidden or in a closed cave. */
    private long boxFaceKey(TileVoxels tile, EdgeTops outside, FaceLooks looks, boolean caveCulling, int[] tops, int face,
                            int index, FarShape shape, int box) {
        int light = detailLight(tile, index, caveCulling);
        if (light < 0) {
            return 0;
        }
        int column = index % TileVoxels.COLUMNS;
        int x = column % TileVoxels.SIZE;
        int z = column / TileVoxels.SIZE;
        int y = index / TileVoxels.COLUMNS;
        if (FarShape.touchesSide(shape.boxes(), box * 6, face)) {
            // On the block's own side: hidden where the neighbour covers it.
            int nx = x + (face == FarQuad.WEST ? -1 : face == FarQuad.EAST ? 1 : 0);
            int ny = y + (face == FarQuad.DOWN ? -1 : face == FarQuad.UP ? 1 : 0);
            int nz = z + (face == FarQuad.NORTH ? -1 : face == FarQuad.SOUTH ? 1 : 0);
            if (ny < 0) {
                return 0;
            }
            if (nx < 0 || nx >= TileVoxels.SIZE || nz < 0 || nz >= TileVoxels.SIZE) {
                int neighbourTop = outside.top(edgeOf(face), alongEdge(face, x, z));
                if (neighbourTop != TileVoxels.UNKNOWN_TOP && y < neighbourTop && hollowAcross(face, x, y, z, neighbourTop) < 0) {
                    return 0;
                }
            } else if (ny < tile.height && tile.known(nx, nz) && covers(tile, looks, TileVoxels.index(nx, ny, nz), OPPOSITE[face], false)) {
                return 0;
            }
        }
        int state = tile.states[index];
        int appearance = looks.appearance(state, face);
        if (appearance == 0) {
            return 0;
        }
        int tint = looks.tint(state, face, tile.biomes[column]) & 0xFFFFFF;
        long snowed = face != FarQuad.DOWN && snowedShape(tile, index) ? 1L << SNOW_SHIFT : 0L;
        return FACE | snowed | (long) appearance << 32 | (long) tint << 8 | light;
    }

    /** Where one box's face toward {@code face} lies within its block ({@link FarQuad#detailPart}). */
    static int boxPart(int[] boxes, int at, int face) {
        int x0 = boxes[at];
        int y0 = boxes[at + 1];
        int z0 = boxes[at + 2];
        int x1 = boxes[at + 3];
        int y1 = boxes[at + 4];
        int z1 = boxes[at + 5];
        return switch (face) {
            case FarQuad.DOWN -> FarQuad.detailPart(x0, x1, z0, z1, y0);
            case FarQuad.UP -> FarQuad.detailPart(x0, x1, z0, z1, 16 - y1);
            case FarQuad.NORTH -> FarQuad.detailPart(x0, x1, y0, y1, z0);
            case FarQuad.SOUTH -> FarQuad.detailPart(x0, x1, y0, y1, 16 - z1);
            case FarQuad.WEST -> FarQuad.detailPart(z0, z1, y0, y1, x0);
            default -> FarQuad.detailPart(z0, z1, y0, y1, 16 - x1);
        };
    }

    /** Every plant as two crossed cards. */
    private void meshCards(TileVoxels tile, FaceLooks looks, boolean caveCulling, int lowest, int highest) {
        for (int y = lowest; y <= highest; y++) {
            for (int column = 0; column < TileVoxels.COLUMNS; column++) {
                int index = column + y * TileVoxels.COLUMNS;
                if (shapes[index] != FarShape.CARDS) {
                    continue;
                }
                int light = detailLight(tile, index, caveCulling);
                int state = tile.states[index];
                int appearance = looks.appearance(state, FarQuad.CARD);
                if (light < 0 || appearance == 0) {
                    continue;
                }
                int tint = looks.tint(state, FarQuad.CARD, tile.biomes[column]) & 0xFFFFFF;
                int x = column % TileVoxels.SIZE;
                int z = column / TileVoxels.SIZE;
                emitDetail(x, y, z, FarQuad.CARD, 1, 1, light, appearance, tint, CARD_PART);
                emitDetail(x, y, z, FarQuad.CARD_CROSSED, 1, 1, light, appearance, tint, CARD_PART);
            }
        }
    }

    // --- Lights ---

    /** A light this strong (0 to 15) or more makes a point: torches, lanterns, glowstone, lava, not redstone. */
    static final int LIGHT_POINT_EMISSION = 10;
    /** At coarse levels, an air voxel lit this brightly by blocks stands for the light beside it. */
    static final int COARSE_LIGHT_LEVEL = 13;
    /** The colour of a light inferred from the block light it spreads: a warm torch light. */
    static final int WARM_LIGHT = 0xFFB46A;
    /** A cell of lights is this many voxels a side. */
    private static final int LIGHT_CELL = 4;
    private static final int MAX_LIGHT_POINTS = 512;
    /** No floor under the light points: every light shows. */
    public static final int NO_LIGHT_FLOOR = Integer.MIN_VALUE;

    /**
     * Gathers the tile's lights into cells, a point per cell at its brightest light, leaving out
     * every light whose source lies below {@code floorY}: a light block's own row (at coarse levels
     * where its voxel's land ends, its inset), or for a voxel lit by blocks the voxel's top.
     */
    private void meshLights(TileVoxels tile, FaceLooks looks, int lowest, int highest, int floorY) {
        int cellsAcross = TileVoxels.SIZE / LIGHT_CELL;
        int cellRows = (highest + 1) / LIGHT_CELL + 1;
        int[] best = null;
        int lastState = 0;
        int lastEmission = 0;
        // A row more than the land's: a coarse voxel lit by a torch on the tile's highest ground lies over it.
        int lightRows = Math.min(Math.min(highest + 1, tile.height - 1), FarQuad.MAX_ROWS - 1);
        for (int y = lowest; y <= lightRows; y++) {
            for (int column = 0; column < TileVoxels.COLUMNS; column++) {
                int index = column + y * TileVoxels.COLUMNS;
                int state = tile.states[index];
                if (state != lastState) {
                    lastState = state;
                    lastEmission = state == 0 ? 0 : looks.lightEmission(state);
                }
                int emission = lastEmission;
                int brightness;
                int colour;
                if (emission >= LIGHT_POINT_EMISSION) {
                    brightness = emission;
                    colour = looks.lightColour(state);
                } else if (tile.level > 0 && kinds[index] == BlockKinds.AIR && (tile.light[index] & 15) >= COARSE_LIGHT_LEVEL) {
                    brightness = (tile.light[index] & 15) - 2;
                    colour = WARM_LIGHT;
                } else {
                    continue;
                }
                if (floorY != NO_LIGHT_FLOOR && lightSourceY(tile, index, y) < floorY) {
                    continue;
                }
                if (best == null) {
                    best = new int[cellsAcross * cellsAcross * cellRows * 4];
                }
                int x = column % TileVoxels.SIZE;
                int z = column / TileVoxels.SIZE;
                int cell = ((y / LIGHT_CELL) * cellsAcross + z / LIGHT_CELL) * cellsAcross + x / LIGHT_CELL;
                int at = cell * 4;
                // Per cell: the brightest light's voxel and colour, and the lights' total strength.
                if (brightness > (best[at + 2] >>> 24)) {
                    best[at] = index;
                    best[at + 2] = brightness << 24 | colour & 0xFFFFFF;
                }
                best[at + 3] += brightness;
            }
        }
        if (best == null) {
            return;
        }
        int emitted = 0;
        for (int at = 0; at < best.length && emitted < MAX_LIGHT_POINTS; at += 4) {
            if (best[at + 3] == 0) {
                continue;
            }
            int index = best[at];
            int column = index % TileVoxels.COLUMNS;
            room();
            // A cell of many lights glows stronger, up to about four torches' worth.
            int strength = Math.min(255, best[at + 3] * 4);
            FarQuad.writeLight(output, quads * FarQuad.INTS, column % TileVoxels.SIZE, index / TileVoxels.COLUMNS, column / TileVoxels.SIZE,
                strength, best[at + 2] & 0xFFFFFF);
            quads++;
            emitted++;
        }
    }

    /** The world height of the light a voxel stands for: a light block's own row, or a lit air voxel's top. */
    private int lightSourceY(TileVoxels tile, int index, int y) {
        int size = 1 << tile.level;
        int top = tile.minY + (y + 1) * size - 1;
        return kinds[index] == BlockKinds.AIR ? top : top - TileVoxels.inset(tile, index);
    }

    // --- Merging ---

    /** Greedy rectangles over the slice's mask, within rows minB to maxB; each emits one quad. */
    private void merge(int face, int slice, boolean vertical, int lowest, int extentA, int minB, int maxB) {
        for (int b = minB; b <= maxB; b++) {
            for (int a = 0; a < extentA; a++) {
                long key = mask[a + b * extentA];
                if (key == 0) {
                    continue;
                }
                int width = 1;
                while (a + width < extentA && mask[a + width + b * extentA] == key) {
                    width++;
                }
                int rows = 1;
                grow:
                while (b + rows <= maxB) {
                    int row = (b + rows) * extentA;
                    for (int i = 0; i < width; i++) {
                        if (mask[a + i + row] != key) {
                            break grow;
                        }
                    }
                    rows++;
                }
                for (int r = 0; r < rows; r++) {
                    Arrays.fill(mask, a + (b + r) * extentA, a + width + (b + r) * extentA, 0L);
                }
                emit(cellX(face, vertical, slice, a), cellY(vertical, slice, lowest, b), cellZ(face, vertical, slice, a, b), face, width, rows, key);
            }
        }
    }

    /**
     * Greedy rectangles of detail faces within a window of the slice: alike faces with the same
     * place in their blocks, grown only along an axis the place covers whole.
     */
    private void mergeDetail(int face, int slice, boolean vertical, int lowest, int extentA, int minA, int maxA, int minB, int maxB) {
        for (int b = minB; b <= maxB; b++) {
            for (int a = minA; a <= maxA; a++) {
                int cell = a + b * extentA;
                long key = mask[cell];
                if (key == 0) {
                    continue;
                }
                int part = parts[cell];
                int width = 1;
                if (FarQuad.partSpansA(part)) {
                    while (a + width <= maxA && width < FarQuad.MAX_DETAIL_EXTENT && mask[cell + width] == key && parts[cell + width] == part) {
                        width++;
                    }
                }
                int rows = 1;
                if (FarQuad.partSpansB(part)) {
                    grow:
                    while (b + rows <= maxB && rows < FarQuad.MAX_DETAIL_EXTENT) {
                        int row = cell + rows * extentA;
                        for (int i = 0; i < width; i++) {
                            if (mask[row + i] != key || parts[row + i] != part) {
                                break grow;
                            }
                        }
                        rows++;
                    }
                }
                for (int r = 0; r < rows; r++) {
                    Arrays.fill(mask, cell + r * extentA, cell + r * extentA + width, 0L);
                }
                emitDetail(cellX(face, vertical, slice, a), cellY(vertical, slice, lowest, b), cellZ(face, vertical, slice, a, b), face, width, rows,
                    (int) (key & 0xFF), (int) ((key >>> 32) & 0xFFFF), (int) ((key >>> 8) & 0xFFFFFF), part, ((key >>> SNOW_SHIFT) & 1) != 0);
            }
        }
    }

    private static int cellX(int face, boolean vertical, int slice, int a) {
        return vertical || face == FarQuad.NORTH || face == FarQuad.SOUTH ? a : slice;
    }

    private static int cellY(boolean vertical, int slice, int lowest, int b) {
        return vertical ? lowest + slice : lowest + b;
    }

    private static int cellZ(int face, boolean vertical, int slice, int a, int b) {
        if (vertical) {
            return b;
        }
        return face == FarQuad.NORTH || face == FarQuad.SOUTH ? slice : a;
    }

    private void room() {
        if ((quads + 1) * FarQuad.INTS > output.length) {
            output = Arrays.copyOf(output, output.length * 2);
        }
    }

    private void emit(int x, int y, int z, int face, int width, int rows, long key) {
        room();
        int light = (int) (key & 0xFF);
        int tint = (int) ((key >>> 8) & 0xFFFFFF);
        int appearance = (int) ((key >>> 32) & 0xFFFF);
        int inset = (int) ((key >>> 48) & 0xFF);
        int depth = (int) ((key >>> 56) & 0xF);
        int snow = (int) ((key >>> SNOW_SHIFT) & FarQuad.MAX_SNOW);
        FarQuad.write(output, quads * FarQuad.INTS, x, y, z, face, width, rows, light, appearance, tint, inset, depth, snow);
        quads++;
    }

    private void emitDetail(int x, int y, int z, int face, int width, int rows, int light, int appearance, int tint, int part) {
        emitDetail(x, y, z, face, width, rows, light, appearance, tint, part, false);
    }

    private void emitDetail(int x, int y, int z, int face, int width, int rows, int light, int appearance, int tint, int part, boolean snowed) {
        room();
        FarQuad.writeDetail(output, quads * FarQuad.INTS, x, y, z, face, width, rows, light, appearance, tint, part, snowed);
        quads++;
    }
}
