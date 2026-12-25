package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * The smooth intra prediction modes (section 7.11.2.6 of the specification): SMOOTH_PRED, SMOOTH_V_PRED and SMOOTH_H_PRED.<br>
 * {@code above} is the row above the block, {@code left} the column on its left, where the next pixel comes after {@code leftStep} bytes.<br><br>
 *
 * All methods interpolate between two pixels A and B with a weight, {@code A * weight + B * (256 - weight)}. That's calculated as {@code (A - B) * weight + B * 256}, so four lanes need one
 * multiplication. The result needs all 16 bits of a lane, but never more.
 */
final class SmoothIntraPredictor {

    /** Sm_Weights_Tx_4x4 to Sm_Weights_Tx_64x64, one after the other. The weights of a size start at the index {@code size - 4}. */
    private static final short[] WEIGHTS = {
            255, 149, 85, 64,
            255, 197, 146, 105, 73, 50, 37, 32,
            255, 225, 196, 170, 145, 123, 102, 84, 68, 54, 43, 33, 26, 20, 17, 16,
            255, 240, 225, 210, 196, 182, 169, 157, 145, 133, 122, 111, 101, 92, 83, 74, 66, 59, 52, 45, 39, 34, 29, 25, 21, 17, 14, 12, 10, 9, 8, 8,
            255, 248, 240, 233, 225, 218, 210, 203, 196, 189, 182, 176, 169, 163, 156, 150, 144, 138, 133, 127, 121, 116, 111, 106, 101, 96, 91, 86, 82, 77, 73, 69,
            65, 61, 57, 54, 50, 47, 44, 41, 38, 35, 32, 29, 27, 25, 22, 20, 18, 16, 15, 13, 12, 10, 9, 8, 7, 6, 6, 5, 5, 4, 4, 4
    };

    /** The weights of a row with four pixels, in the order of {@link IntraLanes#spreadSwapped(int)}. */
    private static final long ROW_WEIGHTS_4 = 255L | (85L << 16) | (149L << 32) | (64L << 48);
    /** The weights of rows with 8 to 64 pixels: two longs per eight pixels, first the even pixels, then the odd ones. The weights of a size start at the index {@code (size - 8) / 4}. */
    private static final long[] ROW_WEIGHTS = createRowWeights();

    private static final long ROUNDING = 128L * IntraLanes.LANES;

    private SmoothIntraPredictor() {
    }

    private static long[] createRowWeights() {
        long[] weights = new long[30];
        for (int size = 8; size <= 64; size *= 2) {
            for (int x = 0; x < size; x++) {
                int index = ((size - 8) >> 2) + ((x >> 3) << 1) + (x & 1);
                weights[index] |= (long) WEIGHTS[size - 4 + x] << (((x >> 1) & 3) << 4);
            }
        }
        return weights;
    }

    /**
     * SMOOTH_PRED: the average of the vertical and the horizontal interpolation. The specification adds both of them, rounds and shifts by 9. The sum doesn't fit into a lane, so
     * this halves it first. That gives the same result, because rounding down twice is the same as rounding down once.
     */
    static void smooth(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        int bottomLeft = left[leftOffset + ((height - 1) * leftStep)] & 255;
        int topRight = above[aboveOffset + width - 1] & 255;
        long bottomLanes = bottomLeft * IntraLanes.LANES;
        long bottomSum = bottomLanes << 8;
        long rightSum = (topRight << 8) * IntraLanes.LANES;
        short[] weights = WEIGHTS;
        int firstWeight = height - 4;
        if (width == 4) {
            long difference = IntraLanes.spreadSwapped(IntraLanes.getInt(above, aboveOffset)) - bottomLanes;
            for (int y = 0; y < height; y++, offset += stride, leftOffset += leftStep) {
                long vertical = (difference * weights[firstWeight + y]) + bottomSum;
                long horizontal = (ROW_WEIGHTS_4 * ((left[leftOffset] & 255) - topRight)) + rightSum;
                IntraLanes.setInt(target, offset, IntraLanes.packSwapped(((average(vertical, horizontal) + ROUNDING) >>> 8) & IntraLanes.EVEN));
            }
            return;
        }
        for (int x = 0; x < width; x += 8) {
            long pixels = IntraLanes.getLong(above, aboveOffset + x);
            long evenDifference = (pixels & IntraLanes.EVEN) - bottomLanes;
            long oddDifference = ((pixels >>> 8) & IntraLanes.EVEN) - bottomLanes;
            int rowWeight = ((width - 8) >> 2) + (x >> 2);
            long evenWeights = ROW_WEIGHTS[rowWeight];
            long oddWeights = ROW_WEIGHTS[rowWeight + 1];
            for (int y = 0, position = offset + x, leftPosition = leftOffset; y < height; y++, position += stride, leftPosition += leftStep) {
                long weight = weights[firstWeight + y];
                long pixelDifference = (left[leftPosition] & 255) - topRight;
                long even = average((evenDifference * weight) + bottomSum, (evenWeights * pixelDifference) + rightSum) + ROUNDING;
                long odd = average((oddDifference * weight) + bottomSum, (oddWeights * pixelDifference) + rightSum) + ROUNDING;
                IntraLanes.setLong(target, position, ((even >>> 8) & IntraLanes.EVEN) | (odd & IntraLanes.ODD));
            }
        }
    }

    /**
     * Half of the sum of two lanes, rounded down, without needing a 17th bit for the sum.
     */
    private static long average(long a, long b) {
        return (a & b) + (((a ^ b) >>> 1) & 0x7FFF7FFF7FFF7FFFL);
    }

    /**
     * SMOOTH_V_PRED: interpolates between the row above and the pixel at the bottom left.
     */
    static void smoothVertical(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        long bottomLanes = (left[leftOffset + ((height - 1) * leftStep)] & 255) * IntraLanes.LANES;
        long bottomSum = (bottomLanes << 8) + ROUNDING;
        short[] weights = WEIGHTS;
        int firstWeight = height - 4;
        if (width == 4) {
            long difference = IntraLanes.spreadSwapped(IntraLanes.getInt(above, aboveOffset)) - bottomLanes;
            for (int y = 0; y < height; y++, offset += stride) {
                IntraLanes.setInt(target, offset, IntraLanes.packSwapped((((difference * weights[firstWeight + y]) + bottomSum) >>> 8) & IntraLanes.EVEN));
            }
            return;
        }
        for (int x = 0; x < width; x += 8) {
            long pixels = IntraLanes.getLong(above, aboveOffset + x);
            long evenDifference = (pixels & IntraLanes.EVEN) - bottomLanes;
            long oddDifference = ((pixels >>> 8) & IntraLanes.EVEN) - bottomLanes;
            for (int y = 0, position = offset + x; y < height; y++, position += stride) {
                long weight = weights[firstWeight + y];
                long even = (evenDifference * weight) + bottomSum;
                long odd = (oddDifference * weight) + bottomSum;
                IntraLanes.setLong(target, position, ((even >>> 8) & IntraLanes.EVEN) | (odd & IntraLanes.ODD));
            }
        }
    }

    /**
     * SMOOTH_H_PRED: interpolates between the column on the left and the pixel at the top right.
     */
    static void smoothHorizontal(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        int topRight = above[aboveOffset + width - 1] & 255;
        long rightSum = ((topRight << 8) + 128) * IntraLanes.LANES;
        if (width == 4) {
            for (int y = 0; y < height; y++, offset += stride, leftOffset += leftStep) {
                long sums = (ROW_WEIGHTS_4 * ((left[leftOffset] & 255) - topRight)) + rightSum;
                IntraLanes.setInt(target, offset, IntraLanes.packSwapped((sums >>> 8) & IntraLanes.EVEN));
            }
            return;
        }
        for (int x = 0; x < width; x += 8) {
            int rowWeight = ((width - 8) >> 2) + (x >> 2);
            long evenWeights = ROW_WEIGHTS[rowWeight];
            long oddWeights = ROW_WEIGHTS[rowWeight + 1];
            for (int y = 0, position = offset + x, leftPosition = leftOffset; y < height; y++, position += stride, leftPosition += leftStep) {
                long pixelDifference = (left[leftPosition] & 255) - topRight;
                long even = (evenWeights * pixelDifference) + rightSum;
                long odd = (oddWeights * pixelDifference) + rightSum;
                IntraLanes.setLong(target, position, ((even >>> 8) & IntraLanes.EVEN) | (odd & IntraLanes.ODD));
            }
        }
    }

}
