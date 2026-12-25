package de.keksuccino.fancymenu.util.video.av1.filter;

import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import org.jetbrains.annotations.NotNull;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.INTS;
import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * A copy of the unfiltered pixels of a stripe with the 2 rows above and below it, because CDEF writes into the frame while other blocks still need the old pixels. It's
 * either the luma plane, or both chroma planes with U and V pixels in turns. So in both cases a block is 8 bytes wide, and the same code can filter luma and chroma.<br>
 * Around the picture it repeats the pixels at the edge. The filter doesn't use them, but this way they never add contrast to a block.<br><br>
 *
 * The distance between two rows is a constant that's large enough for all videos. That way the JIT compiler can check the bounds for all rows of a block at once.
 */
final class CdefSource {

    /** Cdef_Directions of the specification: row and column of both taps of every direction. */
    private static final int[][] DIRECTIONS = {{-1, 1, -2, 2}, {0, 1, -1, 2}, {0, 1, 0, 2}, {0, 1, 1, 2}, {1, 1, 2, 2}, {1, 0, 2, 1}, {1, 0, 2, 0}, {1, 0, 2, -1}};
    static final int TAPS = 12;
    // For all pairs of neighbors on both sides of a pixel: what has to be added to the direction, and if it's the near (0) or the far (1) pixel
    private static final int[] TAP_TURNS = {0, 0, 2, 6, 2, 6};
    private static final int[] TAP_PIXELS = {0, 1, 0, 0, 1, 1};
    private static final int BORDER_ROWS = 2;
    private static final int BORDER_BYTES = 32;
    /** Bytes from a pixel to the pixel below it. Frames are never wider than 8192 pixels. */
    static final int STRIDE = 8192 + (BORDER_BYTES * 2);

    final boolean chroma;
    /** Bytes from a pixel to the next pixel of the same plane. */
    final int pixelBytes;
    /** Height of a block in rows. */
    final int blockRows;
    byte[] pixels = new byte[0];
    /**
     * The array distances from a pixel to all neighbors that the filter uses, for every direction. The order is: primary near pixel (both sides), primary far pixel,
     * secondary near pixels (both sides of direction + 2, then of direction - 2), secondary far pixels.
     */
    final int[][] tapOffsets = new int[8][TAPS];

    CdefSource(boolean chroma) {
        this.chroma = chroma;
        this.pixelBytes = chroma ? 2 : 1;
        this.blockRows = chroma ? 4 : 8;
        for (int direction = 0; direction < 8; direction++) {
            for (int tap = 0; tap < TAPS; tap++) {
                this.tapOffsets[direction][tap] = (tapRow(direction, tap) * STRIDE) + (tapColumn(direction, tap) * this.pixelBytes);
            }
        }
    }

    /** Index of the first pixel of a row of the stripe. Row -1 and -2 are above the stripe. */
    static int position(int row) {
        return ((row + BORDER_ROWS) * STRIDE) + BORDER_BYTES;
    }

    /** Rows from a pixel to one of its neighbors, see {@link #tapOffsets}. */
    static int tapRow(int direction, int tap) {
        return DIRECTIONS[(direction + TAP_TURNS[tap >> 1]) & 7][TAP_PIXELS[tap >> 1] * 2] * (1 - ((tap & 1) * 2));
    }

    /** Columns from a pixel to one of its neighbors. */
    static int tapColumn(int direction, int tap) {
        return DIRECTIONS[(direction + TAP_TURNS[tap >> 1]) & 7][(TAP_PIXELS[tap >> 1] * 2) + 1] * (1 - ((tap & 1) * 2));
    }

    /**
     * Copies the parts of a stripe that have blocks that get filtered, and the pixels around them.
     *
     * @param startBlockRow First row of 8x8 blocks of the stripe.
     * @param endBlockRow End of the rows of 8x8 blocks, exclusive.
     * @param needed For every column of 64x64 blocks if anything in it gets filtered.
     */
    void copy(@NotNull DecodingFrame frame, int stripe, int startBlockRow, int endBlockRow, boolean[] needed) {
        int columns = frame.header.miCols >> 1;
        int rows = (endBlockRow - startBlockRow) * this.blockRows;
        int size = position(rows + BORDER_ROWS);
        if (this.pixels.length < size) this.pixels = new byte[size];
        int columns64 = (columns + 7) >> 3;
        for (int start = 0; start < columns64; start++) {
            if (!needed[start]) continue;
            int end = start + 1;
            while ((end < columns64) && needed[end]) {
                end++;
            }
            // One more 8x8 block on both sides, for the taps that reach over the edge of the blocks
            int startByte = Math.max(0, (start * 8) - 1) * 8;
            int endByte = Math.min(columns, (end * 8) + 1) * 8;
            this.copyRows(frame, stripe, startBlockRow, endBlockRow, rows, startByte, endByte - startByte);
            start = end;
        }
        for (int row = -BORDER_ROWS; row < (rows + BORDER_ROWS); row++) {
            this.repeatEdges(position(row), columns * 8);
        }
    }

    private void copyRows(@NotNull DecodingFrame frame, int stripe, int startBlockRow, int endBlockRow, int rows, int start, int length) {
        int plane = this.chroma ? 1 : 0;
        int pictureStride = frame.picture.strides[plane];
        byte[][] picture = frame.picture.planes;
        StripeBoundaries boundaries = frame.boundaries;
        int picturePosition = Av1Frame.ORIGIN + (startBlockRow * this.blockRows * pictureStride);
        for (int row = 0; row < rows; row++) {
            this.copyRow(picture, picturePosition + (row * pictureStride), row, start, length);
        }
        for (int i = 0; i < BORDER_ROWS; i++) {
            if (startBlockRow > 0) {
                this.copyRow(boundaries.cdefRows(), boundaries.rowAbove(plane, stripe, i), i - BORDER_ROWS, start, length);
            } else {
                this.copyRow(picture, picturePosition, i - BORDER_ROWS, start, length);
            }
            if (endBlockRow < (frame.header.miRows >> 1)) {
                this.copyRow(boundaries.cdefRows(), boundaries.rowBelow(plane, stripe, i), rows + i, start, length);
            } else {
                this.copyRow(picture, picturePosition + ((rows - 1) * pictureStride), rows + i, start, length);
            }
        }
    }

    private void copyRow(byte[][] planes, int position, int row, int start, int length) {
        int target = position(row) + start;
        if (this.chroma) {
            interleave(planes[1], planes[2], position + (start >> 1), this.pixels, target, length);
        } else {
            System.arraycopy(planes[0], position + start, this.pixels, target, length);
        }
    }

    /** Writes {@code length} bytes with one U pixel, one V pixel and so on. */
    private static void interleave(byte[] u, byte[] v, int position, byte[] target, int targetPosition, int length) {
        for (int i = 0; i < length; i += 8) {
            long pixels = spread((int) INTS.get(u, position + (i >> 1))) | (spread((int) INTS.get(v, position + (i >> 1))) << 8);
            LONGS.set(target, targetPosition + i, pixels);
        }
    }

    /** Moves the 4 bytes of an int into the even lanes of a long. */
    private static long spread(int bytes) {
        long value = bytes & 0xFFFFFFFFL;
        value = (value | (value << 16)) & 0x0000FFFF0000FFFFL;
        return (value | (value << 8)) & CdefLanes.EVEN;
    }

    private void repeatEdges(int position, int length) {
        byte[] pixels = this.pixels;
        for (int i = 1; i <= (BORDER_ROWS * this.pixelBytes); i++) {
            pixels[position - i] = pixels[(position - i) + this.pixelBytes];
            pixels[position + length + i - 1] = pixels[(position + length + i - 1) - this.pixelBytes];
        }
    }

}
