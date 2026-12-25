package de.keksuccino.fancymenu.util.video.av1.recon;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * Vertical filters for one strip of a block that has no horizontal filter (section 7.11.3.4 of the specification). See {@link PixelLanes} for the formats.<br><br>
 *
 * They write predictions into {@code lanes}, or finished pixels into {@code target} if it isn't NULL. S is the sum of all pixels multiplied with the halved coefficients.
 * Without a horizontal filter, the first step of the specification only multiplies every pixel with 16. Together with the vertical filter that's (S + 2) >> 2 for
 * predictions and (S + 32) >> 6 for finished pixels.<br><br>
 *
 * The even (0) and odd (1) pixels of the rows that the next row needs again stay in local variables, so every row gets loaded and split only once.
 */
final class SubpelColumnFilter {

    private static final long BYTES = PixelLanes.BYTES;
    private static final long PREDICTION_ROUNDING = 0x8002800280028002L;
    private static final long PIXEL_ROUNDING = 0x8020802080208020L;

    private SubpelColumnFilter() {
    }

    static void taps4(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        long rounding = (target == null) ? PREDICTION_ROUNDING : PIXEL_ROUNDING;
        position -= stride;
        long x = (long) LONGS.get(source, position);
        long a0 = x & BYTES, a1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + stride);
        long b0 = x & BYTES, b1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + (2 * stride));
        long c0 = x & BYTES, c1 = (x >>> 8) & BYTES;
        position += 3 * stride;
        for (int y = 0; y < height; y++) {
            x = (long) LONGS.get(source, position);
            long d0 = x & BYTES, d1 = (x >>> 8) & BYTES;
            long even = (a0 * w2) + (b0 * w3) + (c0 * w4) + (d0 * w5) + rounding;
            long odd = (a1 * w2) + (b1 * w3) + (c1 * w4) + (d1 * w5) + rounding;
            PredictionWriter.writeSums(even, odd, target, offset, lanes, lane + (2 * y));
            a0 = b0; a1 = b1; b0 = c0; b1 = c1; c0 = d0; c1 = d1;
            position += stride;
            offset += targetStride;
        }
    }

    static void taps5(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        // Counted from the last of the other 4 rows
        int unit = (SubpelFilters.unitTap(filter) - 2) * stride;
        long rounding = (target == null) ? PREDICTION_ROUNDING : PIXEL_ROUNDING;
        position -= stride;
        long x = (long) LONGS.get(source, position);
        long a0 = x & BYTES, a1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + stride);
        long b0 = x & BYTES, b1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + (2 * stride));
        long c0 = x & BYTES, c1 = (x >>> 8) & BYTES;
        position += 3 * stride;
        for (int y = 0; y < height; y++) {
            x = (long) LONGS.get(source, position);
            long d0 = x & BYTES, d1 = (x >>> 8) & BYTES;
            x = (long) LONGS.get(source, position + unit);
            long even = (x & BYTES) + (a0 * w2) + (b0 * w3) + (c0 * w4) + (d0 * w5) + rounding;
            long odd = ((x >>> 8) & BYTES) + (a1 * w2) + (b1 * w3) + (c1 * w4) + (d1 * w5) + rounding;
            PredictionWriter.writeSums(even, odd, target, offset, lanes, lane + (2 * y));
            a0 = b0; a1 = b1; b0 = c0; b1 = c1; c0 = d0; c1 = d1;
            position += stride;
            offset += targetStride;
        }
    }

    static void taps6(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5];
        long rounding = (target == null) ? PREDICTION_ROUNDING : PIXEL_ROUNDING;
        position -= 2 * stride;
        long x = (long) LONGS.get(source, position);
        long a0 = x & BYTES, a1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + stride);
        long b0 = x & BYTES, b1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + (2 * stride));
        long c0 = x & BYTES, c1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + (3 * stride));
        long d0 = x & BYTES, d1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + (4 * stride));
        long e0 = x & BYTES, e1 = (x >>> 8) & BYTES;
        position += 5 * stride;
        for (int y = 0; y < height; y++) {
            x = (long) LONGS.get(source, position);
            long f0 = x & BYTES, f1 = (x >>> 8) & BYTES;
            long even = a0 + (b0 * w2) + (c0 * w3) + (d0 * w4) + (e0 * w5) + f0 + rounding;
            long odd = a1 + (b1 * w2) + (c1 * w3) + (d1 * w4) + (e1 * w5) + f1 + rounding;
            PredictionWriter.writeSums(even, odd, target, offset, lanes, lane + (2 * y));
            a0 = b0; a1 = b1; b0 = c0; b1 = c1; c0 = d0; c1 = d1; d0 = e0; d1 = e1; e0 = f0; e1 = f1;
            position += stride;
            offset += targetStride;
        }
    }

    static void symmetric6(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3];
        long rounding = (target == null) ? PREDICTION_ROUNDING : PIXEL_ROUNDING;
        position -= 2 * stride;
        long x = (long) LONGS.get(source, position);
        long a0 = x & BYTES, a1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + stride);
        long b0 = x & BYTES, b1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + (2 * stride));
        long c0 = x & BYTES, c1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + (3 * stride));
        long d0 = x & BYTES, d1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + (4 * stride));
        long e0 = x & BYTES, e1 = (x >>> 8) & BYTES;
        position += 5 * stride;
        for (int y = 0; y < height; y++) {
            x = (long) LONGS.get(source, position);
            long f0 = x & BYTES, f1 = (x >>> 8) & BYTES;
            long even = ((a0 + f0) * w1) + ((b0 + e0) * w2) + ((c0 + d0) * w3) + rounding;
            long odd = ((a1 + f1) * w1) + ((b1 + e1) * w2) + ((c1 + d1) * w3) + rounding;
            PredictionWriter.writeSums(even, odd, target, offset, lanes, lane + (2 * y));
            a0 = b0; a1 = b1; b0 = c0; b1 = c1; c0 = d0; c1 = d1; d0 = e0; d1 = e1; e0 = f0; e1 = f1;
            position += stride;
            offset += targetStride;
        }
    }

    static void taps8(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        byte[] c = SubpelFilters.COEFFICIENTS;
        int w0 = c[filter], w1 = c[filter + 1], w2 = c[filter + 2], w3 = c[filter + 3], w4 = c[filter + 4], w5 = c[filter + 5], w6 = c[filter + 6], w7 = c[filter + 7];
        long rounding = (target == null) ? PREDICTION_ROUNDING : PIXEL_ROUNDING;
        position -= 3 * stride;
        long x = (long) LONGS.get(source, position);
        long a0 = x & BYTES, a1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + stride);
        long b0 = x & BYTES, b1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + (2 * stride));
        long c0 = x & BYTES, c1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + (3 * stride));
        long d0 = x & BYTES, d1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + (4 * stride));
        long e0 = x & BYTES, e1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + (5 * stride));
        long f0 = x & BYTES, f1 = (x >>> 8) & BYTES;
        x = (long) LONGS.get(source, position + (6 * stride));
        long g0 = x & BYTES, g1 = (x >>> 8) & BYTES;
        position += 7 * stride;
        for (int y = 0; y < height; y++) {
            x = (long) LONGS.get(source, position);
            long h0 = x & BYTES, h1 = (x >>> 8) & BYTES;
            long even = (a0 * w0) + (b0 * w1) + (c0 * w2) + (d0 * w3) + (e0 * w4) + (f0 * w5) + (g0 * w6) + (h0 * w7) + rounding;
            long odd = (a1 * w0) + (b1 * w1) + (c1 * w2) + (d1 * w3) + (e1 * w4) + (f1 * w5) + (g1 * w6) + (h1 * w7) + rounding;
            PredictionWriter.writeSums(even, odd, target, offset, lanes, lane + (2 * y));
            a0 = b0; a1 = b1; b0 = c0; b1 = c1; c0 = d0; c1 = d1; d0 = e0; d1 = e1; e0 = f0; e1 = f1; f0 = g0; f1 = g1; g0 = h0; g1 = h1;
            position += stride;
            offset += targetStride;
        }
    }

}
