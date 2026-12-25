package de.keksuccino.fancymenu.util.video.av1.filter;

import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;
import static de.keksuccino.fancymenu.util.video.av1.filter.CdefLanes.*;

/**
 * The CDEF filter process (section 7.15.3 of the specification) for many blocks with similar strengths at once.<br><br>
 *
 * Every block has its own direction, so it needs pixels from different places. The batch first collects the differences between the pixels of a block and their neighbors,
 * and once it's full, it calculates one filter tap after the other for all of its blocks. See {@link CdefTaps} for why that's fast.
 */
final class CdefBatch {

    /** Number of rows with 8 bytes in a full batch. */
    private static final int CAPACITY = 128;
    /** The batch works with parts of 4 rows. That's a whole chroma block or half of a luma block. */
    private static final int PART_ROWS = 4;
    private static final int PRIMARY_TAPS = 4;
    /** The taps that get checked first if a pixel changed too much: the far pixels of the primary direction and of one secondary direction. */
    private static final int[] LIMIT_TAPS = {2, 3, 8, 9};

    /** Flags for blocks at the edges of the picture, because the pixels outside of it must not get used. */
    static final int EDGE_LEFT = 1;
    static final int EDGE_RIGHT = 2;
    static final int EDGE_TOP = 4;
    static final int EDGE_BOTTOM = 8;

    private CdefSource source;
    private Av1Frame picture;
    private boolean primary;
    private int primaryShift;
    private int secondaryStrength;
    private int secondaryShift;

    private int count;
    private final int[] picturePositions = new int[CAPACITY / PART_ROWS];
    private final long[] pixels = new long[CAPACITY];
    /** What has to be added to a row of neighbors to get their differences to the pixels, plus 127. */
    private final long[] bases = new long[CAPACITY];
    /**
     * Neighbor pixel - pixel + 127, one array per tap, in the order of {@link CdefSource#tapOffsets}.
     */
    private final long[][] differences = new long[CdefSource.TAPS][CAPACITY];
    /** {@link CdefTaps#bias} of the primary strengths. */
    private final long[] primaryBiases = new long[CAPACITY];
    private final long[] secondaryBiases = new long[CAPACITY];
    /** All bits set for rows with even primary strengths. */
    private final long[] evenStrengths = new long[CAPACITY];
    private final long[] primaryNear = new long[CAPACITY];
    private final long[] primaryFar = new long[CAPACITY];
    // The sum of all taps is 2 * doubledSums + singleSums
    private final long[] doubledSums = new long[CAPACITY];
    private final long[] singleSums = new long[CAPACITY];
    /** How much every pixel changes, plus 16. */
    private final long[] changes = new long[CAPACITY];
    /** The highest bit of a lane is set if the changed pixel is for sure between the lowest and the highest neighbor. */
    private final long[] insideLimits = new long[CAPACITY];

    /**
     * Prepares the batch for blocks with the same secondary strength, and primary strengths that have the same {@link CdefTaps#shift}.
     *
     * @param primary If the blocks have a primary strength.
     */
    void start(@NotNull CdefSource source, @NotNull Av1Frame picture, boolean primary, int primaryShift, int secondaryStrength, int damping) {
        this.source = source;
        this.picture = picture;
        this.primary = primary;
        this.primaryShift = primaryShift;
        if (secondaryStrength != 0) {
            this.secondaryShift = CdefTaps.shift(secondaryStrength, damping);
            Arrays.fill(this.secondaryBiases, CdefTaps.bias(secondaryStrength, this.secondaryShift));
        }
        this.secondaryStrength = secondaryStrength;
        this.count = 0;
    }

    /**
     * Adds a block. It may get filtered later, but {@link #finish()} filters everything that's left.
     *
     * @param position Index of the first pixel of the block in the source.
     * @param picturePosition Index of its first pixel in the planes of the picture.
     * @param primaryStrength Has to be 0 for a batch without primary strengths.
     * @param edges At which edges of the picture the block is, a combination of the EDGE flags.
     * @param highContrast If any two pixels in and around the block can have a difference above 127.
     */
    void add(int position, int picturePosition, int direction, int primaryStrength, int edges, boolean highContrast) {
        int row = this.count;
        byte[] source = this.source.pixels;
        int blockRows = this.source.blockRows;
        long primaryBias = this.primary ? CdefTaps.bias(primaryStrength, this.primaryShift) : 0L;
        for (int part = 0; part < blockRows; part += PART_ROWS) {
            this.picturePositions[(row + part) / PART_ROWS] = picturePosition + (part * this.picture.strides[this.source.chroma ? 1 : 0]);
            collectPixels(source, position + (part * CdefSource.STRIDE), this.pixels, this.bases, this.primaryBiases, primaryBias, this.evenStrengths, (primaryStrength & 1) - 1L, row + part);
        }
        int firstTap = this.primary ? 0 : PRIMARY_TAPS;
        int endTap = (this.secondaryStrength != 0) ? CdefSource.TAPS : PRIMARY_TAPS;
        collectDifferences(source, position, this.source.tapOffsets[direction], firstTap, endTap, this.bases, this.differences, row, blockRows == (PART_ROWS * 2));
        if (highContrast || (edges != 0)) this.correctDifferences(position, direction, edges, highContrast);
        this.count = row + blockRows;
        if (this.count == CAPACITY) this.finish();
    }

    private static void collectPixels(byte[] source, int position, long[] pixels, long[] bases, long[] primaryBiases, long primaryBias, long[] evenStrengths, long evenStrength, int row) {
        for (int i = 0; i < PART_ROWS; i++) {
            long pixel = (long) LONGS.get(source, position + (i * CdefSource.STRIDE));
            pixels[row + i] = pixel;
            bases[row + i] = LOW - pixel;
            primaryBiases[row + i] = primaryBias;
            evenStrengths[row + i] = evenStrength;
        }
    }

    private static void collectDifferences(byte[] source, int position, int[] tapOffsets, int firstTap, int endTap, long[] bases, long[][] differences, int row, boolean twoParts) {
        for (int tap = firstTap; tap < endTap; tap++) {
            long[] target = differences[tap];
            int neighbors = position + tapOffsets[tap];
            collectPart(source, neighbors, bases, target, row);
            if (twoParts) collectPart(source, neighbors + (CdefSource.STRIDE * PART_ROWS), bases, target, row + PART_ROWS);
        }
    }

    private static void collectPart(byte[] source, int position, long[] bases, long[] target, int row) {
        target[row] = (long) LONGS.get(source, position) + bases[row];
        target[row + 1] = (long) LONGS.get(source, position + CdefSource.STRIDE) + bases[row + 1];
        target[row + 2] = (long) LONGS.get(source, position + (CdefSource.STRIDE * 2)) + bases[row + 2];
        target[row + 3] = (long) LONGS.get(source, position + (CdefSource.STRIDE * 3)) + bases[row + 3];
    }

    /** Corrects the differences of the last block, for blocks where {@link #collectDifferences} doesn't get all of them right. */
    private void correctDifferences(int position, int direction, int edges, boolean highContrast) {
        for (int tap = 0; tap < CdefSource.TAPS; tap++) {
            long[] target = this.differences[tap];
            if (highContrast) collectLimited(this.source.pixels, position + this.source.tapOffsets[direction][tap], this.pixels, target, this.count, this.source.blockRows);
            if (edges == 0) continue;
            int rowOffset = CdefSource.tapRow(direction, tap);
            int columnOffset = CdefSource.tapColumn(direction, tap);
            for (int row = 0; row < this.source.blockRows; row++) {
                // Neighbors outside of the picture (CdefAvailable is 0) get replaced with the pixel itself. A difference of 0 changes neither the sum nor the limits.
                target[this.count + row] ^= (target[this.count + row] ^ LOW) & this.findOutside(row + rowOffset, columnOffset, edges);
            }
        }
    }

    /**
     * Collects differences that don't fit into 8 bits. They get limited to -127 and 128 then. That's exact enough, because the result of constrain is always 0 above 120.
     */
    private static void collectLimited(byte[] source, int position, long[] pixels, long[] target, int row, int count) {
        for (int i = 0; i < count; i++) {
            long pixel = pixels[row + i];
            long neighbor = (long) LONGS.get(source, position + (i * CdefSource.STRIDE));
            long differentHighBits = (neighbor ^ pixel) & HIGH;
            long difference = ((neighbor & LOW) + (LOW - (pixel & LOW))) ^ differentHighBits;
            // If the highest bits differ, the one of the neighbor tells the sign. The difference is too large if it has the wrong sign.
            long tooLarge = differentHighBits & (difference ^ neighbor);
            long mask = (tooLarge << 1) - (tooLarge >>> 7);
            long higher = neighbor & HIGH;
            long limit = (higher << 1) - (higher >>> 7);
            target[row + i] = difference ^ ((difference ^ limit) & mask);
        }
    }

    /** Sets all bits of the lanes with neighbors outside of the picture. */
    private long findOutside(int row, int columnOffset, int edges) {
        if ((row < 0) && ((edges & EDGE_TOP) != 0)) return -1L;
        if ((row >= this.source.blockRows) && ((edges & EDGE_BOTTOM) != 0)) return -1L;
        int bits = columnOffset * this.source.pixelBytes * 8;
        if ((bits < 0) && ((edges & EDGE_LEFT) != 0)) return -1L >>> (64 + bits);
        if ((bits > 0) && ((edges & EDGE_RIGHT) != 0)) return -1L << (64 - bits);
        return 0L;
    }

    /**
     * Filters all blocks that got added since the last time and writes them into the picture.
     */
    void finish() {
        int count = this.count;
        if (count == 0) return;
        if (this.secondaryStrength != 0) {
            // Cdef_Sec_Taps: 2 and 1
            this.addTaps(4, 4, this.secondaryBiases, this.doubledSums, this.secondaryShift);
            this.addTaps(8, 4, this.secondaryBiases, this.singleSums, this.secondaryShift);
        } else {
            Arrays.fill(this.doubledSums, 0, count, 0L);
            Arrays.fill(this.singleSums, 0, count, 0L);
        }
        if (this.primary) {
            this.addTaps(0, 2, this.primaryBiases, this.primaryNear, this.primaryShift);
            this.addTaps(2, 2, this.primaryBiases, this.primaryFar, this.primaryShift);
            addPrimarySums(this.primaryNear, this.primaryFar, this.evenStrengths, this.doubledSums, this.singleSums, count);
        }
        calculateChanges(this.doubledSums, this.singleSums, this.changes, count);
        // The weights of the primary taps have a sum of 12 / 16, and so do the secondary taps. So with only one of them, a pixel never moves further than its neighbors.
        if (this.primary && (this.secondaryStrength != 0)) this.limitChanges(count);
        this.writePixels(count);
        this.count = 0;
    }

    /**
     * Filters the last blocks and forgets the picture, so the batch doesn't keep its memory alive until it gets used again.
     */
    void close() {
        this.finish();
        this.picture = null;
    }

    /** Adds up some taps with the same weight. */
    private void addTaps(int first, int taps, long[] biases, long[] sums, int shift) {
        CdefTaps.constrain(this.differences[first], biases, sums, 0, this.count, shift, 0L);
        for (int tap = first + 1; tap < (first + taps); tap++) {
            CdefTaps.add(this.differences[tap], biases, sums, 0, this.count, shift);
        }
    }

    /** Cdef_Pri_Taps: 4 and 2 for even strengths, 3 and 3 for odd ones. */
    private static void addPrimarySums(long[] near, long[] far, long[] evenStrengths, long[] doubledSums, long[] singleSums, int count) {
        for (int i = 0; i < count; i++) {
            // 2 * (2 * near + far) or 2 * (near + far) + near + far
            long both = near[i] + far[i];
            doubledSums[i] += both + (near[i] & evenStrengths[i]);
            singleSums[i] += both & ~evenStrengths[i];
        }
    }

    private static void calculateChanges(long[] doubledSums, long[] singleSums, long[] changes, int count) {
        for (int i = 0; i < count; i++) {
            changes[i] = roundSum(doubledSums[i], singleSums[i]);
        }
    }

    /**
     * Limits the changed pixels to the lowest and highest pixel that the filter used. Pixels rarely go too far, so this first looks for a neighbor on the other side of the
     * new pixel in 4 of the taps. That's enough for almost all of them, and only the rest needs to know the real limits.
     */
    private void limitChanges(int count) {
        // A change by 1 never goes too far, because it needs at least one neighbor in the same direction
        findSmallChanges(this.changes, this.insideLimits, count);
        for (int tap : LIMIT_TAPS) {
            checkLimits(this.changes, this.differences[tap], this.insideLimits, count);
        }
        for (int row = 0; row < count; row++) {
            for (long lanes = ~this.insideLimits[row] & HIGH; lanes != 0L; lanes &= lanes - 1L) {
                this.limitLane(row, Long.numberOfTrailingZeros(lanes) - 7);
            }
        }
    }

    private static void findSmallChanges(long[] changes, long[] inside, int count) {
        for (int i = 0; i < count; i++) {
            inside[i] = areSmall(changes[i]);
        }
    }

    /**
     * Sets the highest bit of all lanes where a neighbor is at least as far away from the pixel as its change, in the same direction. This compares halves of differences and
     * changes, because whole differences don't have a free bit for the comparison. The rounding can only miss neighbors that are just far enough.
     */
    private static void checkLimits(long[] changes, long[] differences, long[] inside, int count) {
        for (int i = 0; i < count; i++) {
            long change = changes[i];
            // 64 - (change >> 1), while a half difference is 63 + ((difference + 1) >> 1)
            long key = (ONES * 72L) - ((change >>> 1) & (ONES * 15L));
            // The highest bit of all lanes with negative changes
            long negative = ((ONES * 143L) - change) & HIGH;
            inside[i] |= (((differences[i] >>> 1) & LOW) + key) ^ negative;
        }
    }

    private void limitLane(int row, int shift) {
        int lowest = 127;
        int highest = 127;
        for (long[] differences : this.differences) {
            int difference = (int) (differences[row] >>> shift) & 255;
            lowest = Math.min(lowest, difference);
            highest = Math.max(highest, difference);
        }
        // Differences have a bias of 127 and changes one of 16
        int change = (int) (this.changes[row] >>> shift) & 255;
        int limited = Math.max(lowest - 111, Math.min(highest - 111, change));
        this.changes[row] += (long) (limited - change) << shift;
    }

    private void writePixels(int count) {
        if (this.source.chroma) {
            writeChroma(this.pixels, this.changes, this.picturePositions, this.picture.planes[1], this.picture.planes[2], this.picture.strides[1], count);
        } else {
            writeLuma(this.pixels, this.changes, this.picturePositions, this.picture.planes[0], this.picture.strides[0], count);
        }
    }

    private static void writeLuma(long[] pixels, long[] changes, int[] positions, byte[] y, int stride, int count) {
        for (int part = 0; part < (count / PART_ROWS); part++) {
            int position = positions[part];
            for (int row = part * PART_ROWS; row < ((part + 1) * PART_ROWS); row++) {
                LONGS.set(y, position, pixels[row] + changes[row] - (ONES * 16L));
                position += stride;
            }
        }
    }

    private static void writeChroma(long[] pixels, long[] changes, int[] positions, byte[] u, byte[] v, int stride, int count) {
        for (int part = 0; part < (count / PART_ROWS); part++) {
            int position = positions[part];
            for (int row = part * PART_ROWS; row < ((part + 1) * PART_ROWS); row++) {
                CdefLanes.writeChroma(u, v, position, pixels[row] + changes[row] - (ONES * 16L));
                position += stride;
            }
        }
    }

}
