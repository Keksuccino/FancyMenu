package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * The recursive intra prediction of blocks with use_filter_intra (section 7.11.2.3 of the specification). It predicts blocks of 4x2 pixels, and every one of them uses the pixels of
 * the ones before it.
 */
final class RecursiveIntraPredictor {

    /** Intra_Filter_Taps[ mode ][ pixel ][ neighbor ], flat. */
    private static final byte[] TAPS = {
            -6, 10, 0, 0, 0, 12, 0, -5, 2, 10, 0, 0, 9, 0, -3, 1, 1, 10, 0, 7, 0, -3, 1, 1, 2, 10, 5, 0,
            -4, 6, 0, 0, 0, 2, 12, -3, 2, 6, 0, 0, 2, 9, -3, 2, 2, 6, 0, 2, 7, -3, 1, 2, 2, 6, 3, 5,
            -10, 16, 0, 0, 0, 10, 0, -6, 0, 16, 0, 0, 6, 0, -4, 0, 0, 16, 0, 4, 0, -2, 0, 0, 0, 16, 2, 0,
            -10, 16, 0, 0, 0, 0, 10, -6, 0, 16, 0, 0, 0, 6, -4, 0, 0, 16, 0, 0, 4, -2, 0, 0, 0, 16, 0, 2,
            -8, 8, 0, 0, 0, 16, 0, -8, 0, 8, 0, 0, 16, 0, -8, 0, 0, 8, 0, 16, 0, -8, 0, 0, 0, 8, 16, 0,
            -4, 4, 0, 0, 0, 0, 16, -4, 0, 4, 0, 0, 0, 16, -4, 0, 0, 4, 0, 0, 16, -4, 0, 0, 0, 4, 0, 16,
            -2, 8, 0, 0, 0, 10, 0, -1, 3, 8, 0, 0, 6, 0, -1, 2, 3, 8, 0, 4, 0, 0, 1, 2, 3, 8, 2, 0,
            -1, 4, 0, 0, 0, 3, 10, -1, 3, 4, 0, 0, 4, 6, -1, 2, 3, 4, 0, 4, 4, -1, 2, 2, 3, 4, 3, 3,
            -12, 14, 0, 0, 0, 14, 0, -10, 0, 14, 0, 0, 12, 0, -9, 0, 0, 14, 0, 11, 0, -8, 0, 0, 0, 14, 10, 0,
            -10, 12, 0, 0, 0, 0, 14, -9, 1, 12, 0, 0, 0, 12, -8, 0, 0, 12, 0, 1, 11, -7, 0, 0, 1, 12, 1, 9
    };

    /**
     * The same taps for four pixels at once: {@code [mode * 14 + row * 7 + neighbor]} has the taps of one neighbor for the four pixels of a row, in the order of
     * {@link IntraLanes#packSwapped(long)}. Lanes with negative taps borrow from the lane above them. That's fine, because the sums get a bias that makes all lanes positive.
     */
    private static final long[] ROW_TAPS = createRowTaps();
    /** 256 for {@link IntraLanes#clamp(long)} and 0.5 for rounding, before the shift by INTRA_FILTER_SCALE_BITS. */
    private static final long BIAS = ((256L << 4) + 8L) * IntraLanes.LANES;

    private RecursiveIntraPredictor() {
    }

    private static long[] createRowTaps() {
        long[] rowTaps = new long[5 * 14];
        for (int i = 0; i < rowTaps.length; i++) {
            int firstTap = ((i / 7) * 28) + (i % 7);
            rowTaps[i] = TAPS[firstTap] + ((long) TAPS[firstTap + 14] << 16) + ((long) TAPS[firstTap + 7] << 32) + ((long) TAPS[firstTap + 21] << 48);
        }
        return rowTaps;
    }

    /**
     * @param above The row above the block. The pixel in front of it has to be the one at the top left of the block.
     * @param left The column on the left of the block, the next pixel comes after {@code leftStep} bytes.
     */
    static void predict(byte[] target, int offset, int stride, int width, int height, int mode, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        int corner = above[aboveOffset - 1] & 255;
        for (int y = 0; y < height; y += 2) {
            int left0 = left[leftOffset] & 255;
            int left1 = left[leftOffset + leftStep] & 255;
            predictRows(target, offset, stride, width, mode * 14, above, aboveOffset, corner, left0, left1);
            corner = left1;
            leftOffset += leftStep << 1;
            above = target;
            aboveOffset = offset + stride;
            offset += stride << 1;
        }
    }

    private static void predictRows(byte[] target, int offset, int stride, int width, int taps, byte[] above, int aboveOffset, int corner, int left0, int left1) {
        long[] rowTaps = ROW_TAPS;
        for (int x = 0; x < width; x += 4) {
            int pixels = IntraLanes.getInt(above, aboveOffset + x);
            int above0 = pixels & 255;
            int above1 = (pixels >>> 8) & 255;
            int above2 = (pixels >>> 16) & 255;
            int above3 = pixels >>> 24;
            // The first row never uses the pixel on the left of the second row
            long row0 = (rowTaps[taps] * corner) + (rowTaps[taps + 1] * above0) + (rowTaps[taps + 2] * above1) + (rowTaps[taps + 3] * above2) + (rowTaps[taps + 4] * above3) + (rowTaps[taps + 5] * left0) + BIAS;
            long row1 = (rowTaps[taps + 7] * corner) + (rowTaps[taps + 8] * above0) + (rowTaps[taps + 9] * above1) + (rowTaps[taps + 10] * above2) + (rowTaps[taps + 11] * above3) + (rowTaps[taps + 12] * left0) + (rowTaps[taps + 13] * left1) + BIAS;
            row0 = IntraLanes.clamp((row0 >>> 4) & 0x0FFF0FFF0FFF0FFFL);
            row1 = IntraLanes.clamp((row1 >>> 4) & 0x0FFF0FFF0FFF0FFFL);
            IntraLanes.setInt(target, offset + x, IntraLanes.packSwapped(row0));
            IntraLanes.setInt(target, offset + stride + x, IntraLanes.packSwapped(row1));
            corner = above3;
            left0 = (int) (row0 >>> 48);
            left1 = (int) (row1 >>> 48);
        }
    }

}
