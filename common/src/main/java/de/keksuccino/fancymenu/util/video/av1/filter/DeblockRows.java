package de.keksuccino.fancymenu.util.video.av1.filter;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * Loads and stores the pixels around horizontal edges for {@link DeblockKernels}. One object per thread.<br><br>
 *
 * The parameters of all methods: {@code position} is the index of the first pixel below the edge, {@code count} is the number of neighbor pieces of 8 pixels, and the limits
 * are explained in {@link DeblockKernels}.
 */
final class DeblockRows {

    private static final int P0 = DeblockKernels.P0;
    private static final int Q0 = DeblockKernels.Q0;

    private final long[] rows = new long[DeblockKernels.ROWS];

    /** Filters pieces of an edge with a filter size of 4. */
    void filter4(byte[] pixels, int position, int stride, int count, long limit, long edgeLimit, long varianceLimit) {
        for (int piece = 0; piece < count; piece++, position += 8) {
            long p1 = (long) LONGS.get(pixels, position - (2 * stride));
            long p0 = (long) LONGS.get(pixels, position - stride);
            long q0 = (long) LONGS.get(pixels, position);
            long q1 = (long) LONGS.get(pixels, position + stride);
            long lanes = DeblockKernels.measure4(p1, p0, q0, q1, limit, edgeLimit);
            if (lanes == 0L) continue;
            DeblockKernels.filterNarrow(this.rows, p1, p0, q0, q1, lanes, varianceLimit, edgeLimit);
            store(this.rows, 2, pixels, position, stride);
        }
    }

    /**
     * Filters pieces of an edge with a filter size of 8 or 16.
     *
     * @param is16 If the filter size is 16, only for luma.
     */
    void filter8(byte[] pixels, int position, int stride, int count, boolean chroma, boolean is16, long limit, long edgeLimit, long varianceLimit) {
        for (int piece = 0; piece < count; piece++, position += 8) this.filterPiece8(pixels, position, stride, chroma, is16, limit, edgeLimit, varianceLimit);
    }

    private void filterPiece8(byte[] pixels, int position, int stride, boolean chroma, boolean is16, long limit, long edgeLimit, long varianceLimit) {
        long p3 = (long) LONGS.get(pixels, position - (4 * stride));
        long p2 = (long) LONGS.get(pixels, position - (3 * stride));
        long p1 = (long) LONGS.get(pixels, position - (2 * stride));
        long p0 = (long) LONGS.get(pixels, position - stride);
        long q0 = (long) LONGS.get(pixels, position);
        long q1 = (long) LONGS.get(pixels, position + stride);
        long q2 = (long) LONGS.get(pixels, position + (2 * stride));
        long q3 = (long) LONGS.get(pixels, position + (3 * stride));
        long measured = chroma ? DeblockKernels.measure6(p2, p1, p0, q0, q1, q2, limit, edgeLimit) : DeblockKernels.measure8(p3, p2, p1, p0, q0, q1, q2, q3, limit, edgeLimit);
        if (measured == 0L) return;
        long flat = DeblockKernels.getFlat(measured);
        long narrow = (measured & DeblockKernels.LANES) ^ flat;
        long[] rows = this.rows;
        if (flat != 0L) {
            rows[P0 - 3] = p3;
            rows[P0 - 2] = p2;
            rows[P0 - 1] = p1;
            rows[P0] = p0;
            rows[Q0] = q0;
            rows[Q0 + 1] = q1;
            rows[Q0 + 2] = q2;
            rows[Q0 + 3] = q3;
        }
        if (narrow != 0L) DeblockKernels.filterNarrow(rows, p1, p0, q0, q1, narrow, varianceLimit, edgeLimit);
        int changedRows = 2;
        if (chroma) {
            if (flat != 0L) DeblockKernels.filterWide6(rows, flat, edgeLimit);
        } else if (flat != 0L) {
            changedRows = 3;
            long outerFlat = 0L;
            if (is16) {
                this.loadOuter(pixels, position, stride);
                outerFlat = flat & DeblockKernels.measureOuter(rows);
            }
            if (outerFlat != flat) DeblockKernels.filterWide8(rows, flat ^ outerFlat, edgeLimit);
            if (outerFlat != 0L) {
                DeblockKernels.filterWide14(rows, outerFlat, edgeLimit);
                changedRows = 6;
            }
        }
        store(rows, changedRows, pixels, position, stride);
    }

    /** Loads the rows that only the largest filter needs. */
    private void loadOuter(byte[] pixels, int position, int stride) {
        long[] rows = this.rows;
        for (int i = 4; i < 7; i++) {
            rows[P0 - i] = (long) LONGS.get(pixels, position - ((i + 1) * stride));
            rows[Q0 + i] = (long) LONGS.get(pixels, position + (i * stride));
        }
    }

    /** Stores the rows on both sides of the edge that a filter can change. */
    private static void store(long[] rows, int count, byte[] pixels, int position, int stride) {
        for (int i = 0; i < count; i++) {
            LONGS.set(pixels, position - ((i + 1) * stride), rows[P0 - i]);
            LONGS.set(pixels, position + (i * stride), rows[Q0 + i]);
        }
    }

}
