package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * The end of the filters in {@link SubpelRowFilter}, {@link SubpelColumnFilter} and {@link SubpelLaneFilter}: rounds the sums of 8 pixels and writes them. See {@link PixelLanes} for the
 * formats. The methods get inlined into the loops of the filters, and the JIT compiler makes a separate loop for every kind of output.
 */
final class PredictionWriter {

    private static final long PREDICTION_BITS = PixelLanes.PREDICTION_BITS;

    private PredictionWriter() {
    }

    /**
     * Writes the sums of the only filter of a block, either as pixels (if {@code target} isn't NULL) or as predictions. The rounding and the bias of 32768 are already part of the sums.
     */
    static void writeSums(long even, long odd, byte[] target, int offset, long[] lanes, int lane) {
        if (target == null) {
            lanes[lane] = (even >>> 2) & PREDICTION_BITS;
            lanes[lane + 1] = (odd >>> 2) & PREDICTION_BITS;
        } else {
            PixelLanes.store(target, offset, even, odd, 6);
        }
    }

    /**
     * Writes predictions, either as pixels (only {@code target}), as predictions (only {@code lanes}), or as the pixels of the average with the predictions in {@code lanes} (both). The
     * rounding for pixels is already part of the predictions.
     */
    static void write(long even, long odd, byte[] target, int offset, long[] lanes, int lane) {
        if (target == null) {
            lanes[lane] = even;
            lanes[lane + 1] = odd;
        } else if (lanes == null) {
            PixelLanes.store(target, offset, even, odd, 4);
        } else {
            PixelLanes.store(target, offset, even + lanes[lane], odd + lanes[lane + 1], 5);
        }
    }

}
