package de.keksuccino.fancymenu.util.video.av1.filter;

import org.jetbrains.annotations.NotNull;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;
import static de.keksuccino.fancymenu.util.video.av1.filter.CdefLanes.*;

/**
 * The CDEF filter process (section 7.15.3 of the specification) for blocks where constrain never changes a difference, because all of them are small. Then the filter is only
 * a weighted sum of pixels, which is a lot faster than the normal way ({@link CdefBatch}).
 */
final class CdefSmoothFilter {

    private static final int MAX_DAMPING = 6;
    /** For every damping and strength the highest difference that constrain doesn't change. */
    private static final int[][] LIMITS = createLimits();

    private CdefSmoothFilter() {
    }

    private static int[][] createLimits() {
        int[][] limits = new int[MAX_DAMPING + 1][16];
        for (int damping = 0; damping <= MAX_DAMPING; damping++) {
            // Taps with a strength of 0 don't get used, so they don't limit anything
            limits[damping][0] = 127;
            for (int strength = 1; strength < 16; strength++) {
                int shift = CdefTaps.shift(strength, damping);
                int limit = 0;
                while ((limit + 1 + ((limit + 1) >> shift)) <= strength) {
                    limit++;
                }
                limits[damping][strength] = limit;
            }
        }
        return limits;
    }

    /**
     * If it's worth to try {@link #filter}. Blocks with a little more contrast than the limit often still have small differences between the pixels that the filter uses.
     */
    static boolean isPromising(int contrast, int primaryStrength, int secondaryStrength, int damping) {
        return contrast <= ((Math.min(LIMITS[damping][primaryStrength], LIMITS[damping][secondaryStrength]) * 2) + 1);
    }

    /**
     * Filters a block without a secondary strength that isn't at the edge of the picture. It works for all blocks, no matter how much contrast they have, but only smooth
     * ones get filtered. Most blocks without a secondary strength are smooth enough, because their neighbors in the primary direction have similar pixels.
     *
     * @param result The rows of the filtered block.
     * @return False if the block has to get filtered in the normal way. The result has wrong pixels then.
     */
    static boolean filterPrimary(@NotNull CdefSource source, int position, int direction, int strength, int damping, long[] result) {
        byte[] pixels = source.pixels;
        int near = source.tapOffsets[direction][0];
        int far = source.tapOffsets[direction][2];
        long limit = ONES * (127L - LIMITS[damping][strength]);
        boolean odd = (strength & 1) != 0;
        long tooFar = 0L;
        for (int row = 0; row < source.blockRows; row++) {
            long pixel = (long) LONGS.get(pixels, position);
            long a = (long) LONGS.get(pixels, position + near);
            long b = (long) LONGS.get(pixels, position - near);
            long c = (long) LONGS.get(pixels, position + far);
            long d = (long) LONGS.get(pixels, position - far);
            tooFar |= findTooFar(pixel, a, b, c, d, limit);
            result[row] = pixel - (ONES * 16L) + (odd ? roundOdd(a + b + c + d - (pixel << 2)) : roundEven(((a + b) << 1) + c + d - (pixel * 6L)));
            // findTooFar can't tell differences above 240 from small ones. Only very dark or bright pixels can have them.
            if (hasExtremes(pixel) && ((((a ^ pixel) | (b ^ pixel) | (c ^ pixel) | (d ^ pixel)) & HIGH) != 0L)) return false;
            position += CdefSource.STRIDE;
        }
        return (tooFar & HIGH) == 0L;
    }

    /** If any pixel is below 16 or above 239. */
    private static boolean hasExtremes(long pixels) {
        // The highest 4 bits are the same then, so the highest 3 bits of this are 0
        long changes = (pixels ^ (pixels << 1)) & (ONES * 0xE0L);
        return ((((changes & LOW) + (ONES * 0x60L)) | changes) & HIGH) != HIGH;
    }

    /** {@code (8 + 2 * half - (half < 0)) >> 4}, plus 16, for signed lanes from -90 to 90. */
    private static long roundEven(long half) {
        long biased = half + HIGH;
        return ((biased + ((biased >>> 7) & ONES) + (ONES * 3L)) >>> 3) & (ONES * 31L);
    }

    /** {@code (8 + 3 * third - (third < 0)) >> 4}, plus 16, for signed lanes from -60 to 60. */
    private static long roundOdd(long third) {
        long biased = third + HIGH;
        long negative = (~biased >>> 7) & ONES;
        // Half of the sum is third + (third >> 1), rounded towards 0
        long half = ((biased + negative) >>> 1) & LOW;
        return ((biased + half - (ONES * 60L) - negative) >>> 3) & (ONES * 31L);
    }

    /**
     * Filters a block with a secondary strength that isn't at the edge of the picture and {@link #isPromising}.
     *
     * @param result The rows of the filtered block.
     * @return False if the block has to get filtered in the normal way, because it's not smooth enough or some pixels may have to get limited to the lowest or highest
     * neighbor. The result has wrong pixels then.
     */
    static boolean filter(@NotNull CdefSource source, int position, int direction, int primaryStrength, int secondaryStrength, int damping, long[] result) {
        byte[] pixels = source.pixels;
        int[] offsets = source.tapOffsets[direction];
        int primary0 = offsets[0];
        int primary1 = offsets[2];
        int right0 = offsets[4];
        int left0 = offsets[6];
        int right1 = offsets[8];
        int left1 = offsets[10];
        long primaryLimit = ONES * (127L - LIMITS[damping][primaryStrength]);
        long secondaryLimit = ONES * (127L - LIMITS[damping][secondaryStrength]);
        // Cdef_Pri_Taps are 4 and 2 for even strengths and 3 and 3 for odd ones, always split into 2 * doubled + single
        int primaryShift = 1 - (primaryStrength & 1);
        long oddMask = -(primaryStrength & 1L);
        // The highest bit of a lane gets set if any difference is above its limit
        long tooFar = 0L;
        // The highest bit of a lane stays set if all changes are between -1 and 1. Those never go further than a neighbor, all others may do that with both kinds of taps.
        long small = HIGH;
        for (int row = 0; row < source.blockRows; row++) {
            long pixel = (long) LONGS.get(pixels, position);
            long doubled = 0L;
            long single = 0L;
            if (primaryStrength != 0) {
                long a = (long) LONGS.get(pixels, position + primary0);
                long b = (long) LONGS.get(pixels, position - primary0);
                long c = (long) LONGS.get(pixels, position + primary1);
                long d = (long) LONGS.get(pixels, position - primary1);
                tooFar |= findTooFar(pixel, a, b, c, d, primaryLimit);
                doubled = ((a + b - (pixel << 1)) << primaryShift) + (c + d - (pixel << 1));
                single = doubled & oddMask;
            }
            long a = (long) LONGS.get(pixels, position + left0);
            long b = (long) LONGS.get(pixels, position - left0);
            long c = (long) LONGS.get(pixels, position + right0);
            long d = (long) LONGS.get(pixels, position - right0);
            tooFar |= findTooFar(pixel, a, b, c, d, secondaryLimit);
            doubled += a + b + c + d - (pixel << 2);
            a = (long) LONGS.get(pixels, position + left1);
            b = (long) LONGS.get(pixels, position - left1);
            c = (long) LONGS.get(pixels, position + right1);
            d = (long) LONGS.get(pixels, position - right1);
            tooFar |= findTooFar(pixel, a, b, c, d, secondaryLimit);
            single += a + b + c + d - (pixel << 2);
            long change = roundSum(doubled, single);
            small &= areSmall(change);
            result[row] = pixel + change - (ONES * 16L);
            position += CdefSource.STRIDE;
        }
        return ((tooFar & HIGH) == 0L) && ((primaryStrength == 0) || (small == HIGH));
    }

    /** Sets the highest bit of all lanes where the pixel and any of its neighbors have a difference above {@code 127 - limit}. */
    private static long findTooFar(long pixel, long a, long b, long c, long d, long limit) {
        long above = limit - pixel;
        long below = limit + pixel;
        return (a + above) | (below - a) | (b + above) | (below - b) | (c + above) | (below - c) | (d + above) | (below - d);
    }

}
