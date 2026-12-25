package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * Vertical filters for one strip of the rows that {@link SubpelRowSplitter} created (the second filter of section 7.11.3.4 of the specification).<br><br>
 *
 * With H and L as the sums of the higher and lower parts multiplied with the halved coefficients, 256 * H + L is 4 times the sum T of the whole results of the first filter:
 * <ul>
 *     <li>Predictions are (T + 32) >> 6, which is H + ((L + 128) >> 8).</li>
 *     <li>Finished pixels are (T + 512) >> 10, which is (H + ((L + 2048) >> 8)) >> 4.</li>
 *     <li>The average with another prediction P is (P + ((T + 32) >> 6) + 16) >> 5, so the 16 can be a part of the rounding too.</li>
 * </ul>
 * H is between 2976 and 17376 (it has the bias of the rows), L between -7056 and 23184. So all sums fit into lanes with 16 bits.<br><br>
 *
 * The filters write to the outputs of {@link PredictionWriter#write(long, long, byte[], int, long[], int)}.<br><br>
 *
 * The JIT compiler moves the bounds checks of all 16 to 32 array accesses of a row in front of the loop. They are only cheap if every index is the row number times {@link SubpelSums#ROW}
 * plus a constant. With a start index as a parameter, the checks would take longer than the filter itself for low blocks. That's why every strip has its own array.
 */
final class SubpelLaneFilter {

    private static final int ROW = SubpelSums.ROW;
    private static final long BYTES = PixelLanes.BYTES;
    /** All of them have a bias of 32 * 256: it keeps the sums of the lower parts positive, and it completes the bias of predictions. */
    private static final long PREDICTION_ROUNDING = 0x2080208020802080L;
    private static final long PIXEL_ROUNDING = 0x2800280028002800L;
    private static final long AVERAGE_ROUNDING = 0x3080308030803080L;

    private SubpelLaneFilter() {
    }

    private static long rounding(byte[] target, long[] lanes) {
        if (target == null) return PREDICTION_ROUNDING;
        return (lanes == null) ? PIXEL_ROUNDING : AVERAGE_ROUNDING;
    }

    private static long join(long high, long low) {
        return high + ((low >>> 8) & BYTES);
    }

    static void taps4(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        long rounding = rounding(target, lanes);
        for (int y = 0; y < height; y++) {
            int row = y * ROW;
            long even = join(SubpelSums.taps4(rows, row, w2, w3, w4, w5), SubpelSums.taps4(rows, row + 2, w2, w3, w4, w5) + rounding);
            long odd = join(SubpelSums.taps4(rows, row + 1, w2, w3, w4, w5), SubpelSums.taps4(rows, row + 3, w2, w3, w4, w5) + rounding);
            PredictionWriter.write(even, odd, target, offset, lanes, lane + (2 * y));
            offset += targetStride;
        }
    }

    static void taps5(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        // It's the first or the last one of 6 rows
        int unit = (SubpelFilters.unitTap(filter) < 0) ? 0 : (5 * ROW);
        long rounding = rounding(target, lanes);
        for (int y = 0; y < height; y++) {
            int row = y * ROW;
            long even = join(SubpelSums.taps5(rows, row, unit, w2, w3, w4, w5), SubpelSums.taps5(rows, row + 2, unit, w2, w3, w4, w5) + rounding);
            long odd = join(SubpelSums.taps5(rows, row + 1, unit, w2, w3, w4, w5), SubpelSums.taps5(rows, row + 3, unit, w2, w3, w4, w5) + rounding);
            PredictionWriter.write(even, odd, target, offset, lanes, lane + (2 * y));
            offset += targetStride;
        }
    }

    static void taps6(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        long rounding = rounding(target, lanes);
        for (int y = 0; y < height; y++) {
            int row = y * ROW;
            long even = join(SubpelSums.taps6(rows, row, w2, w3, w4, w5), SubpelSums.taps6(rows, row + 2, w2, w3, w4, w5) + rounding);
            long odd = join(SubpelSums.taps6(rows, row + 1, w2, w3, w4, w5), SubpelSums.taps6(rows, row + 3, w2, w3, w4, w5) + rounding);
            PredictionWriter.write(even, odd, target, offset, lanes, lane + (2 * y));
            offset += targetStride;
        }
    }

    static void symmetric6(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3];
        long rounding = rounding(target, lanes);
        for (int y = 0; y < height; y++) {
            int row = y * ROW;
            long even = join(SubpelSums.symmetric6(rows, row, w1, w2, w3), SubpelSums.symmetric6(rows, row + 2, w1, w2, w3) + rounding);
            long odd = join(SubpelSums.symmetric6(rows, row + 1, w1, w2, w3), SubpelSums.symmetric6(rows, row + 3, w1, w2, w3) + rounding);
            PredictionWriter.write(even, odd, target, offset, lanes, lane + (2 * y));
            offset += targetStride;
        }
    }

    static void taps8(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w0 = c[filter], w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5], w6 = c[filter + 6], w7 = c[filter + 7];
        long rounding = rounding(target, lanes);
        for (int y = 0; y < height; y++) {
            int row = y * ROW;
            long even = join(SubpelSums.taps8(rows, row, w0, w1, w2, w3, w4, w5, w6, w7), SubpelSums.taps8(rows, row + 2, w0, w1, w2, w3, w4, w5, w6, w7) + rounding);
            long odd = join(SubpelSums.taps8(rows, row + 1, w0, w1, w2, w3, w4, w5, w6, w7), SubpelSums.taps8(rows, row + 3, w0, w1, w2, w3, w4, w5, w6, w7) + rounding);
            PredictionWriter.write(even, odd, target, offset, lanes, lane + (2 * y));
            offset += targetStride;
        }
    }

}
