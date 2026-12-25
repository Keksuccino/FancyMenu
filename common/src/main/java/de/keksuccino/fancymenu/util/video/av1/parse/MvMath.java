package de.keksuccino.fancymenu.util.video.av1.parse;

/**
 * Math for packed motion vectors, see {@link BlockCommands#packMv(int, int)}.
 */
final class MvMath {

    /** Values for the precision of motion vectors: 1/8, 1/4 or whole pixels. */
    static final int PRECISION_HIGH = 0;
    static final int PRECISION_LOW = 1;
    static final int PRECISION_INTEGER = 2;
    /** MAX_FRAME_DISTANCE. */
    static final int MAX_FRAME_DISTANCE = 31;

    /** Div_Mult: 1 / n with 14 fractional bits. */
    private static final int[] DIV_MULT = new int[MAX_FRAME_DISTANCE + 1];

    static {
        for (int i = 1; i < DIV_MULT.length; i++) {
            DIV_MULT[i] = (1 << 14) / i;
        }
    }

    private MvMath() {
    }

    static int negate(int mv) {
        return (-(mv >> 16) << 16) | (-mv & 0xFFFF);
    }

    /**
     * The lower precision process (section 7.10.2.10).
     */
    static int lowerPrecision(int mv, int precision) {
        if (precision == PRECISION_HIGH) return mv;
        int row = mv >> 16;
        int column = (short) mv;
        if (precision == PRECISION_INTEGER) return BlockCommands.packMv(roundToInteger(row), roundToInteger(column));
        // Rounds odd values towards 0
        return BlockCommands.packMv((row + (row >>> 31)) & ~1, (column + (column >>> 31)) & ~1);
    }

    private static int roundToInteger(int value) {
        return (value >= 0) ? (((value + 3) >> 3) << 3) : -(((3 - value) >> 3) << 3);
    }

    /**
     * Round2Signed: rounds half values away from 0.
     */
    static int round2Signed(int value, int bits) {
        return (value + (1 << (bits - 1)) + (value >> 31)) >> bits;
    }

    static long round2Signed(long value, int bits) {
        return (value + (1L << (bits - 1)) + (value >> 63)) >> bits;
    }

    /**
     * The factor that {@link #project(int, int)} needs to scale a motion vector from {@code denominator} to {@code numerator} frames.
     *
     * @param denominator 1 to {@link #MAX_FRAME_DISTANCE}.
     */
    static int projectionFactor(int numerator, int denominator) {
        return Math.max(-MAX_FRAME_DISTANCE, Math.min(MAX_FRAME_DISTANCE, numerator)) * DIV_MULT[denominator];
    }

    /**
     * The get MV projection process (section 7.9.3) for one component of a saved motion vector. These have 13 bits, so the product always fits into an int.
     */
    static int project(int component, int factor) {
        int scaled = round2Signed(component * factor, 14);
        return Math.max(-(1 << 14) + 1, Math.min((1 << 14) - 1, scaled));
    }

}
