package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * The filters for motion vectors that point between pixels (Subpel_Filters, section 7.11.3.4 of the specification). All coefficients of the specification are even, so
 * they are stored halved. That keeps the sum of a horizontal filter inside of 16 bits. The sum of every filter is 64 that way.
 */
final class SubpelFilters {

    /** 8 coefficients per filter, at {@link #index(int, int)}. The fourth coefficient belongs to the pixel at the whole-pixel position. */
    static final byte[] COEFFICIENTS = {
            0, 0, 0, 64, 0, 0, 0, 0, 0, 1, -3, 63, 4, -1, 0, 0,
            0, 1, -5, 61, 9, -2, 0, 0, 0, 1, -6, 58, 14, -4, 1, 0,
            0, 1, -7, 55, 19, -5, 1, 0, 0, 1, -7, 51, 24, -6, 1, 0,
            0, 1, -8, 47, 29, -6, 1, 0, 0, 1, -7, 42, 33, -6, 1, 0,
            0, 1, -7, 38, 38, -7, 1, 0, 0, 1, -6, 33, 42, -7, 1, 0,
            0, 1, -6, 29, 47, -8, 1, 0, 0, 1, -6, 24, 51, -7, 1, 0,
            0, 1, -5, 19, 55, -7, 1, 0, 0, 1, -4, 14, 58, -6, 1, 0,
            0, 0, -2, 9, 61, -5, 1, 0, 0, 0, -1, 4, 63, -3, 1, 0,
            0, 0, 0, 64, 0, 0, 0, 0, 0, 1, 14, 31, 17, 1, 0, 0,
            0, 0, 13, 31, 18, 2, 0, 0, 0, 0, 11, 31, 20, 2, 0, 0,
            0, 0, 10, 30, 21, 3, 0, 0, 0, 0, 9, 29, 22, 4, 0, 0,
            0, 0, 8, 28, 23, 5, 0, 0, 0, -1, 8, 27, 24, 6, 0, 0,
            0, -1, 7, 26, 26, 7, -1, 0, 0, 0, 6, 24, 27, 8, -1, 0,
            0, 0, 5, 23, 28, 8, 0, 0, 0, 0, 4, 22, 29, 9, 0, 0,
            0, 0, 3, 21, 30, 10, 0, 0, 0, 0, 2, 20, 31, 11, 0, 0,
            0, 0, 2, 18, 31, 13, 0, 0, 0, 0, 1, 17, 31, 14, 1, 0,
            0, 0, 0, 64, 0, 0, 0, 0, -1, 1, -3, 63, 4, -1, 1, 0,
            -1, 3, -6, 62, 8, -3, 2, -1, -1, 4, -9, 60, 13, -5, 3, -1,
            -2, 5, -11, 58, 19, -7, 3, -1, -2, 5, -11, 54, 24, -9, 4, -1,
            -2, 5, -12, 50, 30, -10, 4, -1, -2, 5, -12, 45, 35, -11, 5, -1,
            -2, 6, -12, 40, 40, -12, 6, -2, -1, 5, -11, 35, 45, -12, 5, -2,
            -1, 4, -10, 30, 50, -12, 5, -2, -1, 4, -9, 24, 54, -11, 5, -2,
            -1, 3, -7, 19, 58, -11, 5, -2, -1, 3, -5, 13, 60, -9, 4, -1,
            -1, 2, -3, 8, 62, -6, 3, -1, 0, 1, -1, 4, 63, -3, 1, -1,
            0, 0, 0, 64, 0, 0, 0, 0, 0, 0, 0, 60, 4, 0, 0, 0,
            0, 0, 0, 56, 8, 0, 0, 0, 0, 0, 0, 52, 12, 0, 0, 0,
            0, 0, 0, 48, 16, 0, 0, 0, 0, 0, 0, 44, 20, 0, 0, 0,
            0, 0, 0, 40, 24, 0, 0, 0, 0, 0, 0, 36, 28, 0, 0, 0,
            0, 0, 0, 32, 32, 0, 0, 0, 0, 0, 0, 28, 36, 0, 0, 0,
            0, 0, 0, 24, 40, 0, 0, 0, 0, 0, 0, 20, 44, 0, 0, 0,
            0, 0, 0, 16, 48, 0, 0, 0, 0, 0, 0, 12, 52, 0, 0, 0,
            0, 0, 0, 8, 56, 0, 0, 0, 0, 0, 0, 4, 60, 0, 0, 0,
            0, 0, 0, 64, 0, 0, 0, 0, 0, 0, -2, 63, 4, -1, 0, 0,
            0, 0, -4, 61, 9, -2, 0, 0, 0, 0, -5, 58, 14, -3, 0, 0,
            0, 0, -6, 55, 19, -4, 0, 0, 0, 0, -6, 51, 24, -5, 0, 0,
            0, 0, -7, 47, 29, -5, 0, 0, 0, 0, -6, 42, 33, -5, 0, 0,
            0, 0, -6, 38, 38, -6, 0, 0, 0, 0, -5, 33, 42, -6, 0, 0,
            0, 0, -5, 29, 47, -7, 0, 0, 0, 0, -5, 24, 51, -6, 0, 0,
            0, 0, -4, 19, 55, -6, 0, 0, 0, 0, -3, 14, 58, -5, 0, 0,
            0, 0, -2, 9, 61, -4, 0, 0, 0, 0, -1, 4, 63, -2, 0, 0,
            0, 0, 0, 64, 0, 0, 0, 0, 0, 0, 15, 31, 17, 1, 0, 0,
            0, 0, 13, 31, 18, 2, 0, 0, 0, 0, 11, 31, 20, 2, 0, 0,
            0, 0, 10, 30, 21, 3, 0, 0, 0, 0, 9, 29, 22, 4, 0, 0,
            0, 0, 8, 28, 23, 5, 0, 0, 0, 0, 7, 27, 24, 6, 0, 0,
            0, 0, 6, 26, 26, 6, 0, 0, 0, 0, 6, 24, 27, 7, 0, 0,
            0, 0, 5, 23, 28, 8, 0, 0, 0, 0, 4, 22, 29, 9, 0, 0,
            0, 0, 3, 21, 30, 10, 0, 0, 0, 0, 2, 20, 31, 11, 0, 0,
            0, 0, 2, 18, 31, 13, 0, 0, 0, 0, 1, 17, 31, 15, 0, 0
    };

    /** The position is on a whole pixel, so there is nothing to filter. */
    static final int NONE = 0;
    /** Only the 4 coefficients in the middle aren't 0. */
    static final int TAPS_4 = 1;
    /** Like TAPS_4, but with a fifth coefficient before (LEFT) or after (RIGHT) them that is 1. That's the regular filter close to whole pixels. */
    static final int TAPS_5_LEFT = 2;
    static final int TAPS_5_RIGHT = 3;
    /** Like TAPS_4, but with a coefficient of 1 on both sides. That's the regular filter in most other positions. */
    static final int TAPS_6 = 4;
    /** 6 coefficients, and both halves of the filter are the same. That's the position in the middle of two pixels. */
    static final int SYMMETRIC_6 = 5;
    /** All other filters. */
    static final int TAPS_8 = 6;
    /** Which kernel every filter needs, at {@link #index(int, int)} / 8. */
    private static final byte[] KINDS = new byte[6 * 16];
    /** How many rows in front of the current one a vertical kernel reads after a horizontal one, for every kind of kernel. */
    private static final byte[] LEAD = {0, 1, 2, 2, 2, 2, 3};
    /** How many more rows than results it reads. TAPS_5_RIGHT doesn't use its first row, but that way the other rows are at the same place as the ones of TAPS_5_LEFT. */
    private static final byte[] EXTRA = {0, 3, 4, 5, 5, 5, 7};

    static {
        for (int i = 0; i < KINDS.length; i++) {
            KINDS[i] = (byte) (((i & 15) == 0) ? NONE : findKind(i * 8));
        }
    }

    private SubpelFilters() {
    }

    private static int findKind(int index) {
        byte[] c = COEFFICIENTS;
        int left = c[index + 1];
        int right = c[index + 6];
        if ((c[index] != 0) || (c[index + 7] != 0)) return TAPS_8;
        if ((left == 0) && (right == 0)) return TAPS_4;
        if ((left == right) && (c[index + 2] == c[index + 5]) && (c[index + 3] == c[index + 4])) return SYMMETRIC_6;
        if ((left == 1) && (right == 1)) return TAPS_6;
        if ((left == 1) && (right == 0)) return TAPS_5_LEFT;
        if ((left == 0) && (right == 1)) return TAPS_5_RIGHT;
        return TAPS_8;
    }

    /**
     * Returns the row of Subpel_Filters that a block uses: small blocks use filters with only 4 coefficients.
     *
     * @param filter EIGHTTAP, EIGHTTAP_SMOOTH, EIGHTTAP_SHARP or BILINEAR.
     * @param size Width of the block for the horizontal filter, height for the vertical filter.
     */
    static int select(int filter, int size) {
        if ((size > 4) || (filter == 3)) return filter;
        return (filter == 1) ? 5 : 4;
    }

    /**
     * Index of the first coefficient of a filter.
     *
     * @param filter The result of {@link #select(int, int)}.
     * @param fraction Position between two pixels, in units of 1/16 pixels.
     */
    static int index(int filter, int fraction) {
        return (filter << 7) | (fraction << 3);
    }

    static int kind(int index) {
        return KINDS[index >> 3];
    }

    static int lead(int kind) {
        return LEAD[kind];
    }

    static int extra(int kind) {
        return EXTRA[kind];
    }

    /**
     * Position of the coefficient of TAPS_5_LEFT and TAPS_5_RIGHT that is 1, relative to the whole-pixel position.
     */
    static int unitTap(int index) {
        return (COEFFICIENTS[index + 1] != 0) ? -2 : 3;
    }

}
