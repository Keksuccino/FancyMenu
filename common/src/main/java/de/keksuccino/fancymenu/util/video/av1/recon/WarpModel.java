package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * An affine motion model and the two shears it gets split into (section 7.11.3.6 of the specification).
 */
public final class WarpModel {

    /** DIV_LUT_BITS and DIV_LUT_PREC_BITS. */
    private static final int DIV_LUT_BITS = 8;
    private static final int DIV_LUT_PRECISION_BITS = 14;
    /** Div_Lut: 2^22 / (256 + index). */
    private static final short[] RECIPROCALS = new short[257];

    /** warpParams. */
    final int[] params = new int[6];
    int alpha;
    int beta;
    int gamma;
    int delta;

    static {
        for (int i = 0; i < RECIPROCALS.length; i++) {
            RECIPROCALS[i] = (short) (((1 << 22) + ((256 + i) >> 1)) / (256 + i));
        }
    }

    /**
     * Reads 6 parameters and runs the setup shear process. The third one has to be positive, which is always the case: it never differs by more than 8192 from 65536, neither for global
     * nor for local warps.
     *
     * @return warpValid: if the model can be used for prediction.
     */
    public boolean set(int[] source, int offset) {
        int[] params = this.params;
        System.arraycopy(source, offset, params, 0, 6);
        int shift = divisorShift(params[2]);
        long factor = divisorFactor(params[2]);
        long v = ((long) params[4]) << 16;
        long w = ((long) params[3]) * params[4];
        this.alpha = reduce(params[2] - 65536L);
        this.beta = reduce(params[3]);
        this.gamma = reduce(roundSigned(v * factor, shift));
        this.delta = reduce(params[5] - roundSigned(w * factor, shift) - 65536L);
        return (((4 * Math.abs(this.alpha)) + (7 * Math.abs(this.beta))) < 65536) && (((4 * Math.abs(this.gamma)) + (4 * Math.abs(this.delta))) < 65536);
    }

    // The resolve divisor process (section 7.11.3.7): dividing by the divisor is multiplying with the factor and shifting right by the shift. The divisor has to be above 512, so there is
    // no code for what the specification does with smaller and negative ones.

    public static int divisorShift(long divisor) {
        return 63 - Long.numberOfLeadingZeros(divisor) + DIV_LUT_PRECISION_BITS;
    }

    public static int divisorFactor(long divisor) {
        int bits = 63 - Long.numberOfLeadingZeros(divisor);
        long rest = divisor - (1L << bits);
        return RECIPROCALS[(int) ((rest + (1L << (bits - DIV_LUT_BITS - 1))) >> (bits - DIV_LUT_BITS))];
    }

    private static int reduce(long value) {
        return (int) (roundSigned(Math.max(-32768L, Math.min(32767L, value)), 6) << 6);
    }

    /**
     * Round2Signed.
     */
    private static long roundSigned(long value, int bits) {
        long half = 1L << (bits - 1);
        return (value >= 0L) ? ((value + half) >> bits) : -((half - value) >> bits);
    }

}
