package de.keksuccino.fancymenu.util.video.av1.filter;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * The self-guided filter of loop restoration (sections 7.17.2 and 7.17.3 of the specification). It consists of two box filters, one with a radius of 2 (5x5 pixels) and one
 * with a radius of 1 (3x3 pixels). Some parameter sets only use one of them.<br><br>
 *
 * It's split into many small loops over {@code int} rows, because HotSpot vectorizes those: every loop only reads arrays at the same index it writes to, and never more
 * than six arrays. Only table lookups, sums of neighbors in a row and the conversion from and to bytes are loops that don't vectorize. Merging loops or reading at an
 * offset makes them several times slower on some Java versions.<br><br>
 *
 * All rows start 3 pixels to the left of the unit. Values that are needed together share one {@code int}:
 * <ul>
 *     <li>Pixel sums: the sum of the pixels in the upper 13 bits and the sum of {@code (pixel - 128)^2} in the lower 19 bits. The variance is the same with and without the
 *     subtraction, but without it, the squares of 25 pixels wouldn't fit.</li>
 *     <li>Weights: {@code 256 - A} in the upper 12 bits and B in the lower 20 bits, both like in the specification. That's enough for a sum of 16 of them.</li>
 * </ul>
 * With {@code 256 - A} instead of A, the box filter results are differences to the pixel, which is all the last step needs.
 */
final class SelfGuidedFilter {

    /** The s variables of the box filter process for every set, calculated from Sgr_Params. 0 if the set doesn't use the radius. */
    private static final int[] SCALE_5X5 = scales(25, 12, 15, 18, 21, 24, 29, 36, 45, 56, 68, 0, 0, 0, 0, 30, 75);
    private static final int[] SCALE_3X3 = scales(9, 4, 6, 8, 9, 10, 11, 12, 13, 14, 15, 5, 8, 11, 14, 0, 0);
    /** Pixel sums of a single pixel. */
    private static final int[] PIXEL_SUMS = new int[256];
    private static final int SQUARES_MASK = (1 << 19) - 1;
    private static final int PIXELS_SHIFT = 19;
    /** {@code 256 - a2} in the upper 12 bits, and the same multiplied with oneOverN in the lower 20 bits, for every z. No z is larger than 4014. */
    private static final int[] STRENGTHS_5X5 = strengths(164);
    private static final int[] STRENGTHS_3X3 = strengths(455);
    private static final int B_MASK = (1 << 20) - 1;
    private static final int A_SHIFT = 20;

    private static final int ROW_SIZE = RestorationRows.MAX_WIDTH + 16;
    /** Index of the first pixel of the unit in all rows. */
    private static final int FIRST = 3;

    private final byte[] pixels = new byte[RestorationRows.ROW_SIZE];
    /** The rows y - 1 to y + 3 of the source, if y is the next row that gets written: the pixels, and the horizontal sums of 3 and 5 of them. */
    private final int[][] source = new int[5][ROW_SIZE];
    private final int[][] sums3 = new int[5][ROW_SIZE];
    private final int[][] sums5 = new int[5][ROW_SIZE];
    /** Rows y - 1 to y + 2 of the 3x3 filter: the sums of 3 neighboring weights, and the same with the factors 3, 4, 3. */
    private final int[][] weights3 = new int[4][ROW_SIZE];
    private final int[][] outerWeights3 = new int[4][ROW_SIZE];
    /** Rows y - 1 and y + 1 of the 5x5 filter: the sums of 3 neighboring weights with the factors 5, 6, 5. */
    private int[] weights5Above = new int[ROW_SIZE];
    private int[] weights5Below = new int[ROW_SIZE];
    private final int[] boxSums = new int[ROW_SIZE];
    private final int[] scratch = new int[ROW_SIZE];
    private final int[] scratch2 = new int[ROW_SIZE];
    private final int[] differences3 = new int[ROW_SIZE];
    private final int[] differences5 = new int[ROW_SIZE];

    static {
        for (int pixel = 0; pixel < 256; pixel++) PIXEL_SUMS[pixel] = (pixel << PIXELS_SHIFT) + ((pixel - 128) * (pixel - 128));
    }

    private static int[] scales(int n, int... eps) {
        int[] scales = new int[eps.length];
        for (int set = 0; set < eps.length; set++) {
            int n2e = n * n * eps[set];
            if (n2e != 0) scales[set] = ((1 << 20) + (n2e / 2)) / n2e;
        }
        return scales;
    }

    private static int[] strengths(int oneOverN) {
        int[] strengths = new int[4096];
        for (int z = 0; z < 255; z++) {
            int a2 = (z == 0) ? 1 : (((z << 8) + (z / 2)) / (z + 1));
            strengths[z] = ((256 - a2) << A_SHIFT) | ((256 - a2) * oneOverN);
        }
        return strengths;
    }

    /**
     * @param xqd0 LrSgrXqd[ 0 ], the weight of the 5x5 filter.
     * @param xqd1 LrSgrXqd[ 1 ].
     */
    void filter(@NotNull RestorationRows rows, int set, int xqd0, int xqd1) {
        int scale5 = SCALE_5X5[set];
        int scale3 = SCALE_3X3[set];
        int factor5 = (scale5 == 0) ? 0 : xqd0;
        int factor3 = (scale3 == 0) ? 0 : (128 - xqd0 - xqd1);
        boolean use5 = factor5 != 0;
        boolean use3 = factor3 != 0;
        if (!use5 && !use3) return;

        int length = rows.width + (2 * FIRST);
        for (int i = 0; i < 5; i++) this.loadRow(rows, i - 3, i, length, use5, use3);
        if (use5) this.calculateWeights5(length, scale5);
        if (use3) this.calculateWeights3(length, scale3);
        // The 5x5 filter only calculates weights for odd rows, so this always goes on by two rows
        for (int y = 0; y < rows.height; y += 2) {
            rotate(this.source, 2);
            rotate(this.sums3, 2);
            rotate(this.sums5, 2);
            this.loadRow(rows, y + 2, 3, length, use5, use3);
            this.loadRow(rows, y + 3, 4, length, use5, use3);
            if (use5) this.calculateWeights5(length, scale5);
            if (use3) this.calculateWeights3(length, scale3);

            int[] row = this.source[1];
            if (use5) {
                addStrengths5(this.weights5Above, this.weights5Below, this.scratch, length);
                filterEvenRow5(this.weights5Above, this.weights5Below, this.scratch, row, this.differences5, length);
            }
            if (use3) this.calculateDifferences3(0, row, length);
            this.writeRow(rows, y, row, length, factor5, factor3);

            if ((y + 1) == rows.height) return;
            row = this.source[2];
            if (use5) filterOddRow5(this.weights5Below, row, this.differences5, length);
            if (use3) this.calculateDifferences3(1, row, length);
            this.writeRow(rows, y + 1, row, length, factor5, factor3);
        }
    }

    private static void rotate(int[][] rows, int count) {
        for (int i = 0; i < count; i++) {
            int[] first = rows[0];
            System.arraycopy(rows, 1, rows, 0, rows.length - 1);
            rows[rows.length - 1] = first;
        }
    }

    private void loadRow(RestorationRows rows, int row, int index, int length, boolean use5, boolean use3) {
        rows.load(row, this.pixels);
        if (use5 && use3) {
            sumPixels(this.pixels, this.source[index], this.sums3[index], this.sums5[index], length);
        } else if (use5) {
            sumPixels5(this.pixels, this.source[index], this.sums5[index], length);
        } else {
            sumPixels3(this.pixels, this.source[index], this.sums3[index], length);
        }
    }

    /** Calculates the weights of the row y + 1 for the 5x5 filter. */
    private void calculateWeights5(int length, int scale) {
        int[] weights = this.weights5Above;
        this.weights5Above = this.weights5Below;
        this.weights5Below = weights;
        int[][] sums = this.sums5;
        addRows5(sums[0], sums[1], sums[2], sums[3], sums[4], this.boxSums, length);
        measure(this.boxSums, this.scratch, length, 25, scale);
        lookUp(this.scratch, STRENGTHS_5X5, length);
        multiply(this.scratch, this.boxSums, this.scratch2, length);
        sumNeighbors(this.scratch2, this.scratch, length);
        combine(this.scratch, this.scratch2, weights, length, 5);
    }

    /** Calculates the weights of the rows y + 1 and y + 2 for the 3x3 filter. */
    private void calculateWeights3(int length, int scale) {
        rotate(this.weights3, 2);
        rotate(this.outerWeights3, 2);
        int[][] sums = this.sums3;
        for (int i = 2; i < 4; i++) {
            addRows3(sums[i - 1], sums[i], sums[i + 1], this.boxSums, length);
            measure(this.boxSums, this.scratch, length, 9, scale);
            lookUp(this.scratch, STRENGTHS_3X3, length);
            multiply(this.scratch, this.boxSums, this.scratch2, length);
            sumNeighbors(this.scratch2, this.weights3[i], length);
            combine(this.weights3[i], this.scratch2, this.outerWeights3[i], length, 3);
        }
    }

    /** @param above Index of the row above the filtered one in the weights of the 3x3 filter. */
    private void calculateDifferences3(int above, int[] source, int length) {
        int[] outerAbove = this.outerWeights3[above];
        int[] outerBelow = this.outerWeights3[above + 2];
        int[] middle = this.weights3[above + 1];
        addStrengths3(outerAbove, outerBelow, middle, this.scratch, length);
        filterRow3(outerAbove, outerBelow, middle, this.scratch, source, this.differences3, length);
    }

    private static void sumPixels(byte[] pixels, int[] source, int[] sums3, int[] sums5, int length) {
        int offset = RestorationRows.PADDING - FIRST;
        int a = PIXEL_SUMS[pixels[offset] & 255];
        int b = PIXEL_SUMS[pixels[offset + 1] & 255];
        int c = PIXEL_SUMS[pixels[offset + 2] & 255];
        int d = PIXEL_SUMS[pixels[offset + 3] & 255];
        for (int i = 2; i < (length - 2); i++) {
            int e = PIXEL_SUMS[pixels[offset + i + 2] & 255];
            int sum = b + c + d;
            source[i] = c;
            sums3[i] = sum;
            sums5[i] = sum + a + e;
            a = b;
            b = c;
            c = d;
            d = e;
        }
    }

    private static void sumPixels3(byte[] pixels, int[] source, int[] sums3, int length) {
        int offset = RestorationRows.PADDING - FIRST;
        int a = PIXEL_SUMS[pixels[offset + 1] & 255];
        int b = PIXEL_SUMS[pixels[offset + 2] & 255];
        for (int i = 2; i < (length - 2); i++) {
            int c = PIXEL_SUMS[pixels[offset + i + 1] & 255];
            source[i] = b;
            sums3[i] = a + b + c;
            a = b;
            b = c;
        }
    }

    private static void sumPixels5(byte[] pixels, int[] source, int[] sums5, int length) {
        int offset = RestorationRows.PADDING - FIRST;
        int a = PIXEL_SUMS[pixels[offset] & 255];
        int b = PIXEL_SUMS[pixels[offset + 1] & 255];
        int c = PIXEL_SUMS[pixels[offset + 2] & 255];
        int d = PIXEL_SUMS[pixels[offset + 3] & 255];
        for (int i = 2; i < (length - 2); i++) {
            int e = PIXEL_SUMS[pixels[offset + i + 2] & 255];
            source[i] = c;
            sums5[i] = a + b + c + d + e;
            a = b;
            b = c;
            c = d;
            d = e;
        }
    }

    private static void addRows3(int[] r0, int[] r1, int[] r2, int[] sums, int length) {
        for (int i = 0; i < length; i++) sums[i] = r0[i] + r1[i] + r2[i];
    }

    private static void addRows5(int[] r0, int[] r1, int[] r2, int[] r3, int[] r4, int[] sums, int length) {
        for (int i = 0; i < length; i++) sums[i] = r0[i] + r1[i] + r2[i] + r3[i] + r4[i];
    }

    /**
     * Calculates z of the specification for the sums of boxes with n pixels. The product can be larger than 2^31, but never needs more than 32 bits, so the unsigned shift gets
     * the right result out of the overflown {@code int}.
     */
    private static void measure(int[] sums, int[] z, int length, int n, int scale) {
        int bias = n * 128;
        for (int i = 0; i < length; i++) {
            int pixels = (sums[i] >>> PIXELS_SHIFT) - bias;
            z[i] = ((((sums[i] & SQUARES_MASK) * n) - (pixels * pixels)) * scale + (1 << 19)) >>> 20;
        }
    }

    private static void lookUp(int[] values, int[] table, int length) {
        for (int i = 0; i < length; i++) values[i] = table[values[i] & 4095];
    }

    /** Calculates B and puts it together with 256 - A. */
    private static void multiply(int[] strengths, int[] sums, int[] weights, int length) {
        for (int i = 0; i < length; i++) {
            int strength = strengths[i];
            weights[i] = (strength & ~B_MASK) | ((((strength & B_MASK) * (sums[i] >>> PIXELS_SHIFT)) + 2048) >>> 12);
        }
    }

    private static void sumNeighbors(int[] values, int[] sums, int length) {
        int a = values[0];
        int b = values[1];
        for (int i = 1; i < (length - 1); i++) {
            int c = values[i + 1];
            sums[i] = a + b + c;
            a = b;
            b = c;
        }
    }

    private static void combine(int[] sums, int[] values, int[] target, int length, int factor) {
        for (int i = 0; i < length; i++) target[i] = (sums[i] * factor) + values[i];
    }

    /** The A part of all weights around the pixels for the 3x3 filter. The factors are 3 for the corners and 4 for everything else. */
    private static void addStrengths3(int[] above, int[] below, int[] middle, int[] strengths, int length) {
        for (int i = 0; i < length; i++) strengths[i] = (above[i] >>> A_SHIFT) + (below[i] >>> A_SHIFT) + ((middle[i] >>> A_SHIFT) << 2);
    }

    /** Adds up the B part in the same way, and calculates {@code flt1 - u} of the specification. */
    private static void filterRow3(int[] above, int[] below, int[] middle, int[] strengths, int[] source, int[] differences, int length) {
        for (int i = 0; i < length; i++) {
            int b = (above[i] & B_MASK) + (below[i] & B_MASK) + ((middle[i] & B_MASK) << 2);
            differences[i] = (b - (strengths[i] * (source[i] >>> PIXELS_SHIFT)) + 256) >> 9;
        }
    }

    /** The A part for an even row of the 5x5 filter. */
    private static void addStrengths5(int[] above, int[] below, int[] strengths, int length) {
        for (int i = 0; i < length; i++) strengths[i] = (above[i] >>> A_SHIFT) + (below[i] >>> A_SHIFT);
    }

    /** Adds up the B part in the same way, and calculates {@code flt0 - u} of the specification. */
    private static void filterEvenRow5(int[] above, int[] below, int[] strengths, int[] source, int[] differences, int length) {
        for (int i = 0; i < length; i++) differences[i] = ((above[i] & B_MASK) + (below[i] & B_MASK) - (strengths[i] * (source[i] >>> PIXELS_SHIFT)) + 256) >> 9;
    }

    /** The same for an odd row, which only uses the weights of its own row. */
    private static void filterOddRow5(int[] weights, int[] source, int[] differences, int length) {
        for (int i = 0; i < length; i++) differences[i] = ((weights[i] & B_MASK) - ((weights[i] >>> A_SHIFT) * (source[i] >>> PIXELS_SHIFT)) + 128) >> 8;
    }

    /** If a box filter isn't used, its factor is 0 and it doesn't matter what's left in its row. */
    private void writeRow(RestorationRows rows, int row, int[] source, int length, int factor5, int factor3) {
        blend(this.differences5, this.differences3, source, this.scratch, length, factor5, factor3);
        store(this.scratch, rows.picture, rows.offset + (row * rows.stride), rows.width);
    }

    /** Adds the filtered differences to the pixels and clamps them to 0 to 255, without Math.min and Math.max because Java 17 doesn't vectorize them on ARM. */
    private static void blend(int[] differences5, int[] differences3, int[] source, int[] target, int length, int factor5, int factor3) {
        for (int i = 0; i < length; i++) {
            int value = (((differences5[i] * factor5) + (differences3[i] * factor3) + 1024) >> 11) + (source[i] >>> PIXELS_SHIFT);
            value &= ~(value >> 31);
            target[i] = (value | ((255 - value) >> 31)) & 255;
        }
    }

    private static void store(int[] row, byte[] target, int position, int width) {
        for (int i = FIRST; i < (width + FIRST); i += 8, position += 8) {
            int low = row[i] | (row[i + 1] << 8) | (row[i + 2] << 16) | (row[i + 3] << 24);
            int high = row[i + 4] | (row[i + 5] << 8) | (row[i + 6] << 16) | (row[i + 7] << 24);
            LONGS.set(target, position, (low & 0xFFFFFFFFL) | ((long) high << 32));
        }
    }

}
