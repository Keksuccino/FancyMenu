package de.keksuccino.fancymenu.util.video.av1.recon;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.INTS;
import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * Adds the output of the column transforms to the prediction (step 3 of section 7.12.3 of the specification), 8 pixels at once. The pixels get split into two longs with
 * four 16-bit lanes each, one with the even and one with the odd pixels.
 */
final class ResidualAdder {

    private static final long EVERY_BYTE = 0x0101010101010101L;
    private static final long LANES = 0x0001000100010001L;
    private static final long PIXELS = 0xFF * LANES;
    private static final long TOP_BITS = 0x8000 * LANES;
    private static final long SCALED_PIXELS = PIXELS << 4;
    private static final long ROUND = 8 * LANES;
    private static final long OUTSIDE = 0xF000 * LANES;
    /** After the shift, a bias of 0x8000 is only 0x800. This makes it 0x8000 again. */
    private static final long SHIFTED_BIAS = 0x7800 * LANES;

    private ResidualAdder() {
    }

    /**
     * Adds the same value to all pixels of a block.
     */
    static void addConstant(int value, byte[] pixels, int offset, int stride, int width, int height) {
        // Subtracting is the same as adding to the inverted pixels
        long invert = value >> 31;
        // The sum of the lower 7 bits must not reach the next pixel, so large values need several steps
        for (int left = Math.min(Math.abs(value), 255); left > 0; left -= 127) {
            long add = Math.min(left, 127) * EVERY_BYTE;
            if (width == 4) {
                // Two rows at once
                for (int y = 0, row = offset; y < height; y += 2, row += 2 * stride) {
                    long source = ((int) INTS.get(pixels, row) & 0xFFFFFFFFL) | ((long) (int) INTS.get(pixels, row + stride) << 32);
                    long sum = addSaturated(source, add, invert);
                    INTS.set(pixels, row, (int) sum);
                    INTS.set(pixels, row + stride, (int) (sum >>> 32));
                }
            } else {
                for (int y = 0, row = offset; y < height; y++, row += stride) addToRow(add, invert, pixels, row, width);
            }
        }
    }

    /**
     * Adds the same value to all pixels of a row with at least 8 pixels. Works like {@link #addConstant}.
     */
    static void addToRow(int value, byte[] pixels, int offset, int width) {
        long invert = value >> 31;
        for (int left = Math.min(Math.abs(value), 255); left > 0; left -= 127) addToRow(Math.min(left, 127) * EVERY_BYTE, invert, pixels, offset, width);
    }

    private static void addToRow(long add, long invert, byte[] pixels, int offset, int width) {
        for (int x = offset, end = offset + width; x < end; x += 8) LONGS.set(pixels, x, addSaturated((long) LONGS.get(pixels, x), add, invert));
    }

    /** Adds up to 127 to 8 pixels. */
    private static long addSaturated(long pixels, long add, long invert) {
        long source = pixels ^ invert;
        long sum = (source & 0x7F7F7F7F7F7F7F7FL) + add;
        long high = source & 0x8080808080808080L;
        long overflow = sum & high;
        return ((sum ^ high) | ((overflow << 1) - (overflow >>> 7))) ^ invert;
    }

    // The methods below don't clamp anything in their loops. They only remember the few rows that need it, one bit per row, and leave them to a loop of their own. Even if the
    // clamping never runs, HotSpot would compile it to a method call, and a call inside of a loop makes it move all variables to the stack and back in every round.

    /**
     * Adds the residual to 8 columns of pixels.<br><br>
     *
     * One round of the loop has 4 rows, but only 2 of them are calculated at once, because processors with 16 registers can't keep more values. More than 325 bytes of bytecode
     * also keep HotSpot from inlining this method. As a part of the large methods that call it, the loop would be a lot slower.
     *
     * @param residual Four longs per row in the format of {@link Lanes}, starting with the first row. Long {@code n} has the columns {@code n} and {@code n + 4}. Not shifted
     *                 yet, from -32759 to 32759.
     * @param height A multiple of 4.
     */
    static void add8(long[] residual, byte[] pixels, int offset, int stride, int height) {
        long clampedRows = 0L;
        for (int y = 0, r = 0, p = offset; y < height; y += 4, r += 16) {
            int next = p + stride;
            long source0 = (long) LONGS.get(pixels, p);
            long source1 = (long) LONGS.get(pixels, next);
            long even0 = addScaled(residual[r] + (residual[r + 2] << 16), source0 << 4);
            long odd0 = addScaled(residual[r + 1] + (residual[r + 3] << 16), source0 >>> 4);
            long even1 = addScaled(residual[r + 4] + (residual[r + 6] << 16), source1 << 4);
            long odd1 = addScaled(residual[r + 5] + (residual[r + 7] << 16), source1 >>> 4);
            if (((even0 | odd0 | even1 | odd1) & OUTSIDE) == 0L) {
                LONGS.set(pixels, p, ((even0 >>> 4) & PIXELS) | ((odd0 << 4) & ~PIXELS));
                LONGS.set(pixels, next, ((even1 >>> 4) & PIXELS) | ((odd1 << 4) & ~PIXELS));
            } else {
                clampedRows |= 3L << y;
            }
            p = next + stride;
            next = p + stride;
            source0 = (long) LONGS.get(pixels, p);
            source1 = (long) LONGS.get(pixels, next);
            even0 = addScaled(residual[r + 8] + (residual[r + 10] << 16), source0 << 4);
            odd0 = addScaled(residual[r + 9] + (residual[r + 11] << 16), source0 >>> 4);
            even1 = addScaled(residual[r + 12] + (residual[r + 14] << 16), source1 << 4);
            odd1 = addScaled(residual[r + 13] + (residual[r + 15] << 16), source1 >>> 4);
            if (((even0 | odd0 | even1 | odd1) & OUTSIDE) == 0L) {
                LONGS.set(pixels, p, ((even0 >>> 4) & PIXELS) | ((odd0 << 4) & ~PIXELS));
                LONGS.set(pixels, next, ((even1 >>> 4) & PIXELS) | ((odd1 << 4) & ~PIXELS));
            } else {
                clampedRows |= 12L << y;
            }
            p = next + stride;
        }
        if (clampedRows != 0L) addClamped8(residual, 4, pixels, offset, stride, clampedRows);
    }

    /**
     * Adds the same residual to every row of 8 columns of pixels.
     *
     * @param residual The four longs of a row, see {@link #add8}.
     */
    static void addEqualRows8(long[] residual, byte[] pixels, int offset, int stride, int height) {
        long evenResidual = residual[0] + (residual[2] << 16);
        long oddResidual = residual[1] + (residual[3] << 16);
        long clampedRows = 0L;
        for (int y = 0, p = offset; y < height; y++, p += stride) {
            long source = (long) LONGS.get(pixels, p);
            long even = addScaled(evenResidual, source << 4);
            long odd = addScaled(oddResidual, source >>> 4);
            if (((even | odd) & OUTSIDE) != 0L) {
                clampedRows |= 1L << y;
            } else {
                LONGS.set(pixels, p, ((even >>> 4) & PIXELS) | ((odd << 4) & ~PIXELS));
            }
        }
        if (clampedRows != 0L) addClamped8(residual, 0, pixels, offset, stride, clampedRows);
    }

    /**
     * Adds the residual to 4 columns of pixels. Works like {@link #add8}, but long {@code n} of a row has the columns {@code n} and {@code n + 2}, and there are only two.
     *
     * @param first Index of the first row in the residual.
     * @param step Distance to the next row in the residual, negative to flip the block, 0 if all rows are the same.
     */
    static void add4(long[] residual, int first, int step, byte[] pixels, int offset, int stride, int height) {
        long clampedRows = 0L;
        for (int y = 0, r = first, p = offset; y < height; y++, r += step, p += stride) {
            long sum = addScaled(residual[r] + (residual[r + 1] << 16), spread((int) INTS.get(pixels, p)) << 4);
            if ((sum & OUTSIDE) != 0L) {
                clampedRows |= 1L << y;
            } else {
                INTS.set(pixels, p, pack((sum >>> 4) & PIXELS));
            }
        }
        for (; clampedRows != 0L; clampedRows &= clampedRows - 1L) {
            int y = Long.numberOfTrailingZeros(clampedRows);
            int r = first + (y * step);
            int p = offset + (y * stride);
            INTS.set(pixels, p, pack(addClamped(residual[r] + (residual[r + 1] << 16), spread((int) INTS.get(pixels, p)))));
        }
    }

    /**
     * Round2(residual, 4) + pixel is the same as (residual + 8 + 16 * pixel) >> 4, and this is that sum before the shift. If the results of all lanes are 0 to 255, it only has
     * 12 bits. All other sums have at least one of the 4 highest bits. They can disturb the lanes above them, but the lowest one of them always gets found.
     *
     * @param scaledPixels The pixels at the bits 4 to 11 of every lane. The other bits don't matter.
     */
    private static long addScaled(long residual, long scaledPixels) {
        return residual + ROUND + (scaledPixels & SCALED_PIXELS);
    }

    /** Moves 4 pixels into the lanes of a long. */
    private static long spread(int pixels) {
        long lanes = ((pixels & 0xFFFFFFFFL) | ((long) pixels << 16)) & 0x0000FFFF0000FFFFL;
        return (lanes | (lanes << 8)) & PIXELS;
    }

    /** The opposite of {@link #spread(int)}. */
    private static int pack(long lanes) {
        lanes = (lanes | (lanes >>> 8)) & 0x0000FFFF0000FFFFL;
        return (int) (lanes | (lanes >>> 16));
    }

    private static void addClamped8(long[] residual, int step, byte[] pixels, int offset, int stride, long rows) {
        for (; rows != 0L; rows &= rows - 1L) {
            int y = Long.numberOfTrailingZeros(rows);
            int r = y * step;
            int p = offset + (y * stride);
            long source = (long) LONGS.get(pixels, p);
            long even = addClamped(residual[r] + (residual[r + 2] << 16), source & PIXELS);
            long odd = addClamped(residual[r + 1] + (residual[r + 3] << 16), (source >>> 8) & PIXELS);
            LONGS.set(pixels, p, even | (odd << 8));
        }
    }

    /**
     * Calculates {@code Round2(residual, 4) + pixel} for four lanes and clamps the results to 0..255.
     */
    private static long addClamped(long residual, long pixels) {
        // The bias makes all lanes positive before the shift
        long lanes = (((residual + ROUND + TOP_BITS) >>> 4) & (0xFFF * LANES)) + SHIFTED_BIAS + pixels;
        // The masks have 15 bits for every lane that has its top bit set. The first one removes negative values and the bias.
        long positive = lanes & TOP_BITS;
        lanes &= positive - (positive >>> 15);
        // Reaches the top bit for everything above 255. Those lanes get all lower bits set, and only 8 of them are kept.
        long above = (lanes + (0x7F00 * LANES)) & TOP_BITS;
        return (lanes | (above - (above >>> 15))) & PIXELS;
    }

}
