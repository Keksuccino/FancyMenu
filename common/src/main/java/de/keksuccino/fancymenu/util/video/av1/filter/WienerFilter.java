package de.keksuccino.fancymenu.util.video.av1.filter;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * The Wiener filter of loop restoration (section 7.17.4 of the specification): a symmetric filter with 7 taps, first horizontally and then vertically.<br><br>
 *
 * It calculates with four 16-bit lanes per {@code long}. Two of them hold 8 pixels, the first one the even pixels and the second one the odd pixels. The lanes of
 * intermediate rows are the values of the specification plus {@link #INTERMEDIATE_OFFSET}, so they are never negative (0 to 8191).<br><br>
 *
 * The products of the vertical pass need more than 16 bits. But the taps add up to 128, so the result is {@code (128 * center + sum + 1024) >> 11}, where {@code sum} only has
 * the differences between the other rows and the center row, multiplied with their taps. That's the same as {@code (center + ((sum + 1024) >> 7)) >> 4}. The differences are
 * so small most of the time that {@code sum} fits into 16 bits. The few pixels with larger ones use two 32-bit lanes at a time instead.
 */
final class WienerFilter {

    private static final long LANES = 0x0001000100010001L;
    private static final long EVEN_BYTES = 0x00FF00FF00FF00FFL;
    private static final long ODD_BYTES = 0xFF00FF00FF00FF00L;
    private static final long EVEN_SHORTS = 0x0000FFFF0000FFFFL;
    private static final long SIGNS = 0x8000800080008000L;

    /** The variable "offset" of the specification. */
    private static final int INTERMEDIATE_OFFSET = 2048;
    /** Rounding of the horizontal pass, plus the offset (which gets divided by 8 together with the sum). */
    private static final int HORIZONTAL_ROUNDING = 4 + (INTERMEDIATE_OFFSET << 3);
    private static final long HORIZONTAL_ROUNDING_LANES = HORIZONTAL_ROUNDING * LANES;
    private static final long INTERMEDIATE_MASK = 0x1FFF1FFF1FFF1FFFL;
    /** The results of the vertical pass are this much too large until they get clamped, so negative results don't disturb their neighbor lanes. */
    private static final int RESULT_OFFSET = 512;
    private static final long RESULT_OFFSET_LANES = RESULT_OFFSET * LANES;
    /** The largest sum of differences that fits into a 16-bit lane together with its rounding. */
    private static final int MAX_SUM = Short.MAX_VALUE - 1024;
    /** Makes the sum of differences positive, a multiple of 128. Together with the rounding it's a constant that ARM processors can load with a single instruction. */
    private static final int SUM_OFFSET = 30720;
    private static final long SUM_ROUNDING_LANES = (1024 + SUM_OFFSET) * LANES;
    private static final long SHIFTED_SUM_MASK = 0x01FF01FF01FF01FFL;
    /** Replaces the offsets of the center row and the sum with the one of the results. */
    private static final long CENTER_BIAS_LANES = ((RESULT_OFFSET << 4) - INTERMEDIATE_OFFSET - (SUM_OFFSET >> 7)) * LANES;
    private static final long RESULT_MASK = 0x0FFF0FFF0FFF0FFFL;
    /** Rounding of the vertical pass with 32-bit lanes. The sum of all taps is 128, so the offset of the intermediate rows is in the sum 128 times. */
    private static final long VERTICAL_ROUNDING = 1024L + ((long) RESULT_OFFSET << 11) - (128L * INTERMEDIATE_OFFSET);
    private static final long VERTICAL_ROUNDING_LANES = VERTICAL_ROUNDING * 0x0000000100000001L;

    private final byte[] pixels = new byte[RestorationRows.ROW_SIZE];
    /** The last 7 rows after the horizontal pass, the newest one is the last one. */
    private final long[][] intermediate = new long[7][(RestorationRows.MAX_WIDTH / 4) + 4];

    /** Indexes of the 8 pixels of a row that the vertical pass can't calculate with 16-bit lanes. */
    private final int[] largeDifferences = new int[(RestorationRows.MAX_WIDTH / 8) + 1];

    /**
     * @param unit The unit in the packed form of {@link RestorationInfo}.
     */
    void filter(@NotNull RestorationRows rows, long unit) {
        int v0 = RestorationInfo.parameter(unit, 0);
        int v1 = RestorationInfo.parameter(unit, 1);
        int v2 = RestorationInfo.parameter(unit, 2);
        int h0 = RestorationInfo.parameter(unit, 3);
        int h1 = RestorationInfo.parameter(unit, 4);
        int h2 = RestorationInfo.parameter(unit, 5);
        // Number of longs per row, always even
        int length = ((rows.width + 7) >> 3) << 1;
        long[][] lines = this.intermediate;
        // All sums of differences below this limit fit into 16 bits
        long limit = Integer.highestOneBit(MAX_SUM / Math.max(1, Math.abs(v0) + Math.abs(v1) + Math.abs(v2))) * LANES;
        for (int row = -3; row < (rows.height + 3); row++) {
            long[] line = lines[0];
            System.arraycopy(lines, 1, lines, 0, 6);
            lines[6] = line;
            rows.load(row, this.pixels);
            filterHorizontally(this.pixels, line, length, h0, h1, h2);
            if (row < 3) continue;
            int target = rows.offset + ((row - 3) * rows.stride);
            int[] large = this.largeDifferences;
            if (v0 == 0) {
                int count = filterVertically5(lines[1], lines[2], lines[3], lines[4], lines[5], rows.picture, target, length, v1, v2, limit, large);
                if (count > 0) refilter(lines, rows.picture, target, v0, v1, v2, large, count);
            } else {
                int count = filterVertically7(lines[0], lines[1], lines[2], lines[3], lines[4], lines[5], line, rows.picture, target, length, v0, v1, v2, limit, large);
                if (count > 0) refilter(lines, rows.picture, target, v0, v1, v2, large, count);
            }
        }
    }

    private static void filterHorizontally(byte[] pixels, long[] target, int length, int h0, int h1, int h2) {
        // Without the clamping of the specification, sums only fit into the lanes as long as the negative taps add up to -64 or more: 64 * 255 is less than the offset
        // of 16384, and (128 + 64) * 255 + 16388 is less than 65536
        int negativeTaps = 2 * (Math.min(h0, 0) + Math.min(h1, 0) + Math.min(h2, 0));
        if (negativeTaps < -64) {
            filterHorizontallyClamped(pixels, target, length, h0, h1, h2);
        } else if (h0 == 0) {
            filterHorizontally5(pixels, target, length, h1, h2);
        } else {
            filterHorizontally7(pixels, target, length, h0, h1, h2);
        }
    }

    // One round of the loops below has 16 pixels, so they can calculate 8 pixels too many. The arrays have room for that. More than 325 bytes of bytecode keep HotSpot from
    // inlining these methods. As a part of the filter method, which has a lot more variables, the loops would be slower.

    private static void filterHorizontally7(byte[] pixels, long[] target, int length, long h0, long h1, long h2) {
        long h3 = 128 - (2 * (h0 + h1 + h2));
        for (int i = 0, position = RestorationRows.PADDING; i < length; i += 4, position += 16) {
            // The even bytes of a to d are the pixels at -3, -1, 1 and 3 next to the even pixels, the odd bytes are the ones at -2, 0, 2 and 4
            long a = (long) LONGS.get(pixels, position - 3);
            long b = (long) LONGS.get(pixels, position - 1);
            long c = (long) LONGS.get(pixels, position + 1);
            long d = (long) LONGS.get(pixels, position + 3);
            target[i] = addTaps7((a & EVEN_BYTES) + (d & EVEN_BYTES), ((a >>> 8) & EVEN_BYTES) + ((c >>> 8) & EVEN_BYTES), (b & EVEN_BYTES) + (c & EVEN_BYTES), ((b >>> 8) & EVEN_BYTES), h0, h1, h2, h3);
            target[i + 1] = addTaps7(((a >>> 8) & EVEN_BYTES) + ((d >>> 8) & EVEN_BYTES), (b & EVEN_BYTES) + (d & EVEN_BYTES), ((b >>> 8) & EVEN_BYTES) + ((c >>> 8) & EVEN_BYTES), (c & EVEN_BYTES), h0, h1, h2, h3);
            a = (long) LONGS.get(pixels, position + 5);
            b = (long) LONGS.get(pixels, position + 7);
            c = (long) LONGS.get(pixels, position + 9);
            d = (long) LONGS.get(pixels, position + 11);
            target[i + 2] = addTaps7((a & EVEN_BYTES) + (d & EVEN_BYTES), ((a >>> 8) & EVEN_BYTES) + ((c >>> 8) & EVEN_BYTES), (b & EVEN_BYTES) + (c & EVEN_BYTES), ((b >>> 8) & EVEN_BYTES), h0, h1, h2, h3);
            target[i + 3] = addTaps7(((a >>> 8) & EVEN_BYTES) + ((d >>> 8) & EVEN_BYTES), (b & EVEN_BYTES) + (d & EVEN_BYTES), ((b >>> 8) & EVEN_BYTES) + ((c >>> 8) & EVEN_BYTES), (c & EVEN_BYTES), h0, h1, h2, h3);
        }
    }

    /** The same as {@link #filterHorizontally7} if the first tap is 0. */
    private static void filterHorizontally5(byte[] pixels, long[] target, int length, long h1, long h2) {
        long h3 = 128 - (2 * (h1 + h2));
        for (int i = 0, position = RestorationRows.PADDING; i < length; i += 4, position += 16) {
            // The even bytes of a to c are the pixels at -2, 0 and 2 next to the even pixels, the odd bytes are the ones at -1, 1 and 3
            long a = (long) LONGS.get(pixels, position - 2);
            long b = (long) LONGS.get(pixels, position);
            long c = (long) LONGS.get(pixels, position + 2);
            target[i] = addTaps5((a & EVEN_BYTES) + (c & EVEN_BYTES), ((a >>> 8) & EVEN_BYTES) + ((b >>> 8) & EVEN_BYTES), (b & EVEN_BYTES), h1, h2, h3);
            target[i + 1] = addTaps5(((a >>> 8) & EVEN_BYTES) + ((c >>> 8) & EVEN_BYTES), (b & EVEN_BYTES) + (c & EVEN_BYTES), ((b >>> 8) & EVEN_BYTES), h1, h2, h3);
            a = (long) LONGS.get(pixels, position + 6);
            b = (long) LONGS.get(pixels, position + 8);
            c = (long) LONGS.get(pixels, position + 10);
            target[i + 2] = addTaps5((a & EVEN_BYTES) + (c & EVEN_BYTES), ((a >>> 8) & EVEN_BYTES) + ((b >>> 8) & EVEN_BYTES), (b & EVEN_BYTES), h1, h2, h3);
            target[i + 3] = addTaps5(((a >>> 8) & EVEN_BYTES) + ((c >>> 8) & EVEN_BYTES), (b & EVEN_BYTES) + (c & EVEN_BYTES), ((b >>> 8) & EVEN_BYTES), h1, h2, h3);
        }
    }

    /** The end of the horizontal pass. The parameters are the sums of the two pixels with the same tap, and the pixel in the center. */
    private static long addTaps7(long sum0, long sum1, long sum2, long center, long h0, long h1, long h2, long h3) {
        return (((sum0 * h0) + (sum1 * h1) + (sum2 * h2) + (center * h3) + HORIZONTAL_ROUNDING_LANES) >>> 3) & INTERMEDIATE_MASK;
    }

    private static long addTaps5(long sum1, long sum2, long center, long h1, long h2, long h3) {
        return (((sum1 * h1) + (sum2 * h2) + (center * h3) + HORIZONTAL_ROUNDING_LANES) >>> 3) & INTERMEDIATE_MASK;
    }

    /** For the rare filters whose results don't fit into 16 bits before they get clamped. */
    private static void filterHorizontallyClamped(byte[] pixels, long[] target, int length, int h0, int h1, int h2) {
        for (int i = 0, position = RestorationRows.PADDING; i < length; i += 2, position += 8) {
            long even = 0;
            long odd = 0;
            for (int j = 6; j >= 0; j -= 2) {
                even = (even << 16) | filterPixelClamped(pixels, position + j, h0, h1, h2);
                odd = (odd << 16) | filterPixelClamped(pixels, position + j + 1, h0, h1, h2);
            }
            target[i] = even;
            target[i + 1] = odd;
        }
    }

    private static int filterPixelClamped(byte[] pixels, int i, int h0, int h1, int h2) {
        int sum = ((pixels[i - 3] & 255) + (pixels[i + 3] & 255)) * h0;
        sum += ((pixels[i - 2] & 255) + (pixels[i + 2] & 255)) * h1;
        sum += ((pixels[i - 1] & 255) + (pixels[i + 1] & 255)) * h2;
        sum += (pixels[i] & 255) * (128 - (2 * (h0 + h1 + h2)));
        return Math.max(0, Math.min(8191, (sum + HORIZONTAL_ROUNDING) >> 3));
    }

    // The two methods below calculate everything with 16-bit lanes and only remember where the differences were too large for that. Calculating those pixels right away would be
    // a method call inside of the loop, even if it never happens, and then HotSpot moves all variables to the stack and back in every round.

    /**
     * @param limit A power of two in every lane. Differences from {@code -limit} to {@code limit - 1} are small enough for lanes with 16 bits.
     * @param large Gets the indexes of all 8 pixels with larger differences. Their results are wrong.
     * @return The number of these indexes.
     */
    private static int filterVertically7(long[] r0, long[] r1, long[] r2, long[] r3, long[] r4, long[] r5, long[] r6, byte[] target, int position, int length, long v0, long v1, long v2, long limit, int[] large) {
        long outside = getOutsideMask(limit);
        int count = 0;
        for (int i = 0; i < length; i += 2, position += 8) {
            int j = i + 1;
            long center0 = r3[i];
            long center1 = r3[j];
            long even0 = r0[i] + r6[i] - (center0 << 1);
            long even1 = r1[i] + r5[i] - (center0 << 1);
            long even2 = r2[i] + r4[i] - (center0 << 1);
            long odd0 = r0[j] + r6[j] - (center1 << 1);
            long odd1 = r1[j] + r5[j] - (center1 << 1);
            long odd2 = r2[j] + r4[j] - (center1 << 1);
            if ((((even0 + limit) | (even1 + limit) | (even2 + limit) | (odd0 + limit) | (odd1 + limit) | (odd2 + limit)) & outside) != 0L) large[count++] = i;
            store(target, position, addDifferences(center0, (even0 * v0) + (even1 * v1) + (even2 * v2)), addDifferences(center1, (odd0 * v0) + (odd1 * v1) + (odd2 * v2)));
        }
        return count;
    }

    /** The same as {@link #filterVertically7} if the first tap is 0. */
    private static int filterVertically5(long[] r1, long[] r2, long[] r3, long[] r4, long[] r5, byte[] target, int position, int length, long v1, long v2, long limit, int[] large) {
        long outside = getOutsideMask(limit);
        int count = 0;
        for (int i = 0; i < length; i += 2, position += 8) {
            int j = i + 1;
            long center0 = r3[i];
            long center1 = r3[j];
            long even1 = r1[i] + r5[i] - (center0 << 1);
            long even2 = r2[i] + r4[i] - (center0 << 1);
            long odd1 = r1[j] + r5[j] - (center1 << 1);
            long odd2 = r2[j] + r4[j] - (center1 << 1);
            if ((((even1 + limit) | (even2 + limit) | (odd1 + limit) | (odd2 + limit)) & outside) != 0L) large[count++] = i;
            store(target, position, addDifferences(center0, (even1 * v1) + (even2 * v2)), addDifferences(center1, (odd1 * v1) + (odd2 * v2)));
        }
        return count;
    }

    /** Calculates the vertical pass again for the pixels with large differences. */
    private static void refilter(long[][] lines, byte[] target, int position, long v0, long v1, long v2, int[] large, int count) {
        long v3 = 128 - (2 * (v0 + v1 + v2));
        for (int n = 0; n < count; n++) {
            int i = large[n];
            int j = i + 1;
            long even = filterLanes(lines[0][i] + lines[6][i], lines[1][i] + lines[5][i], lines[2][i] + lines[4][i], lines[3][i], v0, v1, v2, v3);
            long odd = filterLanes(lines[0][j] + lines[6][j], lines[1][j] + lines[5][j], lines[2][j] + lines[4][j], lines[3][j], v0, v1, v2, v3);
            store(target, position + (i * 4), even, odd);
        }
    }

    /**
     * The bits that no lane of {@code difference + limit} has if all differences are inside of the limit. The lanes of differences are signed, so a negative sum borrows from the
     * lane above it, but the lowest lane outside of the limit always gets found.
     */
    private static long getOutsideMask(long limit) {
        return (-2 * (limit & 0xFFFF) & 0xFFFF) * LANES;
    }

    /** The end of the vertical pass for 16-bit lanes. The sums are signed, the rounding makes them positive. */
    private static long addDifferences(long center, long sums) {
        return ((center + CENTER_BIAS_LANES + (((sums + SUM_ROUNDING_LANES) >>> 7) & SHIFTED_SUM_MASK)) >>> 4) & RESULT_MASK;
    }

    /** The vertical pass for large differences, with two 32-bit lanes at a time. */
    private static long filterLanes(long s0, long s1, long s2, long s3, long v0, long v1, long v2, long v3) {
        long low = ((s0 & EVEN_SHORTS) * v0) + ((s1 & EVEN_SHORTS) * v1) + ((s2 & EVEN_SHORTS) * v2) + ((s3 & EVEN_SHORTS) * v3) + VERTICAL_ROUNDING_LANES;
        long high = (((s0 >>> 16) & EVEN_SHORTS) * v0) + (((s1 >>> 16) & EVEN_SHORTS) * v1) + (((s2 >>> 16) & EVEN_SHORTS) * v2) + (((s3 >>> 16) & EVEN_SHORTS) * v3) + VERTICAL_ROUNDING_LANES;
        return ((low >>> 11) & EVEN_SHORTS) | ((high << 5) & ~EVEN_SHORTS);
    }

    /** Clamps 8 results, which still have the {@link #RESULT_OFFSET}, and writes them. */
    private static void store(byte[] target, int position, long even, long odd) {
        // For results from 0 to 255 this only removes the offset, all others get at least one bit in the upper half of their lane
        long evenPixels = even ^ RESULT_OFFSET_LANES;
        long oddPixels = odd ^ RESULT_OFFSET_LANES;
        if (((evenPixels | oddPixels) & ODD_BYTES) != 0) {
            evenPixels = clamp(even);
            oddPixels = clamp(odd);
        }
        LONGS.set(target, position, evenPixels | (oddPixels << 8));
    }

    private static long clamp(long lanes) {
        // The sign bit gets borrowed by lanes that are smaller than the offset, so it's only left in lanes that aren't negative
        long values = (lanes | SIGNS) - RESULT_OFFSET_LANES;
        long notNegative = values & SIGNS;
        values &= notNegative - (notNegative >>> 15);
        long tooLarge = (values + 0x7F007F007F007F00L) & SIGNS;
        return (values | (tooLarge - (tooLarge >>> 15))) & EVEN_BYTES;
    }

}
