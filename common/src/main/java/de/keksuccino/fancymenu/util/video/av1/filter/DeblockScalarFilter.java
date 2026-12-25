package de.keksuccino.fancymenu.util.video.av1.filter;

/**
 * The deblocking filters for single pixels along an edge, for the rare values that {@link DeblockKernels} can't handle. Parameters and names are the same as there.
 */
final class DeblockScalarFilter {

    private static final int P0 = DeblockKernels.P0;
    private static final int Q0 = DeblockKernels.Q0;

    private DeblockScalarFilter() {
    }

    /** The narrow filter process (section 7.14.6.3). */
    static void filterNarrow(long[] rows, long lanes, long highVariance) {
        for (long left = lanes; left != 0L; left &= left - 1L) {
            int shift = Long.numberOfTrailingZeros(left) & ~7;
            int p1 = get(rows, P0 - 1, shift);
            int p0 = get(rows, P0, shift);
            int q0 = get(rows, Q0, shift);
            int q1 = get(rows, Q0 + 1, shift);
            boolean high = ((highVariance >>> shift) & 0x80L) != 0L;
            int filter = clampSigned((high ? clampSigned(p1 - q1) : 0) + (3 * (q0 - p0)));
            int filter1 = clampSigned(filter + 4) >> 3;
            int filter2 = clampSigned(filter + 3) >> 3;
            set(rows, Q0, shift, clampPixel(q0 - filter1));
            set(rows, P0, shift, clampPixel(p0 + filter2));
            if (!high) {
                filter = (filter1 + 1) >> 1;
                set(rows, Q0 + 1, shift, clampPixel(q1 - filter));
                set(rows, P0 - 1, shift, clampPixel(p1 + filter));
            }
        }
    }

    /**
     * The wide filter process (section 7.14.6.4).
     *
     * @param n Number of rows that the filter changes on each side of the edge: 2, 3 or 6.
     */
    static void filterWide(long[] rows, long lanes, int n) {
        int n2 = (n == 3) ? 0 : 1;
        int log2 = (n == 6) ? 4 : 3;
        for (long left = lanes; left != 0L; left &= left - 1L) {
            int shift = Long.numberOfTrailingZeros(left) & ~7;
            int sum = 1 << (log2 - 1);
            for (int j = -n; j <= n; j++) {
                sum += getInside(rows, j - n, n, shift) * ((Math.abs(j) <= n2) ? 2 : 1);
            }
            // 8 bits per result, because all results need the old pixels
            long resultP = 0L;
            long resultQ = 0L;
            for (int i = -n; i < n; i++) {
                if (i < 0) resultP |= (long) (sum >> log2) << ((i + n) << 3);
                else resultQ |= (long) (sum >> log2) << (i << 3);
                sum += getInside(rows, i + 1 + n, n, shift) - getInside(rows, i - n, n, shift) + getInside(rows, i + 1 + n2, n, shift) - getInside(rows, i - n2, n, shift);
            }
            for (int i = 0; i < n; i++) {
                set(rows, Q0 + i - n, shift, (int) (resultP >>> (i << 3)) & 0xFF);
                set(rows, Q0 + i, shift, (int) (resultQ >>> (i << 3)) & 0xFF);
            }
        }
    }

    /** A pixel of the row {@code row} relative to q0, or of the last row that the filter uses. */
    private static int getInside(long[] rows, int row, int n, int shift) {
        return get(rows, Q0 + Math.max(-(n + 1), Math.min(n, row)), shift);
    }

    private static int get(long[] rows, int row, int shift) {
        return (int) (rows[row] >>> shift) & 0xFF;
    }

    private static void set(long[] rows, int row, int shift, int value) {
        rows[row] = (rows[row] & ~(0xFFL << shift)) | ((long) value << shift);
    }

    private static int clampSigned(int value) {
        return Math.max(-128, Math.min(127, value));
    }

    private static int clampPixel(int value) {
        return Math.max(0, Math.min(255, value));
    }

}
