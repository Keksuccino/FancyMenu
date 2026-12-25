package de.keksuccino.fancymenu.util.video.av1.filter;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.INTS;

/**
 * Helpers for calculating with 8 pixels at once: a {@code long} holds 8 lanes with 8 bits each, the first pixel is in the lowest bits.<br>
 * Normal additions and subtractions of such longs are right for all lanes, as long as every lane of the <b>final</b> result is between 0 and 255. Results in between may be
 * negative or too large, because their carries cancel each other out again. That's why negative numbers get a bias before anything else than + and - happens to them.
 */
final class CdefLanes {

    /** A 1 in every lane. Multiplied with a number up to 255 it's that number in every lane. */
    static final long ONES = 0x0101010101010101L;
    /** The highest bit of every lane. It's the result of comparisons: {@code 128 + a - b} has it if {@code a >= b}. */
    static final long HIGH = ONES * 128L;
    static final long LOW = ONES * 127L;
    /** The even lanes as four 16 bit lanes. */
    static final long EVEN = 0x00FF00FF00FF00FFL;

    private CdefLanes() {
    }

    /** {@code max(0, value - 128)} for lanes from 0 to 255. */
    static long above128(long values) {
        // The mask is 127 for lanes from 128 on, and 128 for all others, where that bit isn't set
        return values & (HIGH - ((values >>> 7) & ONES));
    }

    /** The higher lanes of both, for lanes up to 127. */
    static long max(long a, long b) {
        return b + above128((a | HIGH) - b);
    }

    /**
     * The end of the CDEF filter process (section 7.15.3): {@code (8 + sum - (sum < 0)) >> 4} for {@code sum = 2 * doubled + single}, plus 16, so it's never negative.
     * The sum itself wouldn't fit into 8 bits, but half of it does.
     *
     * @param doubled Signed lanes.
     * @param single Signed lanes from -128 to 127.
     */
    static long roundSum(long doubled, long single) {
        long biased = single + HIGH;
        // 128 + (sum >> 1)
        long half = doubled + ((biased >>> 1) & LOW) + (ONES * 64L);
        // With only half of the sum it's (half + 4 - (sum < 0 && sum is even)) >> 3. This is 1 for all sums that are positive or odd.
        long up = ((half >>> 7) | biased) & ONES;
        return ((half + up + (ONES * 3L)) >>> 3) & (ONES * 31L);
    }

    /**
     * Sets the highest bit of all lanes with changes from -1 to 1. The other bits have no meaning.
     *
     * @param changes Changes of pixels, plus 16.
     */
    static long areSmall(long changes) {
        return (changes + (ONES * 113L)) & ((ONES * 145L) - changes);
    }

    /** Writes 4 U pixels and 4 V pixels that are in turns in the lanes. */
    static void writeChroma(byte[] u, byte[] v, int position, long pixels) {
        INTS.set(u, position, compact(pixels));
        INTS.set(v, position, compact(pixels >>> 8));
    }

    /** Returns the 4 even lanes as the bytes of an int. */
    private static int compact(long pixels) {
        long value = pixels & EVEN;
        value = (value | (value >>> 8)) & 0x0000FFFF0000FFFFL;
        return (int) (value | (value >>> 16));
    }

}
