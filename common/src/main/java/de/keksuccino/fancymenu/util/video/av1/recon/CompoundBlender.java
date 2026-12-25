package de.keksuccino.fancymenu.util.video.av1.recon;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * Turns two predictions of a block into its pixels (the end of section 7.11.3.1 and the sections 7.11.3.12 and 7.11.3.14 of the specification). See {@link PixelLanes} for the
 * formats. The predictions of a block are the ones of all its strips from the left to the right, each with two longs per row.<br><br>
 *
 * With the bias of the predictions, the final shift always gives results with the right bias.
 */
final class CompoundBlender {

    private static final long HALVES = PixelLanes.HALVES;
    private static final long RESULT_BITS = PixelLanes.RESULT_BITS;
    private static final long SIGNS = 0x8000800080008000L;
    private static final long ONES = 0x0001000100010001L;
    private static final long AVERAGE_ROUNDING = ONES << 4;

    private CompoundBlender() {
    }

    /**
     * COMPOUND_AVERAGE.
     */
    static void average(long[] first, long[] second, byte[] target, int offset, int stride, int width, int height) {
        for (int x = 0; x < width; x += 8) {
            int lane = (x >> 2) * height;
            averageStrip(first, lane, second, lane, target, offset + x, stride, height);
        }
    }

    /**
     * COMPOUND_AVERAGE for one strip.
     *
     * @param firstLane Index of the first long of the strip in {@code first}.
     */
    static void averageStrip(long[] first, int firstLane, long[] second, int secondLane, byte[] target, int offset, int stride, int height) {
        for (int y = 0; y < height; y++) {
            long even = first[firstLane + (2 * y)] + second[secondLane + (2 * y)] + AVERAGE_ROUNDING;
            long odd = first[firstLane + (2 * y) + 1] + second[secondLane + (2 * y) + 1] + AVERAGE_ROUNDING;
            PixelLanes.store(target, offset, even, odd, 5);
            offset += stride;
        }
    }

    /**
     * COMPOUND_AVERAGE for one strip with whole pixels as the second prediction.
     */
    static void averageStrip(long[] first, int lane, byte[] second, int secondPosition, int secondStride, byte[] target, int offset, int stride, int height) {
        for (int y = 0; y < height; y++) {
            long pixels = (long) LONGS.get(second, secondPosition);
            long even = first[lane + (2 * y)] + ((pixels & PixelLanes.BYTES) << 4) + PixelLanes.PREDICTION_BIAS + AVERAGE_ROUNDING;
            long odd = first[lane + (2 * y) + 1] + ((pixels >>> 4) & (PixelLanes.BYTES << 4)) + PixelLanes.PREDICTION_BIAS + AVERAGE_ROUNDING;
            PixelLanes.store(target, offset, even, odd, 5);
            secondPosition += secondStride;
            offset += stride;
        }
    }

    /**
     * COMPOUND_AVERAGE for whole pixels. Without filters it's (a + b + 1) >> 1.
     */
    static void averagePixels(byte[] first, int firstPosition, int firstStride, byte[] second, int secondPosition, int secondStride, byte[] target, int offset, int stride, int width, int height) {
        for (int x = 0; x < width; x += 8) {
            int a = firstPosition + x;
            int b = secondPosition + x;
            int position = offset + x;
            for (int y = 0; y < height; y++) {
                long pixels = averagePixels((long) LONGS.get(first, a), (long) LONGS.get(second, b));
                LONGS.set(target, position, pixels);
                a += firstStride;
                b += secondStride;
                position += stride;
            }
        }
    }

    private static long averagePixels(long a, long b) {
        // a + b is 2 * (a | b) - (a ^ b), so no bit of a byte gets into the next one
        return (a | b) - (((a ^ b) >>> 1) & 0x7F7F7F7F7F7F7F7FL);
    }

    /**
     * COMPOUND_DISTANCE.
     *
     * @param weight Weight of the first prediction (FwdWeight). Both weights together are 16.
     */
    static void weighted(long[] first, long[] second, int weight, byte[] target, int offset, int stride, int width, int height) {
        int lane = 0;
        for (int x = 0; x < width; x += 8) {
            int position = offset + x;
            for (int y = 0; y < height; y++) {
                PixelLanes.store(target, position, weighted(first[lane], second[lane], weight), weighted(first[lane + 1], second[lane + 1], weight), 0);
                position += stride;
                lane += 2;
            }
        }
    }

    private static long weighted(long a, long b, int weight) {
        // a * weight + b * (16 - weight), in lanes with 32 bits because it needs 19 of them
        long a0 = a & HALVES, a1 = (a >>> 16) & HALVES, b0 = b & HALVES, b1 = (b >>> 16) & HALVES;
        long sum0 = ((a0 - b0) * weight) + (b0 << 4) + 0x0000008000000080L;
        long sum1 = ((a1 - b1) * weight) + (b1 << 4) + 0x0000008000000080L;
        return ((sum0 >>> 8) & 0x000007FF000007FFL) | ((sum1 << 8) & 0x07FF000007FF0000L);
    }

    /**
     * COMPOUND_WEDGE and COMPOUND_DIFFWTD.
     *
     * @param mask The weights of the first prediction.
     */
    static void masked(long[] first, long[] second, byte[] mask, int maskStride, byte[] target, int offset, int stride, int width, int height) {
        int lane = 0;
        for (int x = 0; x < width; x += 8) {
            int position = offset + x;
            int maskPosition = x;
            for (int y = 0; y < height; y++) {
                long weights = (long) LONGS.get(mask, maskPosition);
                long even = masked(first[lane], second[lane], weights & PixelLanes.BYTES);
                long odd = masked(first[lane + 1], second[lane + 1], (weights >>> 8) & PixelLanes.BYTES);
                PixelLanes.store(target, position, even, odd, 0);
                position += stride;
                maskPosition += maskStride;
                lane += 2;
            }
        }
    }

    /**
     * (a * weight + b * (64 - weight) + 512) >> 10 with a different weight in every lane.
     */
    private static long masked(long a, long b, long weights) {
        // That's (b * 64 + (a - b) * weight + 512) >> 10. The difference gets a bias of 2^14 and is split into its upper bits and its lower 7 bits, so the products fit into 16 bits.
        long difference = a - b + (ONES << 14);
        long upper = PixelLanes.multiply((difference >>> 7) & PixelLanes.BYTES, weights);
        long lower = PixelLanes.multiply(difference & 0x007F007F007F007FL, weights);
        // Everything divided by 64: only the lower part has bits that get lost, and the bias of the difference is 256 * weight now
        long sum = (upper << 1) + b - (weights << 8) + (((lower + (ONES << 9)) >>> 6) & PixelLanes.BYTES);
        return (sum >>> 4) & RESULT_BITS;
    }

    /**
     * The difference weight mask process (section 7.11.3.12 of the specification).
     *
     * @param inverse mask_type.
     * @param width A multiple of 8.
     */
    static void createDifferenceMask(long[] first, long[] second, boolean inverse, byte[] mask, int maskStride, int width, int height) {
        int lane = 0;
        for (int x = 0; x < width; x += 8) {
            int position = x;
            for (int y = 0; y < height; y++) {
                long weights = differenceWeights(first[lane], second[lane]) | (differenceWeights(first[lane + 1], second[lane + 1]) << 8);
                LONGS.set(mask, position, inverse ? (0x4040404040404040L - weights) : weights);
                position += maskStride;
                lane += 2;
            }
        }
    }

    /**
     * Min(64, 38 + Round2(Abs(a - b), 4) / 16).
     */
    private static long differenceWeights(long a, long b) {
        long difference = (a | SIGNS) - b;
        // Lanes without the highest bit are negative, invert them and add 1
        long negative = (~difference & SIGNS) >>> 15;
        long absolute = ((difference & ~SIGNS) ^ ((negative << 15) - negative)) + negative;
        long weights = (((absolute + (ONES << 3)) >>> 8) & PixelLanes.BYTES) + (ONES * 38L);
        // The largest possible weight is 94, so everything above 64 has the same bit as 64
        long large = (weights >>> 6) & ONES;
        return weights & ~((large << 6) - large);
    }

}
