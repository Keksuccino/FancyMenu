package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * Horizontal filters for blocks that also have a vertical filter (the first filter of section 7.11.3.4 of the specification). {@link SubpelLaneFilter} does the rest.<br><br>
 *
 * The result of the first filter has 14 bits, and the sum of the second filter would need 21 bits. To stay inside of lanes with 16 bits, every result gets split into two parts that
 * both go through the second filter separately. With S as the sum of the pixels multiplied with the halved coefficients, the result is (S + 2) >> 2 (see {@link SubpelRowFilter}).
 * So S + 2 has the result times 4, plus two bits that have to be dropped. Its higher byte is the one part, the lower byte without these two bits is the other one.<br><br>
 *
 * A row has {@link SubpelSums#ROW} longs: the higher parts of the even and odd pixels, then the lower parts of the even and odd pixels. If {@code second} isn't NULL, the filters also
 * process the strip on the right and write it there.
 */
final class SubpelRowSplitter {

    private static final long BYTES = PixelLanes.BYTES;
    private static final long LOW_BITS = 0x00FC00FC00FC00FCL;
    /** 2 to round and a bias of 32640. The vertical filter turns the bias into 8160, and its own bias adds the 32 that are missing for the bias of predictions. */
    private static final long ROUNDING = 0x7F827F827F827F82L;

    private SubpelRowSplitter() {
    }

    private static void split(long even, long odd, long[] rows, int row) {
        even += ROUNDING;
        odd += ROUNDING;
        rows[row] = (even >>> 8) & BYTES;
        rows[row + 1] = (odd >>> 8) & BYTES;
        rows[row + 2] = even & LOW_BITS;
        rows[row + 3] = odd & LOW_BITS;
    }

    static void taps4(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        for (int y = 0; y < height; y++) {
            int row = y * SubpelSums.ROW;
            split(SubpelSums.taps4(source, position, w2, w3, w4, w5), SubpelSums.taps4(source, position + 1, w2, w3, w4, w5), rows, row);
            if (second != null) split(SubpelSums.taps4(source, position + 8, w2, w3, w4, w5), SubpelSums.taps4(source, position + 9, w2, w3, w4, w5), second, row);
            position += stride;
        }
    }

    static void taps5(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        int unit = SubpelFilters.unitTap(filter);
        for (int y = 0; y < height; y++) {
            int row = y * SubpelSums.ROW;
            split(SubpelSums.taps5(source, position, unit, w2, w3, w4, w5), SubpelSums.taps5(source, position + 1, unit, w2, w3, w4, w5), rows, row);
            if (second != null) split(SubpelSums.taps5(source, position + 8, unit, w2, w3, w4, w5), SubpelSums.taps5(source, position + 9, unit, w2, w3, w4, w5), second, row);
            position += stride;
        }
    }

    static void taps6(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        for (int y = 0; y < height; y++) {
            int row = y * SubpelSums.ROW;
            split(SubpelSums.taps6(source, position, w2, w3, w4, w5), SubpelSums.taps6(source, position + 1, w2, w3, w4, w5), rows, row);
            if (second != null) split(SubpelSums.taps6(source, position + 8, w2, w3, w4, w5), SubpelSums.taps6(source, position + 9, w2, w3, w4, w5), second, row);
            position += stride;
        }
    }

    static void symmetric6(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3];
        for (int y = 0; y < height; y++) {
            int row = y * SubpelSums.ROW;
            split(SubpelSums.symmetric6(source, position, w1, w2, w3), SubpelSums.symmetric6(source, position + 1, w1, w2, w3), rows, row);
            if (second != null) split(SubpelSums.symmetric6(source, position + 8, w1, w2, w3), SubpelSums.symmetric6(source, position + 9, w1, w2, w3), second, row);
            position += stride;
        }
    }

    static void taps8(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w0 = c[filter], w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5], w6 = c[filter + 6], w7 = c[filter + 7];
        for (int y = 0; y < height; y++) {
            int row = y * SubpelSums.ROW;
            split(SubpelSums.taps8(source, position, w0, w1, w2, w3, w4, w5, w6, w7), SubpelSums.taps8(source, position + 1, w0, w1, w2, w3, w4, w5, w6, w7), rows, row);
            if (second != null) split(SubpelSums.taps8(source, position + 8, w0, w1, w2, w3, w4, w5, w6, w7), SubpelSums.taps8(source, position + 9, w0, w1, w2, w3, w4, w5, w6, w7), second, row);
            position += stride;
        }
    }

}
