package de.keksuccino.fancymenu.util.video.av1.recon;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * The sums of all kinds of filters (see {@link SubpelFilters}), for four pixels at once. Every kind only has the multiplications it needs. The coefficients have their names from
 * their position in {@link SubpelFilters#COEFFICIENTS}: w3 belongs to the pixel at the whole-pixel position.<br><br>
 *
 * The first methods filter pixels horizontally: the result has the even pixels of the 8 pixels at {@code position}. The odd ones are the even pixels at {@code position + 1}. Both need
 * nearly the same longs, and the JIT compiler only loads them once if both sums get calculated right after each other.<br>
 * The other methods filter vertically, one long of every row. {@code row} is the index of the long in the first row that the filter reads.<br><br>
 *
 * The methods have to stay small, so they always get inlined.
 */
final class SubpelSums {

    /** Distance between two rows in the arrays that the vertical sums read, see {@link SubpelRowSplitter}. */
    static final int ROW = 4;

    private SubpelSums() {
    }

    private static long even(byte[] source, int position) {
        return (long) LONGS.get(source, position) & PixelLanes.BYTES;
    }

    static long taps4(byte[] source, int position, int w2, int w3, int w4, int w5) {
        return (even(source, position - 1) * w2) + (even(source, position) * w3) + (even(source, position + 1) * w4) + (even(source, position + 2) * w5);
    }

    static long taps5(byte[] source, int position, int unit, int w2, int w3, int w4, int w5) {
        return even(source, position + unit) + (even(source, position - 1) * w2) + (even(source, position) * w3) + (even(source, position + 1) * w4) + (even(source, position + 2) * w5);
    }

    static long taps6(byte[] source, int position, int w2, int w3, int w4, int w5) {
        return even(source, position - 2) + (even(source, position - 1) * w2) + (even(source, position) * w3) + (even(source, position + 1) * w4) + (even(source, position + 2) * w5) + even(source, position + 3);
    }

    static long symmetric6(byte[] source, int position, int w1, int w2, int w3) {
        return ((even(source, position - 2) + even(source, position + 3)) * w1) + ((even(source, position - 1) + even(source, position + 2)) * w2) + ((even(source, position) + even(source, position + 1)) * w3);
    }

    static long taps8(byte[] source, int position, int w0, int w1, int w2, int w3, int w4, int w5, int w6, int w7) {
        return (even(source, position - 3) * w0) + (even(source, position - 2) * w1) + (even(source, position - 1) * w2) + (even(source, position) * w3) + (even(source, position + 1) * w4) + (even(source, position + 2) * w5) + (even(source, position + 3) * w6) + (even(source, position + 4) * w7);
    }

    static long taps4(long[] rows, int row, int w2, int w3, int w4, int w5) {
        return (rows[row] * w2) + (rows[row + ROW] * w3) + (rows[row + (2 * ROW)] * w4) + (rows[row + (3 * ROW)] * w5);
    }

    static long taps5(long[] rows, int row, int unit, int w2, int w3, int w4, int w5) {
        return rows[row + unit] + (rows[row + ROW] * w2) + (rows[row + (2 * ROW)] * w3) + (rows[row + (3 * ROW)] * w4) + (rows[row + (4 * ROW)] * w5);
    }

    static long taps6(long[] rows, int row, int w2, int w3, int w4, int w5) {
        return rows[row] + (rows[row + ROW] * w2) + (rows[row + (2 * ROW)] * w3) + (rows[row + (3 * ROW)] * w4) + (rows[row + (4 * ROW)] * w5) + rows[row + (5 * ROW)];
    }

    static long symmetric6(long[] rows, int row, int w1, int w2, int w3) {
        return ((rows[row] + rows[row + (5 * ROW)]) * w1) + ((rows[row + ROW] + rows[row + (4 * ROW)]) * w2) + ((rows[row + (2 * ROW)] + rows[row + (3 * ROW)]) * w3);
    }

    static long taps8(long[] rows, int row, int w0, int w1, int w2, int w3, int w4, int w5, int w6, int w7) {
        return (rows[row] * w0) + (rows[row + ROW] * w1) + (rows[row + (2 * ROW)] * w2) + (rows[row + (3 * ROW)] * w3) + (rows[row + (4 * ROW)] * w4) + (rows[row + (5 * ROW)] * w5) + (rows[row + (6 * ROW)] * w6) + (rows[row + (7 * ROW)] * w7);
    }

}
