package de.keksuccino.fancymenu.util.video.av1.filter;

import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

/**
 * All vertical or all horizontal edges of the luma plane or of both chroma planes of a frame.<br><br>
 *
 * Everything is in units of 4 pixels of the plane. A "line" is a possible position of edges: a column of units for vertical edges (the edges are on the left side of the
 * units), a row of units for horizontal edges (the edges are on the top side). Every line is split into segments of 8 units. Superblocks never share a segment, so threads
 * can add blocks of different superblocks at the same time.
 */
final class DeblockEdges {

    /** Base 2 logarithm of the number of units per segment. */
    static final int SEGMENT_SHIFT = 3;
    static final int SEGMENT_LENGTH = 1 << SEGMENT_SHIFT;
    /** The bits of the level in a unit. */
    static final int LEVEL_MASK = 0x3F;
    /**
     * The bits of the size in a unit. It's the size of the transform block perpendicular to the edge: no bit for 4 pixels, only the lower one for 8 and both for 16 or more.
     * So the smaller one of two sizes is just {@code a & b}.
     */
    static final int SIZE_MASK = 0xC0;
    static final int SIZE_8 = 0x40;
    static final int SIZE_16 = 0xC0;
    /** Bytes behind the last segment in {@link #masks}, so 8 of them can always get read at once. */
    private static final int MASKS_PADDING = 7;
    private static final long EVERY_UNIT = 0x0101010101010101L;

    private final boolean vertical;
    private final boolean chroma;

    /** One byte per segment: bit n is set if there is an edge at unit n of the segment. */
    byte @NotNull [] masks = new byte[0];
    /**
     * For every plane one long per segment with 8 bits per unit, the first unit in the lowest bits: {@link #LEVEL_MASK} and {@link #SIZE_MASK}. Only the first and the last
     * line of every transform block have valid values, or of every block if its inner edges don't get filtered, because the filter only looks at the units on both sides of an
     * edge.
     */
    final long @NotNull [] @NotNull [] units;
    /** Distance between the segments of two neighbor lines. */
    int lineStep;
    /** Distance between two neighbor segments of the same line. */
    int segmentStep;

    DeblockEdges(boolean vertical, boolean chroma) {
        this.vertical = vertical;
        this.chroma = chroma;
        this.units = new long[chroma ? 2 : 1][0];
    }

    /**
     * Removes all edges and prepares the object for a frame.
     *
     * @param columns Width of the plane in units, a multiple of the segment length.
     * @param rows Height of the plane in units, a multiple of the segment length.
     */
    void prepare(int columns, int rows) {
        this.lineStep = this.vertical ? 1 : (columns >> SEGMENT_SHIFT);
        this.segmentStep = this.vertical ? columns : 1;
        int segments = (columns * rows) >> SEGMENT_SHIFT;
        if (this.masks.length < (segments + MASKS_PADDING)) {
            this.masks = new byte[segments + MASKS_PADDING];
            for (int plane = 0; plane < this.units.length; plane++) {
                this.units[plane] = new long[segments];
            }
        } else {
            Arrays.fill(this.masks, 0, segments, (byte) 0);
        }
    }

    /**
     * Adds the edges of a block or a transform block.
     *
     * @param line The first line of the block.
     * @param start The first unit of the block along the edges.
     * @param lines Size of the block perpendicular to the edges.
     * @param length Size of the block along the edges.
     * @param step Number of lines between two edges.
     * @param sizeLog2 Base 2 logarithm of the size of the transform blocks perpendicular to the edges, in units.
     * @param level0 Level in the first plane.
     * @param level1 Level in the second plane, if there is one.
     */
    void add(int line, int start, int lines, int length, int step, int sizeLog2, int level0, int level1) {
        // The filters for chroma don't get larger above 8 pixels
        int size = (sizeLog2 == 0) ? 0 : (((sizeLog2 == 1) || this.chroma) ? SIZE_8 : SIZE_16);
        int offset = start & (SEGMENT_LENGTH - 1);
        int count = Math.min(length, SEGMENT_LENGTH);
        int mask = ((1 << count) - 1) << offset;
        // The segment belongs to the superblock, so no other thread changes the other units of its longs in the meantime
        long keep = ~((-1L >>> (64 - (count << 3))) << (offset << 3));
        long value0 = ((size | level0) * EVERY_UNIT) & ~keep;
        long value1 = ((size | level1) * EVERY_UNIT) & ~keep;
        byte[] masks = this.masks;
        long[] units0 = this.units[0];
        long[] units1 = this.chroma ? this.units[1] : null;
        int distance = step * this.lineStep;
        int toLastLine = distance - this.lineStep;
        int segment = (line * this.lineStep) + ((start >> SEGMENT_SHIFT) * this.segmentStep);
        // Blocks that are longer than a segment always cover whole segments
        for (int left = length; left > 0; left -= SEGMENT_LENGTH) {
            int first = segment;
            for (int edge = 0; edge < lines; edge += step) {
                int last = first + toLastLine;
                masks[first] |= (byte) mask;
                units0[first] = (units0[first] & keep) | value0;
                units0[last] = (units0[last] & keep) | value0;
                if (units1 != null) {
                    units1[first] = (units1[first] & keep) | value1;
                    units1[last] = (units1[last] & keep) | value1;
                }
                first += distance;
            }
            segment += this.segmentStep;
        }
    }

}
