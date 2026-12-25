package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * The palette prediction (section 7.11.4 of the specification).
 */
final class PaletteIntraPredictor {

    private PaletteIntraPredictor() {
    }

    /**
     * Predicts a transform block of a palette block.<br>
     * It picks the colors of eight pixels at once: the three bits of the color indexes become masks, and every mask (and every combination of masks) switches the color from one
     * palette entry to another one with an exclusive or.
     *
     * @param colors Index of the two ints with the colors.
     * @param map Index of the int in the color map with the first pixel of the transform block.
     * @param mapStride Number of ints in every row of the color map.
     * @param secondHalf True if the transform block starts at the fifth pixel of that int. Only blocks with a width of 4 can do that.
     */
    static void predict(byte[] target, int offset, int stride, int width, int height, int[] commands, int colors, int map, int mapStride, boolean secondHalf) {
        int colors0 = commands[colors];
        int colors1 = commands[colors + 1];
        int change0 = colors0 ^ (colors0 << 8);
        int change1 = colors1 ^ (colors1 << 8);
        int upper = colors0 ^ colors1;
        int changeUpper = upper ^ (upper << 8);
        long base = (colors0 & 255) * IntraLanes.PIXELS;
        long bit0 = ((change0 >>> 8) & 255) * IntraLanes.PIXELS;
        long bit1 = ((colors0 ^ (colors0 >>> 16)) & 255) * IntraLanes.PIXELS;
        long bits01 = (((change0 >>> 8) ^ (change0 >>> 24)) & 255) * IntraLanes.PIXELS;
        long bit2 = (upper & 255) * IntraLanes.PIXELS;
        long bits02 = ((changeUpper >>> 8) & 255) * IntraLanes.PIXELS;
        long bits12 = ((upper ^ (upper >>> 16)) & 255) * IntraLanes.PIXELS;
        long bits012 = (((changeUpper >>> 8) ^ (changeUpper >>> 24)) & 255) * IntraLanes.PIXELS;
        int shift = secondHalf ? 16 : 0;
        for (int y = 0; y < height; y++, offset += stride, map += mapStride) {
            for (int x = 0; x < width; x += 8) {
                long indexes = (commands[map + (x >> 3)] >>> shift) & 0xFFFFFFFFL;
                indexes = (indexes | (indexes << 16)) & IntraLanes.EVEN_LANES;
                indexes = (indexes | (indexes << 8)) & IntraLanes.EVEN;
                indexes = (indexes | (indexes << 4)) & 0x0F0F0F0F0F0F0F0FL;
                long mask0 = mask(indexes);
                long mask1 = mask(indexes >>> 1);
                long mask2 = mask(indexes >>> 2);
                long mask01 = mask0 & mask1;
                long pixels = base ^ (bit0 & mask0) ^ (bit1 & mask1) ^ (bits01 & mask01) ^ ((bit2 ^ (bits02 & mask0) ^ (bits12 & mask1) ^ (bits012 & mask01)) & mask2);
                if (width == 4) {
                    IntraLanes.setInt(target, offset, (int) pixels);
                } else {
                    IntraLanes.setLong(target, offset + x, pixels);
                }
            }
        }
    }

    /**
     * 255 in every byte that has its lowest bit set, 0 in all others.
     */
    private static long mask(long values) {
        return (values & IntraLanes.PIXELS) * 255L;
    }

}
