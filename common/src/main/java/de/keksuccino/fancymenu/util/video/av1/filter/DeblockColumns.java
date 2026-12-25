package de.keksuccino.fancymenu.util.video.av1.filter;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.INTS;
import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * Does the same as {@link DeblockRows} for vertical edges: transposes the pixels, so the columns next to the edge become rows. One object per thread.<br><br>
 *
 * Transposing works with swaps: the two squares of 1x1, 2x2 or 4x4 pixels at both sides of a diagonal change their places, for all such pairs in two rows at once.
 */
final class DeblockColumns {

    private static final int P0 = DeblockKernels.P0;
    private static final int Q0 = DeblockKernels.Q0;

    /** The pixels of the squares with 1, 2 and 4 pixels that get swapped. */
    private static final long SWAP_1 = 0x00FF00FF00FF00FFL;
    private static final long SWAP_2 = 0x0000FFFF0000FFFFL;
    private static final long SWAP_4 = 0x00000000FFFFFFFFL;

    /** The 8 columns on both sides of an edge, with 8 pixels each. */
    private final long[] columns = new long[DeblockKernels.ROWS];

    /** Filters pieces of an edge with a filter size of 4. */
    void filter4(byte[] pixels, int position, int stride, int count, long limit, long edgeLimit, long varianceLimit) {
        long[] columns = this.columns;
        for (int piece = 0; piece < count; piece++, position += 8 * stride) {
            load4(pixels, position - 2, stride, columns, P0 - 1);
            long p1 = columns[P0 - 1];
            long p0 = columns[P0];
            long q0 = columns[Q0];
            long q1 = columns[Q0 + 1];
            long lanes = DeblockKernels.measure4(p1, p0, q0, q1, limit, edgeLimit);
            if (lanes == 0L) continue;
            DeblockKernels.filterNarrow(columns, p1, p0, q0, q1, lanes, varianceLimit, edgeLimit);
            store4(columns, P0 - 1, pixels, position - 2, stride);
        }
    }

    /**
     * Filters pieces of an edge with a filter size of 8 or 16.
     *
     * @param is16 If the filter size is 16, only for luma.
     */
    void filter8(byte[] pixels, int position, int stride, int count, boolean chroma, boolean is16, long limit, long edgeLimit, long varianceLimit) {
        for (int piece = 0; piece < count; piece++, position += 8 * stride) this.filterPiece8(pixels, position, stride, chroma, is16, limit, edgeLimit, varianceLimit);
    }

    private void filterPiece8(byte[] pixels, int position, int stride, boolean chroma, boolean is16, long limit, long edgeLimit, long varianceLimit) {
        int upper = position - 4;
        int lower = upper + (4 * stride);
        long a = (long) LONGS.get(pixels, upper);
        long b = (long) LONGS.get(pixels, upper + stride);
        long c = (long) LONGS.get(pixels, upper + (2 * stride));
        long d = (long) LONGS.get(pixels, upper + (3 * stride));
        long e = (long) LONGS.get(pixels, lower);
        long f = (long) LONGS.get(pixels, lower + stride);
        long g = (long) LONGS.get(pixels, lower + (2 * stride));
        long h = (long) LONGS.get(pixels, lower + (3 * stride));
        long p3 = (a & SWAP_4) | (e << 32);
        long p2 = (b & SWAP_4) | (f << 32);
        long p1 = (c & SWAP_4) | (g << 32);
        long p0 = (d & SWAP_4) | (h << 32);
        long q0 = (a >>> 32) | (e & ~SWAP_4);
        long q1 = (b >>> 32) | (f & ~SWAP_4);
        long q2 = (c >>> 32) | (g & ~SWAP_4);
        long q3 = (d >>> 32) | (h & ~SWAP_4);
        long swap = ((p3 >>> 8) ^ p2) & SWAP_1; p3 ^= swap << 8; p2 ^= swap;
        swap = ((p1 >>> 8) ^ p0) & SWAP_1; p1 ^= swap << 8; p0 ^= swap;
        swap = ((q0 >>> 8) ^ q1) & SWAP_1; q0 ^= swap << 8; q1 ^= swap;
        swap = ((q2 >>> 8) ^ q3) & SWAP_1; q2 ^= swap << 8; q3 ^= swap;
        swap = ((p3 >>> 16) ^ p1) & SWAP_2; p3 ^= swap << 16; p1 ^= swap;
        swap = ((p2 >>> 16) ^ p0) & SWAP_2; p2 ^= swap << 16; p0 ^= swap;
        swap = ((q0 >>> 16) ^ q2) & SWAP_2; q0 ^= swap << 16; q2 ^= swap;
        swap = ((q1 >>> 16) ^ q3) & SWAP_2; q1 ^= swap << 16; q3 ^= swap;

        long measured = chroma ? DeblockKernels.measure6(p2, p1, p0, q0, q1, q2, limit, edgeLimit) : DeblockKernels.measure8(p3, p2, p1, p0, q0, q1, q2, q3, limit, edgeLimit);
        if (measured == 0L) return;
        long flat = DeblockKernels.getFlat(measured);
        long narrow = (measured & DeblockKernels.LANES) ^ flat;
        long[] columns = this.columns;
        if (flat != 0L) {
            columns[P0 - 3] = p3;
            columns[P0 - 2] = p2;
            columns[P0 - 1] = p1;
            columns[P0] = p0;
            columns[Q0] = q0;
            columns[Q0 + 1] = q1;
            columns[Q0 + 2] = q2;
            columns[Q0 + 3] = q3;
        }
        if (narrow != 0L) DeblockKernels.filterNarrow(columns, p1, p0, q0, q1, narrow, varianceLimit, edgeLimit);
        if (chroma || (flat == 0L)) {
            // Only 2 pixels on each side can change
            if (flat != 0L) DeblockKernels.filterWide6(columns, flat, edgeLimit);
            store4(columns, P0 - 1, pixels, position - 2, stride);
            return;
        }
        long outerFlat = 0L;
        if (is16) {
            load4(pixels, position - 8, stride, columns, 0);
            load4(pixels, position + 4, stride, columns, Q0 + 4);
            outerFlat = flat & DeblockKernels.measureOuter(columns);
        }
        if (outerFlat != flat) DeblockKernels.filterWide8(columns, flat ^ outerFlat, edgeLimit);
        if (outerFlat == 0L) {
            store8(columns, P0 - 3, pixels, position - 4, stride);
            return;
        }
        DeblockKernels.filterWide14(columns, outerFlat, edgeLimit);
        store8(columns, 0, pixels, position - 8, stride);
        store8(columns, Q0, pixels, position, stride);
    }

    /** Transposes 4 columns with a height of 8 pixels into 4 rows. */
    private static void load4(byte[] pixels, int position, int stride, long[] columns, int target) {
        int lower = position + (4 * stride);
        long a = ((int) INTS.get(pixels, position) & SWAP_4) | ((long) (int) INTS.get(pixels, lower) << 32);
        long b = ((int) INTS.get(pixels, position + stride) & SWAP_4) | ((long) (int) INTS.get(pixels, lower + stride) << 32);
        long c = ((int) INTS.get(pixels, position + (2 * stride)) & SWAP_4) | ((long) (int) INTS.get(pixels, lower + (2 * stride)) << 32);
        long d = ((int) INTS.get(pixels, position + (3 * stride)) & SWAP_4) | ((long) (int) INTS.get(pixels, lower + (3 * stride)) << 32);
        long swap = ((a >>> 8) ^ b) & SWAP_1; a ^= swap << 8; b ^= swap;
        swap = ((c >>> 8) ^ d) & SWAP_1; c ^= swap << 8; d ^= swap;
        swap = ((a >>> 16) ^ c) & SWAP_2; a ^= swap << 16; c ^= swap;
        swap = ((b >>> 16) ^ d) & SWAP_2; b ^= swap << 16; d ^= swap;
        columns[target] = a;
        columns[target + 1] = b;
        columns[target + 2] = c;
        columns[target + 3] = d;
    }

    /** The opposite of {@link #load4}. */
    private static void store4(long[] columns, int source, byte[] pixels, int position, int stride) {
        long a = columns[source];
        long b = columns[source + 1];
        long c = columns[source + 2];
        long d = columns[source + 3];
        long swap = ((a >>> 8) ^ b) & SWAP_1; a ^= swap << 8; b ^= swap;
        swap = ((c >>> 8) ^ d) & SWAP_1; c ^= swap << 8; d ^= swap;
        swap = ((a >>> 16) ^ c) & SWAP_2; a ^= swap << 16; c ^= swap;
        swap = ((b >>> 16) ^ d) & SWAP_2; b ^= swap << 16; d ^= swap;
        int lower = position + (4 * stride);
        INTS.set(pixels, position, (int) a);
        INTS.set(pixels, position + stride, (int) b);
        INTS.set(pixels, position + (2 * stride), (int) c);
        INTS.set(pixels, position + (3 * stride), (int) d);
        INTS.set(pixels, lower, (int) (a >>> 32));
        INTS.set(pixels, lower + stride, (int) (b >>> 32));
        INTS.set(pixels, lower + (2 * stride), (int) (c >>> 32));
        INTS.set(pixels, lower + (3 * stride), (int) (d >>> 32));
    }

    /** Transposes 8 rows back into 8 columns with a height of 8 pixels. */
    private static void store8(long[] columns, int source, byte[] pixels, int position, int stride) {
        long a = columns[source];
        long b = columns[source + 1];
        long c = columns[source + 2];
        long d = columns[source + 3];
        long e = columns[source + 4];
        long f = columns[source + 5];
        long g = columns[source + 6];
        long h = columns[source + 7];
        long swap = ((a >>> 8) ^ b) & SWAP_1; a ^= swap << 8; b ^= swap;
        swap = ((c >>> 8) ^ d) & SWAP_1; c ^= swap << 8; d ^= swap;
        swap = ((e >>> 8) ^ f) & SWAP_1; e ^= swap << 8; f ^= swap;
        swap = ((g >>> 8) ^ h) & SWAP_1; g ^= swap << 8; h ^= swap;
        swap = ((a >>> 16) ^ c) & SWAP_2; a ^= swap << 16; c ^= swap;
        swap = ((b >>> 16) ^ d) & SWAP_2; b ^= swap << 16; d ^= swap;
        swap = ((e >>> 16) ^ g) & SWAP_2; e ^= swap << 16; g ^= swap;
        swap = ((f >>> 16) ^ h) & SWAP_2; f ^= swap << 16; h ^= swap;
        int lower = position + (4 * stride);
        LONGS.set(pixels, position, (a & SWAP_4) | (e << 32));
        LONGS.set(pixels, position + stride, (b & SWAP_4) | (f << 32));
        LONGS.set(pixels, position + (2 * stride), (c & SWAP_4) | (g << 32));
        LONGS.set(pixels, position + (3 * stride), (d & SWAP_4) | (h << 32));
        LONGS.set(pixels, lower, (a >>> 32) | (e & ~SWAP_4));
        LONGS.set(pixels, lower + stride, (b >>> 32) | (f & ~SWAP_4));
        LONGS.set(pixels, lower + (2 * stride), (c >>> 32) | (g & ~SWAP_4));
        LONGS.set(pixels, lower + (3 * stride), (d >>> 32) | (h & ~SWAP_4));
    }

}
