package de.keksuccino.fancymenu.util.video.av1.grain;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * The film grain that the noise of a plane gets cut out of: LumaGrain, CbGrain or CrGrain of the specification (section 7.18.3.3).
 */
final class GrainTemplate {

    static final int LUMA_WIDTH = 82;
    static final int LUMA_HEIGHT = 73;
    static final int CHROMA_WIDTH = 44;
    static final int CHROMA_HEIGHT = 38;

    /** Rows above and columns on the left and right side that don't get filtered, because the filter reads that far. */
    private static final int BORDER = 3;
    /**
     * The filter adds up three neighboring samples at once, in three lanes of one long. A sum is always closer to 0 than 25 * 128 * 128 = 409600, so with a bias of 2^20
     * it's never negative and fits into 21 bits. The rounding value is small enough to fit too.
     */
    private static final int LANE_BITS = 21;
    private static final int LANE_MASK = (1 << LANE_BITS) - 1;
    private static final int SUM_BIAS_BITS = 20;
    /** The white noise gets written in groups of 4 samples, and packing the last row reads 2 samples after it. */
    private static final int SLACK = 4;

    /** The samples from -128 to 127, row after row without gaps. */
    final byte[] grain;
    private final int width;
    private final int height;
    private final int groups;
    /** The 3 rows above the current one. The entry of a column has the samples of the column and the two columns after it in its lanes. */
    private final long[] packedRows;
    /** The sums of the filter for three neighboring samples per entry, without the samples of the current row. */
    private final long[] packedSums;
    private final int[] sums;

    GrainTemplate(int width, int height) {
        this.width = width;
        this.height = height;
        this.groups = (width - (2 * BORDER) + 2) / 3;
        this.grain = new byte[(width * height) + SLACK];
        this.packedRows = new long[BORDER * width];
        this.packedSums = new long[this.groups];
        this.sums = new int[this.groups * 3];
    }

    /**
     * Generates white noise and runs the auto-regressive filter over it.
     *
     * @param coefficients The rows above the sample from top to bottom, then the samples on the left side of it, then the luma coefficient.
     * @param luma The luma grain if the chroma grain depends on it.
     */
    void generate(int seed, int scaleShift, int @NotNull [] coefficients, int lag, int shift, @Nullable GrainTemplate luma) {
        fillWithNoise(this.grain, this.width * this.height, seed, 4 + scaleShift);
        for (int y = 0; y < BORDER; y++) {
            this.packRow(y);
        }
        int left = 2 * lag * lag + lag;
        for (int y = BORDER; y < this.height; y++) {
            this.sumRowsAbove(y, coefficients, lag, shift);
            if (luma != null) this.addLuma(luma.grain, y, coefficients[left + lag]);
            this.filterRow(y, (lag > 2) ? coefficients[left + lag - 3] : 0, (lag > 1) ? coefficients[left + lag - 2] : 0, (lag > 0) ? coefficients[left + lag - 1] : 0, shift);
            this.packRow(y);
        }
    }

    /**
     * Fills the samples with values of the Gaussian sequence. The random number process (section 7.18.3.2) shifts one new bit into the top of a 16-bit register for every
     * number. The new bit depends on the bits 0, 1, 3 and 12, so four new bits can get calculated at once before a new bit would depend on another new one.
     */
    private static void fillWithNoise(byte[] grain, int count, int seed, int shift) {
        short[] gaussian = GaussianSequence.VALUES;
        int rounding = 1 << (shift - 1);
        int register = seed;
        for (int i = 0; i < count; i += 4) {
            register |= ((register ^ (register >> 1) ^ (register >> 3) ^ (register >> 12)) & 15) << 16;
            grain[i] = (byte) ((gaussian[(register >> 6) & 2047] + rounding) >> shift);
            grain[i + 1] = (byte) ((gaussian[(register >> 7) & 2047] + rounding) >> shift);
            grain[i + 2] = (byte) ((gaussian[(register >> 8) & 2047] + rounding) >> shift);
            grain[i + 3] = (byte) ((gaussian[(register >> 9) & 2047] + rounding) >> shift);
            register >>= 4;
        }
    }

    /**
     * Saves a finished row for the filter of the rows below. Lanes with negative samples borrow from the next lane, which is fine, because the math is linear and only the
     * sums get split into lanes again.
     */
    private void packRow(int y) {
        byte[] grain = this.grain;
        long[] packed = this.packedRows;
        int to = (y % BORDER) * this.width;
        int from = y * this.width;
        long a = grain[from];
        long b = grain[from + 1];
        for (int x = 0; x < this.width; x++) {
            long c = grain[from + x + 2];
            packed[to + x] = a + (b << LANE_BITS) + (c << (2 * LANE_BITS));
            a = b;
            b = c;
        }
    }

    private void sumRowsAbove(int y, int[] coefficients, int lag, int shift) {
        long[] packedSums = this.packedSums;
        long start = (1L << SUM_BIAS_BITS) + (1L << (shift - 1));
        start |= (start << LANE_BITS) | (start << (2 * LANE_BITS));
        for (int i = 0; i < packedSums.length; i++) {
            packedSums[i] = start;
        }
        for (int row = 0; row < lag; row++) {
            int packed = ((y - lag + row) % BORDER) * this.width;
            int c = (row * ((2 * lag) + 1)) + lag;
            int c0 = (lag > 2) ? coefficients[c - 3] : 0;
            int c1 = (lag > 1) ? coefficients[c - 2] : 0;
            int c5 = (lag > 1) ? coefficients[c + 2] : 0;
            int c6 = (lag > 2) ? coefficients[c + 3] : 0;
            sumRow(packedSums, this.packedRows, packed, c0, c1, coefficients[c - 1], coefficients[c], coefficients[c + 1], c5, c6);
        }
        int[] sums = this.sums;
        for (int i = 0; i < packedSums.length; i++) {
            long lanes = packedSums[i];
            int x = 3 * i;
            sums[x] = (int) lanes & LANE_MASK;
            sums[x + 1] = (int) (lanes >>> LANE_BITS) & LANE_MASK;
            sums[x + 2] = (int) (lanes >>> (2 * LANE_BITS)) & LANE_MASK;
        }
    }

    private static void sumRow(long[] sums, long[] row, int position, long c0, long c1, long c2, long c3, long c4, long c5, long c6) {
        for (int i = 0; i < sums.length; i++) {
            int p = position + (3 * i);
            sums[i] += (row[p] * c0) + (row[p + 1] * c1) + (row[p + 2] * c2) + (row[p + 3] * c3) + (row[p + 4] * c4) + (row[p + 5] * c5) + (row[p + 6] * c6);
        }
    }

    /**
     * Adds the average of the 2x2 luma samples at the position of every chroma sample.
     */
    private void addLuma(byte[] luma, int y, int coefficient) {
        int[] sums = this.sums;
        int top = ((((y - BORDER) << 1) + BORDER) * LUMA_WIDTH) + BORDER;
        int bottom = top + LUMA_WIDTH;
        for (int x = 0; x < this.width - (2 * BORDER); x++) {
            int sum = luma[top + (2 * x)] + luma[top + (2 * x) + 1] + luma[bottom + (2 * x)] + luma[bottom + (2 * x) + 1];
            sums[x] += ((sum + 2) >> 2) * coefficient;
        }
    }

    /**
     * Adds the samples on the left side and finishes the row. Every sample has to wait for the one before it, so the latest sample gets added as late as possible.
     */
    private void filterRow(int y, int c3, int c2, int c1, int shift) {
        byte[] grain = this.grain;
        int[] sums = this.sums;
        int bias = 1 << (SUM_BIAS_BITS - shift);
        int position = (y * this.width) + BORDER;
        int third = grain[position - 3];
        int second = grain[position - 2];
        int first = grain[position - 1];
        for (int x = 0; x < this.width - (2 * BORDER); x++) {
            int sample = (grain[position + x] - bias) + (((sums[x] + (third * c3) + (second * c2)) + (first * c1)) >> shift);
            if (sample != (byte) sample) sample = (sample < 0) ? -128 : 127;
            grain[position + x] = (byte) sample;
            third = second;
            second = first;
            first = sample;
        }
    }

}
