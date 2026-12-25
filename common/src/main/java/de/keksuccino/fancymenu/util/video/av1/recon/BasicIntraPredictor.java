package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * The intra prediction modes without angles and weights: DC (section 7.11.2.5 of the specification), vertical, horizontal and Paeth (section 7.11.2.2).<br>
 * {@code above} is the row above the block, {@code left} the column on its left, where the next pixel comes after {@code leftStep} bytes.
 */
final class BasicIntraPredictor {

    private BasicIntraPredictor() {
    }

    static void fill(byte[] target, int offset, int stride, int width, int height, int value) {
        long pixels = value * IntraLanes.PIXELS;
        if (width == 4) {
            for (int y = 0; y < height; y++, offset += stride) {
                IntraLanes.setInt(target, offset, (int) pixels);
            }
        } else if (width == 8) {
            for (int y = 0; y < height; y++, offset += stride) {
                IntraLanes.setLong(target, offset, pixels);
            }
        } else {
            for (int y = 0; y < height; y++, offset += stride) {
                for (int x = 0; x < width; x += 16) {
                    IntraLanes.setLong(target, offset + x, pixels);
                    IntraLanes.setLong(target, offset + x + 8, pixels);
                }
            }
        }
    }

    /**
     * The value of all pixels of a block with DC_PRED.
     */
    static int dc(int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep, boolean haveAbove, boolean haveLeft) {
        int sum = 0;
        int count = 0;
        if (haveAbove) {
            sum = sumRow(above, aboveOffset, width);
            count = width;
        }
        if (haveLeft) {
            for (int y = 0; y < height; y += 4, leftOffset += leftStep << 2) {
                int leftOffset2 = leftOffset + (leftStep << 1);
                sum += (left[leftOffset] & 255) + (left[leftOffset + leftStep] & 255) + (left[leftOffset2] & 255) + (left[leftOffset2 + leftStep] & 255);
            }
            count += height;
        }
        if (count == 0) return 128;
        // The number of pixels is a power of two, or 3 or 5 times a power of two. Divisions by constants are a lot faster than normal ones.
        int shift = Integer.numberOfTrailingZeros(count);
        sum = (sum + (count >> 1)) >> shift;
        count >>= shift;
        if (count == 1) return sum;
        return (count == 3) ? (sum / 3) : (sum / 5);
    }

    private static int sumRow(byte[] pixels, int offset, int width) {
        if (width == 4) {
            int values = IntraLanes.getInt(pixels, offset);
            values = (values & 0x00FF00FF) + ((values >>> 8) & 0x00FF00FF);
            return (values & 0xFFFF) + (values >>> 16);
        }
        long sums = 0L;
        for (int x = 0; x < width; x += 8) {
            long values = IntraLanes.getLong(pixels, offset + x);
            sums += (values & IntraLanes.EVEN) + ((values >>> 8) & IntraLanes.EVEN);
        }
        // The highest lane of the product is the sum of all four lanes, at most 64 * 255
        return (int) ((sums * IntraLanes.LANES) >>> 48);
    }

    static void vertical(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset) {
        if (width == 4) {
            int pixels = IntraLanes.getInt(above, aboveOffset);
            for (int y = 0; y < height; y++, offset += stride) {
                IntraLanes.setInt(target, offset, pixels);
            }
            return;
        }
        for (int x = 0; x < width; x += 8) {
            long pixels = IntraLanes.getLong(above, aboveOffset + x);
            for (int y = 0, position = offset + x; y < height; y++, position += stride) {
                IntraLanes.setLong(target, position, pixels);
            }
        }
    }

    static void horizontal(byte[] target, int offset, int stride, int width, int height, byte[] left, int leftOffset, int leftStep) {
        if (width == 4) {
            for (int y = 0; y < height; y++, offset += stride, leftOffset += leftStep) {
                IntraLanes.setInt(target, offset, (left[leftOffset] & 255) * 0x01010101);
            }
            return;
        }
        for (int y = 0; y < height; y++, offset += stride, leftOffset += leftStep) {
            long pixels = (left[leftOffset] & 255) * IntraLanes.PIXELS;
            for (int x = 0; x < width; x += 8) {
                IntraLanes.setLong(target, offset + x, pixels);
            }
        }
    }

    /**
     * PAETH_PRED. The pixel in front of {@code above} has to be the one at the top left of the block.<br><br>
     *
     * Inside of one row, the pixel that the specification picks only depends on the value A of the pixel above. With {@code low} and {@code high} for the smaller and the
     * larger one of the left and the top left pixel, and {@code distance} for their difference, the values of A from 0 to 255 are split into four ranges by three
     * thresholds, and the result is A, {@code low}, {@code high} and A again:
     * <pre>
     * left >= top left:  low - 2 * distance + 1,  low - distance / 2,       high + 1
     * left &lt; top left:   low,                     high + distance / 2 + 1,  high + 2 * distance
     * </pre>
     * So every row needs three comparisons per pixel and no branches. The masks of the comparisons switch from one result to the next one with an exclusive or.
     */
    static void paeth(byte[] target, int offset, int stride, int width, int height, byte[] above, int aboveOffset, byte[] left, int leftOffset, int leftStep) {
        int corner = above[aboveOffset - 1] & 255;
        long above4 = IntraLanes.spreadSwapped(IntraLanes.getInt(above, aboveOffset));
        for (int y = 0; y < height; y++, offset += stride, leftOffset += leftStep) {
            int pixel = left[leftOffset] & 255;
            int low = Math.min(pixel, corner);
            int high = Math.max(pixel, corner);
            int distance = high - low;
            int first;
            int second;
            int third;
            if (pixel >= corner) {
                first = Math.max(low - (distance << 1) + 1, 0);
                second = Math.max(low - (distance >> 1), 0);
                third = high + 1;
            } else {
                first = low;
                second = Math.min(high + (distance >> 1) + 1, 256);
                third = Math.min(high + (distance << 1), 256);
            }
            // Adding these to a pixel sets bit 8 if the pixel isn't below the threshold
            long firstLanes = (256 - first) * IntraLanes.LANES;
            long secondLanes = (256 - second) * IntraLanes.LANES;
            long thirdLanes = (256 - third) * IntraLanes.LANES;
            if (width == 4) {
                long lowLanes = low * IntraLanes.LANES;
                long highLanes = high * IntraLanes.LANES;
                long firstMask = mask4(above4 + firstLanes);
                long secondMask = mask4(above4 + secondLanes);
                long thirdMask = mask4(above4 + thirdLanes);
                long result = above4 ^ ((above4 ^ lowLanes) & firstMask) ^ ((lowLanes ^ highLanes) & secondMask) ^ ((highLanes ^ above4) & thirdMask);
                IntraLanes.setInt(target, offset, IntraLanes.packSwapped(result));
            } else {
                paethRow(target, offset, width, above, aboveOffset, low * IntraLanes.PIXELS, high * IntraLanes.PIXELS, firstLanes, secondLanes, thirdLanes);
            }
        }
    }

    private static void paethRow(byte[] target, int offset, int width, byte[] above, int aboveOffset, long low, long high, long firstLanes, long secondLanes, long thirdLanes) {
        for (int x = 0; x < width; x += 8) {
            long pixels = IntraLanes.getLong(above, aboveOffset + x);
            long even = pixels & IntraLanes.EVEN;
            long odd = (pixels >>> 8) & IntraLanes.EVEN;
            long firstMask = mask8(even + firstLanes, odd + firstLanes);
            long secondMask = mask8(even + secondLanes, odd + secondLanes);
            long thirdMask = mask8(even + thirdLanes, odd + thirdLanes);
            IntraLanes.setLong(target, offset + x, pixels ^ ((pixels ^ low) & firstMask) ^ ((low ^ high) & secondMask) ^ ((high ^ pixels) & thirdMask));
        }
    }

    /**
     * 255 in every lane that has bit 8 set, 0 in all others.
     */
    private static long mask4(long lanes) {
        return ((lanes >>> 8) & IntraLanes.LANES) * 255L;
    }

    /**
     * The same for eight pixels at once.
     */
    private static long mask8(long even, long odd) {
        return (((even >>> 8) & IntraLanes.LANES) | (odd & (IntraLanes.LANES << 8))) * 255L;
    }

}
