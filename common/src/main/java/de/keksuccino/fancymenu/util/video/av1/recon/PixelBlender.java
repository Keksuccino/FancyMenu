package de.keksuccino.fancymenu.util.video.av1.recon;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.INTS;
import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;
import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.SHORTS;

/**
 * Blends a second prediction with 8 bits per pixel into the pixels of a block: overlapped motion compensation (section 7.11.3.10 of the specification) and inter-intra
 * prediction (section 7.11.3.14). A weight from 0 to 64 is always the one of the second prediction, the pixels of the block have 64 - weight.
 */
final class PixelBlender {

    private static final long BYTES = PixelLanes.BYTES;
    private static final long ROUNDING = 0x0020002000200020L;
    private static final long ONES = 0x0001000100010001L;

    private PixelBlender() {
    }

    /**
     * Blends with one weight per row.
     *
     * @param width 4 or a multiple of 8.
     */
    static void blendRows(byte[] target, int offset, int stride, byte[] second, int secondStride, byte[] weights, int width, int height) {
        for (int y = 0; y < height; y++) {
            int weight = weights[y];
            for (int x = 0; x < width; x += 8) {
                long a = (long) LONGS.get(target, offset + x);
                long b = (long) LONGS.get(second, (y * secondStride) + x);
                long a0 = a & BYTES, a1 = (a >>> 8) & BYTES;
                long even = (((((b & BYTES) - a0) * weight) + (a0 << 6) + ROUNDING) >>> 6) & BYTES;
                long odd = ((((((b >>> 8) & BYTES) - a1) * weight) + (a1 << 6) + ROUNDING) >>> 6) & BYTES;
                store(target, offset + x, width, even | (odd << 8));
            }
            offset += stride;
        }
    }

    /**
     * Blends with one weight per pixel.
     *
     * @param maskStride Distance between two rows of weights. 0 if all rows have the same weights.
     * @param width 2, 4 or a multiple of 8.
     */
    static void blend(byte[] target, int offset, int stride, byte[] second, int secondStride, byte[] mask, int maskStride, int width, int height) {
        for (int x = 0; x < width; x += 8) {
            int position = offset + x;
            int secondPosition = x;
            int maskPosition = x;
            for (int y = 0; y < height; y++) {
                long weights = (long) LONGS.get(mask, maskPosition);
                long a = (long) LONGS.get(target, position);
                long b = (long) LONGS.get(second, secondPosition);
                long even = blend(a & BYTES, b & BYTES, weights & BYTES);
                long odd = blend((a >>> 8) & BYTES, (b >>> 8) & BYTES, (weights >>> 8) & BYTES);
                store(target, position, width, even | (odd << 8));
                position += stride;
                secondPosition += secondStride;
                maskPosition += maskStride;
            }
        }
    }

    private static long blend(long a, long b, long weights) {
        // a * 64 + (b - a) * weight, the difference has a bias of 256
        return (((a << 6) + PixelLanes.multiply(b - a + (ONES << 8), weights) - (weights << 8) + ROUNDING) >>> 6) & BYTES;
    }

    private static void store(byte[] target, int offset, int width, long pixels) {
        if (width >= 8) {
            LONGS.set(target, offset, pixels);
        } else if (width == 4) {
            INTS.set(target, offset, (int) pixels);
        } else {
            SHORTS.set(target, offset, (short) pixels);
        }
    }

}
