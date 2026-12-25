package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * Horizontal filters for one strip of a block that has no vertical filter (the first filter of section 7.11.3.4 of the specification). See {@link PixelLanes} for the formats.<br><br>
 *
 * They write predictions into {@code lanes}, or finished pixels into {@code target} if it isn't NULL. S is the sum of all pixels multiplied with the halved coefficients:
 * <ul>
 *     <li>The filter of the specification is Round2(2 * S, 3), which is (S + 2) >> 2.</li>
 *     <li>Finished pixels are Round2(128 * ((S + 2) >> 2), 11), which is (S + 34) >> 6.</li>
 * </ul>
 * S is between -7140 and 23460, so it fits into a lane with a bias of 32768.
 */
final class SubpelRowFilter {

    private static final long PREDICTION_ROUNDING = 0x8002800280028002L;
    private static final long PIXEL_ROUNDING = 0x8022802280228022L;

    private SubpelRowFilter() {
    }

    static void taps4(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        long rounding = (target == null) ? PREDICTION_ROUNDING : PIXEL_ROUNDING;
        for (int y = 0; y < height; y++) {
            long even = SubpelSums.taps4(source, position, w2, w3, w4, w5) + rounding;
            long odd = SubpelSums.taps4(source, position + 1, w2, w3, w4, w5) + rounding;
            PredictionWriter.writeSums(even, odd, target, offset, lanes, lane + (2 * y));
            position += stride;
            offset += targetStride;
        }
    }

    static void taps5(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        int unit = SubpelFilters.unitTap(filter);
        long rounding = (target == null) ? PREDICTION_ROUNDING : PIXEL_ROUNDING;
        for (int y = 0; y < height; y++) {
            long even = SubpelSums.taps5(source, position, unit, w2, w3, w4, w5) + rounding;
            long odd = SubpelSums.taps5(source, position + 1, unit, w2, w3, w4, w5) + rounding;
            PredictionWriter.writeSums(even, odd, target, offset, lanes, lane + (2 * y));
            position += stride;
            offset += targetStride;
        }
    }

    static void taps6(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        long rounding = (target == null) ? PREDICTION_ROUNDING : PIXEL_ROUNDING;
        for (int y = 0; y < height; y++) {
            long even = SubpelSums.taps6(source, position, w2, w3, w4, w5) + rounding;
            long odd = SubpelSums.taps6(source, position + 1, w2, w3, w4, w5) + rounding;
            PredictionWriter.writeSums(even, odd, target, offset, lanes, lane + (2 * y));
            position += stride;
            offset += targetStride;
        }
    }

    static void symmetric6(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3];
        long rounding = (target == null) ? PREDICTION_ROUNDING : PIXEL_ROUNDING;
        for (int y = 0; y < height; y++) {
            long even = SubpelSums.symmetric6(source, position, w1, w2, w3) + rounding;
            long odd = SubpelSums.symmetric6(source, position + 1, w1, w2, w3) + rounding;
            PredictionWriter.writeSums(even, odd, target, offset, lanes, lane + (2 * y));
            position += stride;
            offset += targetStride;
        }
    }

    static void taps8(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w0 = c[filter], w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5], w6 = c[filter + 6], w7 = c[filter + 7];
        long rounding = (target == null) ? PREDICTION_ROUNDING : PIXEL_ROUNDING;
        for (int y = 0; y < height; y++) {
            long even = SubpelSums.taps8(source, position, w0, w1, w2, w3, w4, w5, w6, w7) + rounding;
            long odd = SubpelSums.taps8(source, position + 1, w0, w1, w2, w3, w4, w5, w6, w7) + rounding;
            PredictionWriter.writeSums(even, odd, target, offset, lanes, lane + (2 * y));
            position += stride;
            offset += targetStride;
        }
    }

}
