package de.keksuccino.fancymenu.util.video.av1.recon;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * Math with several pixels inside of one long, used by everything that predicts inter blocks.<br><br>
 *
 * A long holds four 16-bit lanes. Blocks get processed in strips: columns with a width of 8 pixels, from the top to the bottom. A row of a strip is a pair of longs: the even pixels
 * 0, 2, 4, 6 and the odd pixels 1, 3, 5, 7. That's how the bytes of a loaded long split without any shuffling. Blocks with a width of 2 or 4 get predicted with a width of 8 too.<br><br>
 *
 * Lanes never hold negative numbers, so they carry a bias:
 * <ul>
 *     <li><b>Predictions</b> are 16 * pixel + 8192. It's the format of preds of the specification for compound prediction (InterPostRound is 4). The filters overshoot by a lot: values
 *     are between 6407 and 14057 after one filter, so they need 14 bits, and between 3060 and 17404 after both, so they need 15 bits.</li>
 *     <li><b>Results</b> are pixel + 512, not clipped to 0 to 255 yet.</li>
 * </ul>
 * All sums are linear. So it doesn't matter if a product or an intermediate sum of a lane is negative or too large and takes something from the lane above it, as long as
 * the final sum of every lane, including its bias, fits into the lane.
 */
final class PixelLanes {

    /** The lower byte of every 16-bit lane. */
    static final long BYTES = 0x00FF00FF00FF00FFL;
    /** The lower half of every 32-bit lane. */
    static final long HALVES = 0x0000FFFF0000FFFFL;
    /** The bits of predictions that went through only one filter. */
    static final long PREDICTION_BITS = 0x3FFF3FFF3FFF3FFFL;
    static final long PREDICTION_BIAS = 0x2000200020002000L;
    /** The bits of results. */
    static final long RESULT_BITS = 0x07FF07FF07FF07FFL;
    private static final long RESULT_BIAS = 0x0200020002000200L;
    private static final long ONES = 0x0001000100010001L;

    private PixelLanes() {
    }

    /**
     * Rounds down, clips and writes the 8 pixels of a row of a strip.
     *
     * @param even The even pixels in lanes with (pixel + 512) << shift, plus a fraction below 1 << shift. Pixel + 512 has to be below 2048.
     * @param shift 0 to 6. It should be a constant, so the JIT compiler can simplify the method.
     */
    static void store(byte[] target, int offset, long even, long odd, int shift) {
        // Without the bias, everything from 0 to 255 has no bits above the 8 bits of the pixel. That's nearly always the case, and clipping is slow.
        long bias = RESULT_BIAS << shift;
        long e = even ^ bias;
        long o = odd ^ bias;
        long pixels = ((e >>> shift) & BYTES) | ((o << (8 - shift)) & ~BYTES);
        if (((e | o) & (ONES * (65536 - (256 << shift)))) != 0L) {
            // This has to stay here instead of in a method of its own: it's so rare that the JIT compiler would not inline it, and then a loop would save all of its registers in every
            // iteration, only for the case that the method gets called.
            long lane = ONES * (65535 >> shift);
            e = (even >>> shift) & lane;
            o = (odd >>> shift) & lane;
            // Pixel + 512: values below 512 are negative pixels, values from 768 are above 255
            long negative = ((~e >>> 9) & (~e >>> 10) & ONES) | (((~o >>> 9) & (~o >>> 10) & ONES) << 8);
            long large = (((e >>> 10) | ((e >>> 9) & (e >>> 8))) & ONES) | ((((o >>> 10) | ((o >>> 9) & (o >>> 8))) & ONES) << 8);
            pixels = (pixels | ((large << 8) - large)) & ~((negative << 8) - negative);
        }
        LONGS.set(target, offset, pixels);
    }

    /**
     * Multiplies every lane with its own factor. Every product has to be below 65536.
     */
    static long multiply(long lanes, long factors) {
        // (a + b * 2^16) * (c + d * 2^32) has a * c in its lowest lane and b * d in its highest lane
        long low = (lanes & 0xFFFFFFFFL) * ((factors & 0xFFFFL) | ((factors & 0xFFFF0000L) << 16));
        long high = (lanes >>> 32) * (((factors >>> 32) & 0xFFFFL) | ((factors >>> 16) & 0x0000FFFF00000000L));
        return (low & 0xFFFFL) | ((low >>> 32) & 0xFFFF0000L) | ((high << 32) & 0x0000FFFF00000000L) | (high & 0xFFFF000000000000L);
    }

}
