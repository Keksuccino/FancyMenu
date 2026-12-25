package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * One edge of a directional intra prediction: AboveRow or LeftCol of the specification, with its filters. One object per thread and edge, because it has scratch memory.<br>
 * An edge gets loaded with one of the {@code load} methods, and {@link #finish} returns the array with the edge that the prediction has to use. Pixel {@code i} of the edge is at
 * {@code START + i}, or at {@code START + 2 * i} if the edge got upsampled, and the corner is in front of them.
 */
final class IntraEdge {

    /** Index of the first pixel. There's space for 64 more pixels and a few unused bytes in front of it. */
    static final int START = 80;

    /** Results of {@link #selectFilter}: 0 for no filter, the strengths 1 to 3, or this if the edge has to be upsampled. */
    static final int UPSAMPLE = 4;

    /** The end leaves space for the 128 pixels of the longest edge, 64 repetitions of the last one and for accesses that go a few bytes too far. */
    private static final int LENGTH = START + 128 + 64 + 24;
    /** All results of {@link #selectFilter}. */
    private static final byte[] FILTERS = createFilters();
    /** 256 for {@link IntraLanes#clamp(long)} and 0.5 for rounding, before a shift by 4. */
    private static final long UPSAMPLE_BIAS = ((256L << 4) + 8L) * IntraLanes.LANES;

    private final byte[] pixels = new byte[LENGTH];
    private final byte[] filtered = new byte[LENGTH];

    /**
     * Selects what happens to an edge when the sequence has enable_intra_edge_filter: the intra edge filter strength selection process (section 7.11.2.9 of the specification) and
     * the intra edge upsample selection process (section 7.11.2.10). An edge never needs both.
     *
     * @param size Sum of the width and height of the transform block.
     * @param angle Difference between the angle and the one that points straight to the edge, 1 to 89.
     * @param smooth If a neighbor block uses a smooth mode (filterType).
     */
    static int selectFilter(int size, int angle, boolean smooth) {
        return FILTERS[filterIndex(size, angle, smooth)];
    }

    private static int filterIndex(int size, int angle, boolean smooth) {
        // All sizes above 32 use the same filters
        return (((Math.min(size, 36) >> 2) * 180) + (angle << 1)) + (smooth ? 1 : 0);
    }

    private static byte[] createFilters() {
        byte[] filters = new byte[10 * 180];
        for (int size = 8; size <= 36; size += 4) {
            for (int angle = 1; angle < 90; angle++) {
                filters[filterIndex(size, angle, false)] = (byte) (((angle < 40) && (size <= 16)) ? UPSAMPLE : strength(size, angle));
                filters[filterIndex(size, angle, true)] = (byte) (((angle < 40) && (size <= 8)) ? UPSAMPLE : smoothStrength(size, angle));
            }
        }
        return filters;
    }

    private static int strength(int size, int angle) {
        if (size <= 8) return (angle >= 56) ? 1 : 0;
        if (size <= 16) return (angle >= 40) ? 1 : 0;
        if (size <= 24) return (angle >= 32) ? 3 : (angle >= 16) ? 2 : (angle >= 8) ? 1 : 0;
        if (size <= 32) return (angle >= 32) ? 3 : (angle >= 4) ? 2 : 1;
        return 3;
    }

    private static int smoothStrength(int size, int angle) {
        if (size <= 8) return (angle >= 64) ? 2 : (angle >= 40) ? 1 : 0;
        if (size <= 16) return (angle >= 48) ? 2 : (angle >= 20) ? 1 : 0;
        if (size <= 24) return (angle >= 4) ? 3 : 0;
        return 3;
    }

    /**
     * Loads the edge from a row of pixels.
     *
     * @param count How many pixels are available. The last one gets repeated for the rest.
     * @param length How many pixels the edge needs.
     */
    void loadRow(byte[] source, int offset, int count, int length) {
        byte[] pixels = this.pixels;
        for (int i = 0; i < count; i += 8) {
            IntraLanes.setLong(pixels, START + i, IntraLanes.getLong(source, offset + i));
        }
        repeat(pixels, START + count, START + length, source[offset + count - 1] & 255);
    }

    /**
     * Loads the edge from a column of pixels, see {@link #loadRow}.
     */
    void loadColumn(byte[] source, int offset, int stride, int count, int length) {
        byte[] pixels = this.pixels;
        int last = source[offset + ((count - 1) * stride)] & 255;
        int i = 0;
        for (; i < (count - 4); i += 8, offset += stride << 3) {
            IntraLanes.setLong(pixels, START + i, IntraLanes.getColumn8(source, offset, stride));
        }
        if (i < count) IntraLanes.setInt(pixels, START + i, IntraLanes.getColumn4(source, offset, stride));
        repeat(pixels, START + count, START + length, last);
    }

    /**
     * Fills an edge that isn't available.
     */
    void fill(int value, int length) {
        repeat(this.pixels, START, START + length, value);
    }

    /**
     * Repeats a pixel up to the end of an edge, and at least two times behind it. The filters need that. The number of pixels has to be a multiple of 4.
     */
    static void repeat(byte[] pixels, int from, int to, int value) {
        long values = value * IntraLanes.PIXELS;
        for (int i = from; i <= to; i += 8) {
            IntraLanes.setLong(pixels, i, values);
        }
    }

    /**
     * Sets the pixel in front of the edge, and filters or upsamples the edge.
     *
     * @param filter A result of {@link #selectFilter}.
     * @param filterCount How many pixels the filter changes (without the corner, that never gets changed). At the end of the frame it's less than the length of the edge.
     * @param length The length that the edge got loaded with. It's at most 16 if the edge gets upsampled.
     */
    byte[] finish(int corner, int filter, int filterCount, int length) {
        byte[] pixels = this.pixels;
        pixels[START - 1] = (byte) corner;
        if (filter == 0) return pixels;
        pixels[START - 2] = (byte) corner;
        byte[] filtered = this.filtered;
        if (filter == UPSAMPLE) {
            upsample(pixels, filtered, length);
            filtered[START - 2] = (byte) corner;
            return filtered;
        }
        filtered[START - 1] = (byte) corner;
        switch (filter) {
            case 1 -> filterWeak(pixels, filtered, length);
            case 2 -> filterMedium(pixels, filtered, length);
            default -> filterStrong(pixels, filtered, length);
        }
        // All pixels after the filtered ones are the same, so filtering them too changes nothing. Only the first of them still sees a different one two pixels in front of it.
        if (filterCount < length) filtered[START + filterCount] = pixels[START + filterCount];
        return filtered;
    }

    /**
     * The intra edge filter process (section 7.11.2.12 of the specification) with the kernel 0, 4, 8, 4, 0.
     */
    private static void filterWeak(byte[] pixels, byte[] filtered, int length) {
        for (int i = START; i < (START + length); i += 8) {
            long values0 = IntraLanes.getLong(pixels, i - 1);
            long values2 = IntraLanes.getLong(pixels, i + 1);
            long a = values0 & IntraLanes.EVEN;
            long b = (values0 >>> 8) & IntraLanes.EVEN;
            long c = values2 & IntraLanes.EVEN;
            long d = (values2 >>> 8) & IntraLanes.EVEN;
            long even = a + (b << 1) + c + (2L * IntraLanes.LANES);
            long odd = b + (c << 1) + d + (2L * IntraLanes.LANES);
            IntraLanes.setLong(filtered, i, ((even >>> 2) & IntraLanes.EVEN) | ((odd << 6) & IntraLanes.ODD));
        }
    }

    /**
     * The intra edge filter process with the kernel 0, 5, 6, 5, 0.
     */
    private static void filterMedium(byte[] pixels, byte[] filtered, int length) {
        for (int i = START; i < (START + length); i += 8) {
            long values0 = IntraLanes.getLong(pixels, i - 1);
            long values2 = IntraLanes.getLong(pixels, i + 1);
            long a = values0 & IntraLanes.EVEN;
            long b = (values0 >>> 8) & IntraLanes.EVEN;
            long c = values2 & IntraLanes.EVEN;
            long d = (values2 >>> 8) & IntraLanes.EVEN;
            long even = ((a + b + c) * 5L) + b + (8L * IntraLanes.LANES);
            long odd = ((b + c + d) * 5L) + c + (8L * IntraLanes.LANES);
            IntraLanes.setLong(filtered, i, ((even >>> 4) & IntraLanes.EVEN) | ((odd << 4) & IntraLanes.ODD));
        }
    }

    /**
     * The intra edge filter process with the kernel 2, 4, 4, 4, 2.
     */
    private static void filterStrong(byte[] pixels, byte[] filtered, int length) {
        for (int i = START; i < (START + length); i += 8) {
            long values0 = IntraLanes.getLong(pixels, i - 2);
            long values2 = IntraLanes.getLong(pixels, i);
            long values4 = IntraLanes.getLong(pixels, i + 2);
            long a = values0 & IntraLanes.EVEN;
            long b = (values0 >>> 8) & IntraLanes.EVEN;
            long c = values2 & IntraLanes.EVEN;
            long d = (values2 >>> 8) & IntraLanes.EVEN;
            long e = values4 & IntraLanes.EVEN;
            long f = (values4 >>> 8) & IntraLanes.EVEN;
            long cd = c + d;
            long even = a + ((b + cd) << 1) + e + (4L * IntraLanes.LANES);
            long odd = b + ((cd + e) << 1) + f + (4L * IntraLanes.LANES);
            IntraLanes.setLong(filtered, i, ((even >>> 3) & IntraLanes.EVEN) | ((odd << 5) & IntraLanes.ODD));
        }
    }

    /**
     * The intra edge upsample process (section 7.11.2.11 of the specification): puts a new pixel in front of every pixel.
     */
    private static void upsample(byte[] pixels, byte[] upsampled, int length) {
        for (int i = 0; i < length; i += 8) {
            long values0 = IntraLanes.getLong(pixels, START + i - 2);
            long values2 = IntraLanes.getLong(pixels, START + i);
            long values4 = IntraLanes.getLong(pixels, START + i + 2);
            long a = values0 & IntraLanes.EVEN;
            long b = (values0 >>> 8) & IntraLanes.EVEN;
            long c = values2 & IntraLanes.EVEN;
            long d = (values2 >>> 8) & IntraLanes.EVEN;
            long e = values4 & IntraLanes.EVEN;
            long even = (((b + c) * 9L) - a - d) + UPSAMPLE_BIAS;
            long odd = (((c + d) * 9L) - b - e) + UPSAMPLE_BIAS;
            even = IntraLanes.clamp((even >>> 4) & 0x0FFF0FFF0FFF0FFFL);
            odd = IntraLanes.clamp((odd >>> 4) & 0x0FFF0FFF0FFF0FFFL);
            long between = even | (odd << 8);
            int position = START + (i << 1) - 1;
            IntraLanes.setLong(upsampled, position, IntraLanes.spread((int) between) | (IntraLanes.spread((int) values2) << 8));
            IntraLanes.setLong(upsampled, position + 8, IntraLanes.spread((int) (between >>> 32)) | (IntraLanes.spread((int) (values2 >>> 32)) << 8));
        }
    }

}
