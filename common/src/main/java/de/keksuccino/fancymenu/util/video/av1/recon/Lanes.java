package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * The inverse transforms calculate two rows or two columns at once, by keeping two 32-bit values in one long: {@code (high << 32) + low}. Both values are signed, so a
 * negative low value borrows from the high one. That's what makes it work: adding, subtracting and multiplying with constants are linear, so doing them with the whole
 * long gives exactly the result of doing them with both values, as long as each result fits into 32 bits.<br><br>
 *
 * The 1D transforms read and write arrays of such longs. Value {@code n} of a transform is at {@code offset + 4 * n}, because four transforms are stored interleaved.
 */
final class Lanes {

    static final long ONE = 0x0000000100000001L;
    /** Added to both values before something separates them, so that none of them is negative anymore. */
    static final long BIAS = 0x80000000L * ONE;

    /** Index in this table is log2 of the transform size, see {@link #inputPosition}. */
    static final int[][] INPUT_POSITIONS = new int[7][];

    static {
        for (int sizeLog2 = 2; sizeLog2 <= 6; sizeLog2++) {
            INPUT_POSITIONS[sizeLog2] = new int[1 << sizeLog2];
            for (int n = 0; n < (1 << sizeLog2); n++) INPUT_POSITIONS[sizeLog2][n] = inputPosition(sizeLog2, n) * 4;
        }
    }

    private Lanes() {
    }

    /**
     * Where the transforms expect their input {@code n}. DCT32 and DCT64 want the even inputs first and then the odd ones, because their even half is a DCT of half the
     * size. All smaller transforms use the normal order.
     */
    private static int inputPosition(int sizeLog2, int n) {
        if (sizeLog2 <= 4) return n;
        return ((n & 1) == 0) ? inputPosition(sizeLog2 - 1, n >> 1) : ((1 << (sizeLog2 - 1)) + (n >> 1));
    }

    /**
     * Round2(value, 12) of both values. The bias makes both of them positive, so the bits that the shift moves from the high to the low value can just get masked out.
     */
    static long round(long lanes) {
        return (((lanes + (BIAS + (2048 * ONE))) >>> 12) & (0xFFFFFL * ONE)) - (BIAS >>> 12);
    }

}
