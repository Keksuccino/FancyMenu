package de.keksuccino.fancymenu.util.video.av1.filter;

import de.keksuccino.fancymenu.util.video.av1.Av1Constants;
import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * The deblocking filter (section 7.14 of the specification). One object per thread.<br><br>
 *
 * Edges get filtered in pieces of 8 pixels (two units of {@link DeblockEdges}): the horizontal ones by {@link DeblockRows}, the vertical ones by {@link DeblockColumns}.
 */
public final class DeblockFilter {

    /** The level bits of all units of a segment. */
    private static final long UNIT_LEVELS = DeblockEdges.LEVEL_MASK * 0x0101010101010101L;
    private static final int LEVELS = Av1Constants.MAX_LOOP_FILTER + 1;
    /** The limits of {@link DeblockKernels} for all levels of all sharpness values, at {@code sharpness * LEVELS + level}. */
    private static final long[] LIMITS = new long[8 * LEVELS];
    private static final long[] EDGE_LIMITS = new long[8 * LEVELS];
    private static final long[] VARIANCE_LIMITS = new long[8 * LEVELS];

    static {
        for (int sharpness = 0; sharpness < 8; sharpness++) {
            for (int level = 0; level < LEVELS; level++) {
                // limit, blimit and thresh of section 7.14.4
                int shift = (sharpness > 4) ? 2 : ((sharpness > 0) ? 1 : 0);
                int limit = Math.max(1, level >> shift);
                if (sharpness > 0) limit = Math.min(limit, 9 - sharpness);
                int edgeLimit = (2 * (level + 2)) + limit;
                int index = (sharpness * LEVELS) + level;
                LIMITS[index] = (DeblockKernels.PASS + limit) * 0x0001000100010001L;
                // Units with level 0 don't get filtered. The value is so far below PASS that no pixels can reach it.
                EDGE_LIMITS[index] = ((level == 0) ? (DeblockKernels.PASS - 0x1000) : (DeblockKernels.PASS + (2 * edgeLimit) + 1)) * 0x0001000100010001L;
                VARIANCE_LIMITS[index] = (DeblockKernels.PASS + (level >> 4)) * 0x0001000100010001L;
            }
        }
    }

    private final DeblockColumns columns = new DeblockColumns();
    private final DeblockRows rows = new DeblockRows();
    /** Index of the first limit for the sharpness of the current frame. */
    private int firstLimit;

    /** Filters all vertical edges of a superblock row. All blocks of the row have to be reconstructed. */
    public void filterVerticalEdges(@NotNull DecodingFrame frame, int superblockRow) {
        this.filterEdges(frame, superblockRow, true);
    }

    /**
     * Filters all horizontal edges of a superblock row, including the ones at its top. The horizontal edges of the row above and the vertical edges of both rows have to be done.
     */
    public void filterHorizontalEdges(@NotNull DecodingFrame frame, int superblockRow) {
        this.filterEdges(frame, superblockRow, false);
    }

    private void filterEdges(DecodingFrame frame, int superblockRow, boolean vertical) {
        if (!frame.deblock.isEnabled()) return;
        FrameHeader header = frame.header;
        this.firstLimit = header.loopFilterSharpness * LEVELS;
        for (int plane = 0; plane < frame.sequence.numPlanes; plane++) {
            boolean chroma = plane > 0;
            if (chroma && (header.loopFilterLevel[plane + 1] == 0)) continue;
            // Size of the picture and the superblock in units of 4 pixels of the plane. Units that start outside of the picture don't get filtered.
            int unitShift = chroma ? 3 : 2;
            int columns = (header.frameWidth + (1 << unitShift) - 1) >> unitShift;
            int rows = (header.frameHeight + (1 << unitShift) - 1) >> unitShift;
            int height = frame.superblockSize4 >> (chroma ? 1 : 0);
            int firstRow = superblockRow * height;
            int endRow = Math.min(rows, firstRow + height);
            DeblockEdges edges = frame.deblock.getEdges(vertical, chroma);
            long[] units = edges.units[(plane == 2) ? 1 : 0];
            if (vertical) {
                this.filterVertical(frame.picture, plane, edges, units, columns, firstRow, endRow);
            } else {
                this.filterHorizontal(frame.picture, plane, edges, units, columns, firstRow, endRow);
            }
        }
    }

    private void filterVertical(Av1Frame picture, int plane, DeblockEdges edges, long[] units, int columns, int firstRow, int endRow) {
        byte[] pixels = picture.planes[plane];
        int stride = picture.strides[plane];
        byte[] masks = edges.masks;
        for (int row = firstRow; row < endRow; row += DeblockEdges.SEGMENT_LENGTH) {
            int firstSegment = (row >> DeblockEdges.SEGMENT_SHIFT) * edges.segmentStep;
            int visible = getVisibleUnits(endRow - row);
            int position = Av1Frame.ORIGIN + (row * 4 * stride);
            for (int first = 0; first < columns; first += 8) {
                // The masks of 8 columns at once. Nothing gets filtered at the edge of the picture, so the first column never has edges.
                for (long left = getMasks(masks, firstSegment + first, columns - first, (first == 0) ? ~0xFFL : -1L); left != 0L; ) {
                    int index = Long.numberOfTrailingZeros(left) >> 3;
                    int mask = (int) (left >>> (index << 3)) & visible;
                    left &= ~(0xFFL << (index << 3));
                    int segment = firstSegment + first + index;
                    this.filterSegment(pixels, position + ((first + index) * 4), stride, true, plane > 0, combineUnits(units[segment], units[segment - 1], mask));
                }
            }
        }
    }

    private void filterHorizontal(Av1Frame picture, int plane, DeblockEdges edges, long[] units, int columns, int firstRow, int endRow) {
        byte[] pixels = picture.planes[plane];
        int stride = picture.strides[plane];
        byte[] masks = edges.masks;
        int lineStep = edges.lineStep;
        int segments = (columns + DeblockEdges.SEGMENT_LENGTH - 1) >> DeblockEdges.SEGMENT_SHIFT;
        for (int row = Math.max(1, firstRow); row < endRow; row++) {
            int firstSegment = row * lineStep;
            int position = Av1Frame.ORIGIN + (row * 4 * stride);
            for (int first = 0; first < segments; first += 8) {
                for (long left = getMasks(masks, firstSegment + first, segments - first, -1L); left != 0L; ) {
                    int index = Long.numberOfTrailingZeros(left) >> 3;
                    int column = (first + index) << DeblockEdges.SEGMENT_SHIFT;
                    int mask = (int) (left >>> (index << 3)) & getVisibleUnits(columns - column);
                    left &= ~(0xFFL << (index << 3));
                    int segment = firstSegment + first + index;
                    this.filterSegment(pixels, position + (column * 4), stride, false, plane > 0, combineUnits(units[segment], units[segment - lineStep], mask));
                }
            }
        }
    }

    /**
     * Reads the masks of up to 8 neighbor segments as one long.
     *
     * @param segments The number of segments that are left in the picture. The others are 0 in the result.
     * @param keep The bits of the result that are allowed.
     */
    private static long getMasks(byte[] masks, int segment, int segments, long keep) {
        long value = (long) LONGS.get(masks, segment) & keep;
        return (segments >= 8) ? value : (value & ((1L << (segments << 3)) - 1L));
    }

    /** A mask with one bit per unit of a segment, without the units after the end of the picture. */
    private static int getVisibleUnits(int unitsLeft) {
        return (1 << Math.min(unitsLeft, DeblockEdges.SEGMENT_LENGTH)) - 1;
    }

    /**
     * Combines the units on both sides of the edges of a segment: the smaller size (section 7.14.3), and the level of the current unit or the one of the previous unit if it's
     * 0.
     *
     * @param mask One bit per unit, set for units with an edge.
     * @return Units in the same format, 0 for the ones without an edge.
     */
    private static long combineUnits(long current, long previous, int mask) {
        // One bit in every unit with an edge, which then gets spread to all bits of the unit
        long edges = (mask * 0x0101010101010101L) & 0x8040201008040201L;
        edges = getNonZeroUnits(edges);
        long level = current & UNIT_LEVELS;
        long hasLevel = getNonZeroUnits(level);
        level |= previous & UNIT_LEVELS & ~hasLevel;
        return (level | (current & previous & ~UNIT_LEVELS)) & edges;
    }

    /** Returns 0xFF for all bytes that aren't 0. They must not be above 0x80. */
    private static long getNonZeroUnits(long units) {
        long bits = (units + 0x7F7F7F7F7F7F7F7FL) & 0x8080808080808080L;
        return (bits << 1) - (bits >>> 7);
    }

    /**
     * Filters all edges in a segment of a line, in pieces of 8 pixels.
     *
     * @param position The first pixel after the edge.
     * @param units The result of {@link #combineUnits}.
     */
    private void filterSegment(byte[] pixels, int position, int stride, boolean vertical, boolean chroma, long units) {
        int pieceDistance = vertical ? (8 * stride) : 8;
        while (units != 0L) {
            int piece = (int) units & 0xFFFF;
            int count = 0;
            // Most of the time, all pieces are the same
            do {
                count++;
                units >>>= 16;
            } while ((units != 0L) && (((int) units & 0xFFFF) == piece));
            int first = piece & 0xFF;
            int second = piece >> 8;
            if ((((first ^ second) & DeblockEdges.SIZE_MASK) == 0) || (first == 0) || (second == 0)) {
                this.filterPieces(pixels, position, stride, vertical, chroma, first, second, count);
            } else {
                this.filterPieces(pixels, position, stride, vertical, chroma, first, 0, count);
                this.filterPieces(pixels, position, stride, vertical, chroma, 0, second, count);
            }
            position += count * pieceDistance;
        }
    }

    /**
     * Filters neighbor pieces with the same units.
     *
     * @param first The first unit of every piece, 0 if it doesn't get filtered.
     * @param second The second unit of every piece, 0 if it doesn't get filtered. If none of them is 0, both have the same size.
     */
    private void filterPieces(byte[] pixels, int position, int stride, boolean vertical, boolean chroma, int first, int second, int count) {
        if (((first | second) & DeblockEdges.LEVEL_MASK) == 0) return;
        int size = (first | second) & DeblockEdges.SIZE_MASK;
        boolean is16 = size == DeblockEdges.SIZE_16;
        long limit = this.getLimit(LIMITS, first, second);
        long edgeLimit = this.getLimit(EDGE_LIMITS, first, second);
        long varianceLimit = this.getLimit(VARIANCE_LIMITS, first, second);
        if (vertical) {
            if (size == 0) this.columns.filter4(pixels, position, stride, count, limit, edgeLimit, varianceLimit);
            else this.columns.filter8(pixels, position, stride, count, chroma, is16, limit, edgeLimit, varianceLimit);
        } else {
            if (size == 0) this.rows.filter4(pixels, position, stride, count, limit, edgeLimit, varianceLimit);
            else this.rows.filter8(pixels, position, stride, count, chroma, is16, limit, edgeLimit, varianceLimit);
        }
    }

    /** The limits of both units of a piece, for {@link DeblockKernels}. The first unit has the lower half of the lanes. */
    private long getLimit(long[] limits, int first, int second) {
        long limit = limits[this.firstLimit + (first & DeblockEdges.LEVEL_MASK)];
        if (first == second) return limit;
        return (limit & 0xFFFFFFFFL) | (limits[this.firstLimit + (second & DeblockEdges.LEVEL_MASK)] & 0xFFFFFFFF00000000L);
    }

}
