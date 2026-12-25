package de.keksuccino.fancymenu.util.video.av1.recon;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * Predicts blocks from reference frames that have the same size as the current frame (section 7.11.3.4 of the specification). It picks the cheapest filters that give the exact
 * result. One object per thread, because it has scratch memory.
 */
final class SubpelPredictor {

    // All filters, with their kind (see SubpelFilters) as index. They get called through interfaces on purpose: there are so many targets that the JIT compiler can't inline the filters.
    // With direct calls, it puts several filters into one huge method and runs out of registers in their loops. Java 17 needs 15% more time for inter prediction then.
    private static final PixelFilter[] ROW_FILTERS = {null, SubpelRowFilter::taps4, SubpelRowFilter::taps5, SubpelRowFilter::taps5, SubpelRowFilter::taps6, SubpelRowFilter::symmetric6, SubpelRowFilter::taps8};
    private static final PixelFilter[] COLUMN_FILTERS = {null, SubpelColumnFilter::taps4, SubpelColumnFilter::taps5, SubpelColumnFilter::taps5, SubpelColumnFilter::taps6, SubpelColumnFilter::symmetric6, SubpelColumnFilter::taps8};
    private static final Splitter[] SPLITTERS = {null, SubpelRowSplitter::taps4, SubpelRowSplitter::taps5, SubpelRowSplitter::taps5, SubpelRowSplitter::taps6, SubpelRowSplitter::symmetric6, SubpelRowSplitter::taps8};
    private static final LaneFilter[] LANE_FILTERS = {null, SubpelLaneFilter::taps4, SubpelLaneFilter::taps5, SubpelLaneFilter::taps5, SubpelLaneFilter::taps6, SubpelLaneFilter::symmetric6, SubpelLaneFilter::taps8};

    /** The largest height of a block, and the additional rows that a filter with 8 coefficients reads. */
    private static final int MAX_ROWS = 128 + 7;

    // The output of SubpelRowSplitter for two strips next to each other
    private final long[] rows = new long[SubpelSums.ROW * MAX_ROWS];
    private final long[] secondRows = new long[SubpelSums.ROW * MAX_ROWS];
    /** The second prediction of one strip, if it gets averaged with the first one. */
    private final long[] strip = new long[2 * 128];

    /**
     * Predicts a block as finished pixels (only {@code target}), as predictions for {@link CompoundBlender} (only {@code lanes}), or as the pixels of the average with the predictions
     * in {@code lanes} (both).
     *
     * @param source The pixels of the reference frame. All pixels that the filters read have to be there: 3 before and 4 after the block in every direction with a fraction.
     * @param position Index of the whole-pixel position of the first pixel in {@code source}.
     * @param filterX Horizontal filter, see {@link SubpelFilters#select(int, int)}.
     * @param fractionX Position between two pixels, in units of 1/16 pixels.
     * @param width Gets rounded up to a multiple of 8.
     * @param lanes The strips from the left to the right, each with 2 longs per row.
     */
    void predict(byte[] source, int position, int stride, int filterX, int fractionX, int filterY, int fractionY, int width, int height, byte[] target, int offset, int targetStride, long[] lanes) {
        int x = SubpelFilters.index(filterX, fractionX);
        int y = SubpelFilters.index(filterY, fractionY);
        int kindX = SubpelFilters.kind(x);
        int kindY = SubpelFilters.kind(y);
        if ((kindX != SubpelFilters.NONE) && (kindY != SubpelFilters.NONE)) {
            this.filterBoth(source, position, stride, x, kindX, y, kindY, width, height, target, offset, targetStride, lanes);
            return;
        }
        PixelFilter filter = (kindX != SubpelFilters.NONE) ? ROW_FILTERS[kindX] : COLUMN_FILTERS[kindY];
        int index = (kindX != SubpelFilters.NONE) ? x : y;
        for (int column = 0; column < width; column += 8) {
            int lane = (column >> 2) * height;
            if (filter == null) {
                if (target == null) {
                    copyPredictions(source, position + column, stride, height, lanes, lane);
                } else if (lanes == null) {
                    copyPixels(source, position + column, stride, height, target, offset + column, targetStride);
                } else {
                    CompoundBlender.averageStrip(lanes, lane, source, position + column, stride, target, offset + column, targetStride, height);
                }
            } else if ((target != null) && (lanes != null)) {
                filter.filter(source, position + column, stride, height, index, null, 0, 0, this.strip, 0);
                CompoundBlender.averageStrip(lanes, lane, this.strip, 0, target, offset + column, targetStride, height);
            } else {
                filter.filter(source, position + column, stride, height, index, target, offset + column, targetStride, lanes, lane);
            }
        }
    }

    /**
     * Filters a block in both directions, two strips at once if possible.
     */
    private void filterBoth(byte[] source, int position, int stride, int x, int kindX, int y, int kindY, int width, int height, byte[] target, int offset, int targetStride, long[] lanes) {
        Splitter splitter = SPLITTERS[kindX];
        LaneFilter laneFilter = LANE_FILTERS[kindY];
        long[] rows = this.rows;
        position -= SubpelFilters.lead(kindY) * stride;
        int count = height + SubpelFilters.extra(kindY);
        for (int column = 0; column < width; column += 16) {
            boolean wide = (column + 8) < width;
            splitter.split(source, position + column, stride, count, x, rows, wide ? this.secondRows : null);
            laneFilter.filter(rows, height, y, target, offset + column, targetStride, lanes, (column >> 2) * height);
            if (wide) laneFilter.filter(this.secondRows, height, y, target, offset + column + 8, targetStride, lanes, ((column + 8) >> 2) * height);
        }
    }

    private static void copyPixels(byte[] source, int position, int stride, int height, byte[] target, int offset, int targetStride) {
        for (int y = 0; y < height; y++) {
            LONGS.set(target, offset, (long) LONGS.get(source, position));
            position += stride;
            offset += targetStride;
        }
    }

    /**
     * Turns whole pixels into predictions.
     */
    private static void copyPredictions(byte[] source, int position, int stride, int height, long[] lanes, int lane) {
        for (int y = 0; y < height; y++) {
            long pixels = (long) LONGS.get(source, position);
            lanes[lane + (2 * y)] = ((pixels & PixelLanes.BYTES) << 4) + PixelLanes.PREDICTION_BIAS;
            lanes[lane + (2 * y) + 1] = ((pixels >>> 4) & (PixelLanes.BYTES << 4)) + PixelLanes.PREDICTION_BIAS;
            position += stride;
        }
    }

    private interface PixelFilter {

        void filter(byte[] source, int position, int stride, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane);

    }

    private interface Splitter {

        void split(byte[] source, int position, int stride, int height, int filter, long[] rows, long[] second);

    }

    private interface LaneFilter {

        void filter(long[] rows, int height, int filter, byte[] target, int offset, int targetStride, long[] lanes, int lane);

    }

}
