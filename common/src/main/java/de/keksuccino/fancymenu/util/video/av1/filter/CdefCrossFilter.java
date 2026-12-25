package de.keksuccino.fancymenu.util.video.av1.filter;

import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;
import static de.keksuccino.fancymenu.util.video.av1.filter.CdefLanes.*;

/**
 * The CDEF filter process (section 7.15.3 of the specification) for blocks without a primary strength. Their direction is always 0, so all of them use the same neighbors:
 * the 2 pixels on the left, on the right, above and below.<br><br>
 *
 * That's why this class can filter long runs of blocks at once, row by row, with loops that the JIT compiler turns into vector instructions. It also needs only half of the
 * constrain functions: the result for a pixel and its right neighbor is the same as the one for the neighbor and its left neighbor, just with the other sign, and the same
 * goes for the pixels above and below.
 */
final class CdefCrossFilter {

    /** Shorter runs of blocks are faster in a {@link CdefBatch}. */
    static final int MIN_BLOCKS = 8;
    /** Gaps up to this number of blocks are no reason to end a run. */
    static final int MAX_GAP = 7;
    /** A constrained difference of 0. They get this offset, because their lanes get moved. */
    private static final long NEUTRAL = ONES * 8L;

    // Rows of pixels or of differences between them. All of them have one more long (8 bytes) in front of the first block of the picture and behind the last one.
    // Row r of the source is in array r modulo the number of arrays, see below.
    private final long[][] rows = new long[3][];
    private long[] biases;
    private long[] next;
    private long[] neighbors;
    private long[] differences;
    // Constrained differences to the neighbors on the right, and the same moved by one long, so all loops can use the same index
    private long[] right1;
    private long[] right2;
    private long[] right1Before;
    private long[] right2Before;
    // Constrained differences to the pixels 1 and 2 rows below
    private final long[][] below1 = new long[2][];
    private final long[][] below2 = new long[3][];
    // The sums of the near and the far taps
    private long[] near;
    private long[] far;
    private long[] result;
    // For every column the row up to which its pixels and the differences to the rows below them are still known from the row of blocks above
    private int[] knownRows = new int[0];
    /** The strength that {@link #knownRows} belong to. */
    private int knownStrength;

    private void prepare(int length) {
        if ((this.result != null) && (this.result.length >= length)) return;
        for (long[][] arrays : new long[][][]{this.rows, this.below1, this.below2}) {
            for (int i = 0; i < arrays.length; i++) {
                arrays[i] = new long[length];
            }
        }
        this.biases = new long[length];
        this.next = new long[length];
        this.neighbors = new long[length];
        this.differences = new long[length];
        this.right1 = new long[length];
        this.right2 = new long[length];
        this.right1Before = new long[length];
        this.right2Before = new long[length];
        this.near = new long[length];
        this.far = new long[length];
        this.result = new long[length];
        this.knownRows = new int[length];
        this.start();
    }

    /** Has to get called before the first block of a stripe. */
    void start() {
        Arrays.fill(this.knownRows, -1);
    }

    /**
     * Filters some blocks of a row of blocks.
     *
     * @param firstRow The first row of the blocks in the source.
     * @param columns The columns of all blocks from left to right. There should be no large gaps between them, because this also calculates everything in between.
     * @param columnCount Number of columns of 8x8 luma pixels of the picture.
     * @param pictureRow Index of the first pixel of the first row of the picture that the blocks are in.
     * @param top If the blocks are at the top of the picture.
     * @param bottom If the blocks are at the bottom of the picture.
     */
    void filter(@NotNull CdefSource source, int firstRow, int[] columns, int from, int to, int columnCount, @NotNull Av1Frame picture, int pictureRow, boolean top, boolean bottom, int strength, int damping) {
        this.prepare(columnCount + 3);
        // Index 1 is column 0
        int start = columns[from] + 1;
        int end = columns[to - 1] + 2;
        int blockRows = source.blockRows;
        int shift = CdefTaps.shift(strength, damping);
        Arrays.fill(this.biases, start - 1, end, CdefTaps.bias(strength, shift));
        if (strength != this.knownStrength) this.start();
        this.knownStrength = strength;
        if (!this.isKnown(firstRow, start, end)) {
            // What the first two rows need from the rows above them
            for (int row = firstRow - 2; row < (firstRow + 2); row++) {
                this.loadRow(source, row, start, end);
                if (row >= firstRow) this.constrain(select(this.rows, row), select(this.rows, row - 2), select(this.below2, row - 2), start, end, shift, top);
                if (row == firstRow) this.constrain(select(this.rows, row), select(this.rows, row - 1), select(this.below1, row - 1), start, end, shift, top);
            }
        }
        int lastRow = firstRow + source.blockRows - 1;
        for (int row = firstRow; row <= lastRow; row++) {
            this.loadRow(source, row + 2, start, end);
            long[] pixels = select(this.rows, row);
            long[] below1 = select(this.below1, row);
            long[] below2 = select(this.below2, row);
            long[] above1 = select(this.below1, row - 1);
            long[] above2 = select(this.below2, row - 2);
            this.constrain(select(this.rows, row + 1), pixels, below1, start, end, shift, bottom && (row == lastRow));
            this.constrain(select(this.rows, row + 2), pixels, below2, start, end, shift, bottom && (row >= (lastRow - 1)));
            this.constrainRight(pixels, start, end, source.pixelBytes, columnCount, shift);
            addTaps(this.right1, this.right1Before, below1, above1, this.near, start, end, source.pixelBytes * 8);
            addTaps(this.right2, this.right2Before, below2, above2, this.far, start, end, source.pixelBytes * 16);
            applyTaps(pixels, this.near, this.far, this.result, start, end);
            this.writeRow(source.chroma, columns, from, to, picture, pictureRow + ((row - firstRow) * picture.strides[source.chroma ? 1 : 0]));
        }
        Arrays.fill(this.knownRows, start, end, lastRow + 1);
    }

    /** If the row of blocks above has left everything that some blocks need. */
    private boolean isKnown(int firstRow, int start, int end) {
        for (int i = start; i < end; i++) {
            if (this.knownRows[i] != firstRow) return false;
        }
        return true;
    }

    /** The array for a row of the source. Row -2 is the first one. */
    private static long[] select(long[][] arrays, int row) {
        return arrays[(row + arrays.length) % arrays.length];
    }

    /** Loads the pixels of all blocks and 8 more bytes on both sides. */
    private void loadRow(@NotNull CdefSource source, int row, int start, int end) {
        long[] target = select(this.rows, row);
        byte[] pixels = source.pixels;
        int position = CdefSource.position(row) - 8;
        for (int i = start - 1; i <= end; i++) {
            target[i] = (long) LONGS.get(pixels, position + (i * 8));
        }
    }

    /** Constrains the differences between two rows, or sets them to 0 if one of them is outside of the picture (CdefAvailable is 0). */
    private void constrain(long[] neighbors, long[] pixels, long[] target, int start, int end, int shift, boolean outside) {
        if (outside) {
            Arrays.fill(target, start, end, NEUTRAL);
        } else {
            CdefTaps.subtract(neighbors, pixels, this.differences, start, end);
            CdefTaps.constrain(this.differences, this.biases, target, start, end, shift, NEUTRAL);
        }
    }

    /** Constrains the differences to both neighbors on the right. It starts 8 bytes earlier, because the first pixels need the differences between them and their left neighbors. */
    private void constrainRight(long[] pixels, int start, int end, int pixelBytes, int columnCount, int shift) {
        System.arraycopy(pixels, start, this.next, start - 1, (end - start) + 1);
        moveLeft(pixels, this.next, this.neighbors, start - 1, end, pixelBytes * 8);
        this.constrain(this.neighbors, pixels, this.right1, start - 1, end, shift, false);
        moveLeft(pixels, this.next, this.neighbors, start - 1, end, pixelBytes * 16);
        this.constrain(this.neighbors, pixels, this.right2, start - 1, end, shift, false);
        // Pixels outside of the picture don't count
        if (start == 1) {
            this.right1[0] = NEUTRAL;
            this.right2[0] = NEUTRAL;
        }
        if (end == (columnCount + 1)) {
            this.right1[end - 1] = replaceLast(this.right1[end - 1], pixelBytes * 8);
            this.right2[end - 1] = replaceLast(this.right2[end - 1], pixelBytes * 16);
        }
        System.arraycopy(this.right1, start - 1, this.right1Before, start, end - start);
        System.arraycopy(this.right2, start - 1, this.right2Before, start, end - start);
    }

    private static long replaceLast(long differences, int bits) {
        return ((differences << bits) >>> bits) | (NEUTRAL << (64 - bits));
    }

    private static void moveLeft(long[] pixels, long[] next, long[] target, int start, int end, int bits) {
        for (int i = start; i < end; i++) {
            target[i] = (pixels[i] >>> bits) | (next[i] << (64 - bits));
        }
    }

    /** Adds up the constrained differences to 4 neighbors. The ones to the left and above are the negative ones of those neighbors to this pixel. */
    private static void addTaps(long[] right, long[] rightBefore, long[] below, long[] above, long[] target, int start, int end, int bits) {
        for (int i = start; i < end; i++) {
            target[i] = right[i] + below[i] - above[i] - ((right[i] << bits) | (rightBefore[i] >>> (64 - bits)));
        }
    }

    private static void applyTaps(long[] pixels, long[] near, long[] far, long[] target, int start, int end) {
        for (int i = start; i < end; i++) {
            // Cdef_Sec_Taps are 2 and 1. With strengths up to 4 the sum is between -48 and 48, plus 128.
            long sum = (near[i] << 1) + far[i] + HIGH;
            // (8 + sum - (sum < 0)) >> 4, plus 8
            long change = ((sum + ((sum >>> 7) & ONES) + (ONES * 7L)) >>> 4) & (ONES * 15L);
            target[i] = pixels[i] + change - (ONES * 8L);
        }
    }

    private void writeRow(boolean chroma, int[] columns, int from, int to, @NotNull Av1Frame picture, int position) {
        long[] result = this.result;
        if (chroma) {
            byte[] u = picture.planes[1];
            byte[] v = picture.planes[2];
            for (int i = from; i < to; i++) {
                writeChroma(u, v, position + (columns[i] * 4), result[columns[i] + 1]);
            }
        } else {
            byte[] y = picture.planes[0];
            for (int i = from; i < to; i++) {
                LONGS.set(y, position + (columns[i] * 8), result[columns[i] + 1]);
            }
        }
    }

}
