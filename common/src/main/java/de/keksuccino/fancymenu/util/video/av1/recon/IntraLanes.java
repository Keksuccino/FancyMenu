package de.keksuccino.fancymenu.util.video.av1.recon;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.INTS;
import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * Helpers for intra prediction that work on several pixels at once, packed into one {@code long}.<br>
 * "Lanes" are the four 16-bit parts of a {@code long}. Eight pixels get split into the lanes of the even and the lanes of the odd pixels, because that needs no shuffling.
 * Sums and products of lanes may have negative parts in between, as long as every lane of the end result is between 0 and 65535.
 */
final class IntraLanes {

    /** The even pixels of eight pixels. */
    static final long EVEN = 0x00FF00FF00FF00FFL;
    /** The odd pixels of eight pixels. */
    static final long ODD = 0xFF00FF00FF00FF00L;
    /** Multiply with it to copy a number into all four lanes. */
    static final long LANES = 0x0001000100010001L;
    /** Multiply with it to copy a pixel into all eight pixels. */
    static final long PIXELS = 0x0101010101010101L;
    /** The even lanes. */
    static final long EVEN_LANES = 0x0000FFFF0000FFFFL;


    private IntraLanes() {
    }

    static long getLong(byte[] pixels, int offset) {
        return (long) LONGS.get(pixels, offset);
    }

    static void setLong(byte[] pixels, int offset, long value) {
        LONGS.set(pixels, offset, value);
    }

    static int getInt(byte[] pixels, int offset) {
        return (int) INTS.get(pixels, offset);
    }

    static void setInt(byte[] pixels, int offset, int value) {
        INTS.set(pixels, offset, value);
    }

    /**
     * Reads four pixels of a column.
     */
    static int getColumn4(byte[] pixels, int offset, int stride) {
        int offset2 = offset + (stride << 1);
        return (pixels[offset] & 255) | ((pixels[offset + stride] & 255) << 8) | ((pixels[offset2] & 255) << 16) | (pixels[offset2 + stride] << 24);
    }

    /**
     * Reads eight pixels of a column.
     */
    static long getColumn8(byte[] pixels, int offset, int stride) {
        return (getColumn4(pixels, offset, stride) & 0xFFFFFFFFL) | ((long) getColumn4(pixels, offset + (stride << 2), stride) << 32);
    }

    /**
     * Puts four pixels into the four lanes, in their normal order.
     */
    static long spread(int pixels) {
        long lanes = pixels & 0xFFFFFFFFL;
        lanes = (lanes | (lanes << 16)) & EVEN_LANES;
        return (lanes | (lanes << 8)) & EVEN;
    }

    /**
     * The opposite of {@link #spread(int)}. The lanes have to be between 0 and 255.
     */
    static int pack(long lanes) {
        lanes = (lanes | (lanes >>> 8)) & EVEN_LANES;
        return (int) (lanes | (lanes >>> 16));
    }

    /**
     * Puts four pixels into the four lanes, in the order 0, 2, 1, 3. That's cheaper than the normal order.
     */
    static long spreadSwapped(int pixels) {
        return (pixels & 0x00FF00FFL) | ((long) ((pixels >>> 8) & 0x00FF00FF) << 32);
    }

    /**
     * The opposite of {@link #spreadSwapped(int)}. The lanes have to be between 0 and 255.
     */
    static int packSwapped(long lanes) {
        return (int) (lanes | (lanes >>> 24));
    }

    /**
     * Clamps the lanes to 0..255. They have to contain the values plus 256, and the values have to be between -256 and 511.
     */
    static long clamp(long lanes) {
        // Bit 8 is set for values from 0 to 255, bit 9 for larger ones
        return (lanes & (((lanes >>> 8) & LANES) * 255L)) | (((lanes >>> 9) & LANES) * 255L);
    }

}
