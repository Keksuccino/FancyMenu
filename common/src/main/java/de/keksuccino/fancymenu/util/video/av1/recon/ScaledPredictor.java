package de.keksuccino.fancymenu.util.video.av1.recon;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * Predicts blocks from reference frames with another size than the current frame (section 7.11.3.4 of the specification). Every column and every row has its own filter. One
 * object per thread, because it has scratch memory.
 */
final class ScaledPredictor {

    private static final long BYTES = PixelLanes.BYTES;
    private static final long HALVES = PixelLanes.HALVES;
    /** 2 to round, and 32768 as bias for the highest lane. 8192 as bias for the lane below it. */
    private static final long ROW_BIAS = (32770L << 48) + (8192L << 32);
    // Half of the divisors
    private static final long RESULT_ROUNDING = 0x0000020000000200L;
    private static final long PREDICTION_ROUNDING = 0x0000002000000020L;

    /** The output of the horizontal filter for one strip. References can have up to twice the size of the current frame. */
    private final long[] rows = new long[2 * ((2 * 128) + 8)];
    // Where the filter of every column of the strip starts to read, and its coefficients
    private final int[] columns = new int[8];
    private final long[] evenFilters = new long[8];
    private final long[] oddFilters = new long[8];

    /**
     * Predicts a block, either as finished pixels (if {@code target} isn't NULL) or as predictions for {@link CompoundBlender}.
     *
     * @param window Has all pixels that the filters read, so it starts 3 columns and 3 rows before the position of the first pixel.
     * @param filterX Horizontal filter, see {@link SubpelFilters#select(int, int)}.
     * @param fractionX Position of the first pixel between two pixels of the reference, in units of 1/1024 pixels.
     * @param stepX Distance between two columns in the reference, in units of 1/1024 pixels.
     * @param width Gets rounded up to a multiple of 8.
     */
    void predict(ReferenceWindow window, int filterX, int fractionX, int stepX, int filterY, int fractionY, int stepY, int width, int height, byte[] target, int offset, int targetStride, long[] lanes) {
        int count = ((fractionY + (stepY * (height - 1))) >> 10) + 8;
        for (int column = 0; column < width; column += 8) {
            for (int x = 0; x < 8; x++) {
                int position = fractionX + (stepX * (column + x));
                int filter = SubpelFilters.index(filterX, (position >> 6) & 15) >> 2;
                this.columns[x] = position >> 10;
                this.evenFilters[x] = PackedFilters.SUBPEL_ROWS[filter];
                this.oddFilters[x] = PackedFilters.SUBPEL_ROWS[filter + 1];
            }
            this.filterRows(window.pixels, window.offset, window.stride, count);
            this.filterColumns(filterY, fractionY, stepY, height, target, offset + column, targetStride, lanes, (column >> 2) * height);
        }
    }

    private void filterRows(byte[] source, int position, int stride, int height) {
        int[] columns = this.columns;
        long[] evenFilters = this.evenFilters;
        long[] oddFilters = this.oddFilters;
        long[] rows = this.rows;
        for (int y = 0; y < height; y++) {
            long even = 0L;
            long odd = 0L;
            for (int x = 0; x < 8; x++) {
                long pixels = (long) LONGS.get(source, position + columns[x]);
                long value = (((pixels & BYTES) * evenFilters[x]) + (((pixels >>> 8) & BYTES) * oddFilters[x]) + ROW_BIAS) >>> 50;
                if ((x & 1) == 0) {
                    even |= value << (x * 8);
                } else {
                    odd |= value << ((x - 1) * 8);
                }
            }
            rows[2 * y] = even;
            rows[(2 * y) + 1] = odd;
            position += stride;
        }
    }

    private void filterColumns(int filterY, int fractionY, int stepY, int height, byte[] target, int offset, int targetStride, long[] lanes, int lane) {
        long[] rows = this.rows;
        for (int y = 0; y < height; y++) {
            int position = fractionY + (stepY * y);
            int row = (position >> 10) * 2;
            int filter = SubpelFilters.index(filterY, (position >> 6) & 15);
            long even = filterColumn(rows, row, filter, target != null);
            long odd = filterColumn(rows, row + 1, filter, target != null);
            if (target != null) {
                PixelLanes.store(target, offset, even, odd, 0);
            } else {
                lanes[lane] = even;
                lanes[lane + 1] = odd;
                lane += 2;
            }
            offset += targetStride;
        }
    }

    /**
     * Applies a vertical filter to one long of each of 8 rows. The sums need 21 bits, so every long gets split into the lanes 0 and 2 and the lanes 1 and 3 with 32 bits each.
     *
     * @param results If the output has the format of results, otherwise it has the one of predictions.
     */
    private static long filterColumn(long[] rows, int row, int filter, boolean results) {
        long sum0 = 0L;
        long sum1 = 0L;
        for (int i = 0; i < 8; i++) {
            long x = rows[row + (2 * i)];
            int weight = SubpelFilters.COEFFICIENTS[filter + i];
            sum0 += (x & HALVES) * weight;
            sum1 += ((x >>> 16) & HALVES) * weight;
        }
        // The bias of the rows times 64 divided by the divisor is the bias of the output, for both formats
        if (results) return (((sum0 + RESULT_ROUNDING) >>> 10) & 0x000007FF000007FFL) | (((sum1 + RESULT_ROUNDING) << 6) & 0x07FF000007FF0000L);
        return (((sum0 + PREDICTION_ROUNDING) >>> 6) & 0x00007FFF00007FFFL) | (((sum1 + PREDICTION_ROUNDING) << 10) & 0x7FFF00007FFF0000L);
    }

}
