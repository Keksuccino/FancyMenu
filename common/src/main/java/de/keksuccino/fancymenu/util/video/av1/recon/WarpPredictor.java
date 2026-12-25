package de.keksuccino.fancymenu.util.video.av1.recon;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * The block warp process (section 7.11.3.5 of the specification): predicts areas of 8x8 pixels with an affine motion model. Every pixel has its own filters. One object per
 * thread, because it has scratch memory.
 */
final class WarpPredictor {

    /** 4 to round, and 16384 as bias for the highest lane. 12288 as bias for the lane below it. */
    private static final long ROW_BIAS = (16388L << 48) + (12288L << 32);
    /**
     * The rows have a bias of 2048 that the filters multiply with 128. This turns it into one of 2^20, which is the bias of results and also the one of predictions. The lane below
     * it gets a bias of 2^19.
     */
    private static final long COLUMN_BIAS = ((long) ((1 << 20) - (2048 * 128)) << 42) + (1L << 40);
    private static final long RESULT_BIAS = COLUMN_BIAS + (1024L << 42);
    private static final long PREDICTION_BIAS = COLUMN_BIAS + (64L << 42);
    /** Rounds a position to one of the 64 filters per pixel. The first 64 filters are for positions before the pixel. */
    private static final int FRACTION_BIAS = 512 + (64 << 10);

    /** The highest of three lanes with 21 bits. The bit below them isn't used. */
    private static final long HIGHEST_LANE = -1L << 42;

    /**
     * The output of the horizontal filter: 8 values per row, one for every column. Each value holds its own row in the highest of three lanes with 21 bits, and the two rows
     * above it in the lower ones. That's what the vertical filter needs. There is one more row in front of the first one that always stays 0.
     */
    private final long[] rows = new long[(1 + 15) * 8];

    /**
     * Predicts a block, either as finished pixels (if {@code target} isn't NULL) or as predictions for {@link CompoundBlender}.
     *
     * @param subsampling 0 for luma, 1 for chroma.
     * @param plane The pixels of the reference frame.
     * @param origin Index of the first pixel of the plane.
     * @param x Position of the block in the current frame.
     * @param width A multiple of 8.
     */
    void predict(WarpModel model, int subsampling, ReferenceWindow window, byte[] plane, int origin, int planeStride, int lastX, int lastY, int x, int y, int width, int height, byte[] target, int offset, int targetStride, long[] lanes) {
        int[] params = model.params;
        for (int row = 0; row < height; row += 8) {
            int count = Math.min(8, height - row);
            long centerY = (long) (y + row + 4) << subsampling;
            for (int column = 0; column < width; column += 8) {
                long centerX = (long) (x + column + 4) << subsampling;
                long positionX = ((params[2] * centerX) + (params[3] * centerY) + params[0]) >> subsampling;
                long positionY = ((params[4] * centerX) + (params[5] * centerY) + params[1]) >> subsampling;
                window.select(plane, origin, planeStride, lastX, lastY, (int) (positionX >> 16) - 7, (int) (positionY >> 16) - 7, 15, count + 7);
                filterRows(window.pixels, window.offset, window.stride, count + 7, (int) (positionX & 0xFFFF) - (4 * model.alpha) - (7 * model.beta), model.alpha, model.beta, this.rows);
                int fraction = (int) (positionY & 0xFFFF) - (4 * model.gamma) - (4 * model.delta);
                if (target != null) {
                    filterColumns(this.rows, count, fraction, model.gamma, model.delta, target, offset + (row * targetStride) + column, targetStride);
                } else {
                    filterColumns(this.rows, count, fraction, model.gamma, model.delta, lanes, ((column >> 2) * height) + (2 * row));
                }
            }
        }
    }

    /**
     * @param fraction Position of the first pixel between two pixels, in units of 1/65536 pixels.
     * @param stepX Gets added to the position for every column.
     * @param stepY Gets added to the position for every row.
     */
    private static void filterRows(byte[] source, int position, int stride, int height, int fraction, int stepX, int stepY, long[] rows) {
        fraction += FRACTION_BIAS;
        for (int row = 8; row < ((1 + height) * 8); row += 8) {
            rows[row] = filterRow(source, position, fraction) | (rows[row - 8] >>> 21);
            rows[row + 1] = filterRow(source, position + 1, fraction + stepX) | (rows[row - 7] >>> 21);
            rows[row + 2] = filterRow(source, position + 2, fraction + (2 * stepX)) | (rows[row - 6] >>> 21);
            rows[row + 3] = filterRow(source, position + 3, fraction + (3 * stepX)) | (rows[row - 5] >>> 21);
            rows[row + 4] = filterRow(source, position + 4, fraction + (4 * stepX)) | (rows[row - 4] >>> 21);
            rows[row + 5] = filterRow(source, position + 5, fraction + (5 * stepX)) | (rows[row - 3] >>> 21);
            rows[row + 6] = filterRow(source, position + 6, fraction + (6 * stepX)) | (rows[row - 2] >>> 21);
            rows[row + 7] = filterRow(source, position + 7, fraction + (7 * stepX)) | (rows[row - 1] >>> 21);
            fraction += stepY;
            position += stride;
        }
    }

    /**
     * Round2(sum, 3) + 2048 of the horizontal filter for one pixel, in the highest lane.
     */
    private static long filterRow(byte[] source, int position, int fraction) {
        int filter = (fraction >> 9) & 510;
        long pixels = (long) LONGS.get(source, position);
        long sum = ((pixels & PixelLanes.BYTES) * PackedFilters.WARP_ROWS[filter]) + (((pixels >>> 8) & PixelLanes.BYTES) * PackedFilters.WARP_ROWS[filter + 1]) + ROW_BIAS;
        return (sum >>> 9) & HIGHEST_LANE;
    }

    /**
     * The sum of the vertical filter for one pixel in the highest 21 bits. It's never larger than 2096156 (with the bias), so it just fits. The highest bit of the products has to be
     * dropped, because it already belongs to the next lane.
     *
     * @param index Index of the first of the 8 rows.
     */
    private static long filterColumn(long[] rows, int index, int fraction, long bias) {
        int filter = (fraction >> 8) & 1020;
        long[] filters = PackedFilters.WARP_COLUMNS;
        return ((rows[index + 16] * filters[filter]) + (rows[index + 40] * filters[filter + 1]) + (rows[index + 56] * filters[filter + 2]) + bias) << 1;
    }

    /**
     * Applies the vertical filters to every second pixel of a row.
     *
     * @param step Gets added to the position for every pixel, so it's twice the one of a column.
     * @param shift Everything below this bit of the sums gets dropped.
     */
    private static long filterColumns(long[] rows, int index, int fraction, int step, long bias, int shift) {
        long lane0 = filterColumn(rows, index, fraction, bias) >>> shift;
        long lane1 = filterColumn(rows, index + 2, fraction + step, bias) >>> shift;
        long lane2 = filterColumn(rows, index + 4, fraction + (2 * step), bias) >>> shift;
        long lane3 = filterColumn(rows, index + 6, fraction + (3 * step), bias) >>> shift;
        return lane0 | (lane1 << 16) | (lane2 << 32) | (lane3 << 48);
    }

    private static void filterColumns(long[] rows, int height, int fraction, int stepX, int stepY, byte[] target, int offset, int targetStride) {
        fraction += FRACTION_BIAS;
        for (int row = 8; row < ((1 + height) * 8); row += 8) {
            long even = filterColumns(rows, row, fraction, 2 * stepX, RESULT_BIAS, 54);
            long odd = filterColumns(rows, row + 1, fraction + stepX, 2 * stepX, RESULT_BIAS, 54);
            PixelLanes.store(target, offset, even, odd, 0);
            offset += targetStride;
            fraction += stepY;
        }
    }

    private static void filterColumns(long[] rows, int height, int fraction, int stepX, int stepY, long[] lanes, int lane) {
        fraction += FRACTION_BIAS;
        for (int row = 8; row < ((1 + height) * 8); row += 8) {
            lanes[lane] = filterColumns(rows, row, fraction, 2 * stepX, PREDICTION_BIAS, 50);
            lanes[lane + 1] = filterColumns(rows, row + 1, fraction + stepX, 2 * stepX, PREDICTION_BIAS, 50);
            lane += 2;
            fraction += stepY;
        }
    }

}
