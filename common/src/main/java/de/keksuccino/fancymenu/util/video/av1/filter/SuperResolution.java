package de.keksuccino.fancymenu.util.video.av1.filter;

import de.keksuccino.fancymenu.util.video.av1.frame.Av1Frame;
import de.keksuccino.fancymenu.util.video.av1.frame.DecodingFrame;
import de.keksuccino.fancymenu.util.video.av1.header.FrameHeader;
import org.jetbrains.annotations.NotNull;
import java.util.Arrays;

import static de.keksuccino.fancymenu.util.video.av1.ByteAccess.LONGS;

/**
 * Super resolution (section 7.16 of the specification): stretches the rows of a frame to their final width. One object per thread, because it has scratch memory.
 */
public final class SuperResolution {

    private static final long EVEN_BYTES = 0x00FF00FF00FF00FFL;
    /** Unused bytes in front of and behind the scratch row, filled with copies of its first and last pixel. The filter reads up to 4 pixels before and 11 after a row. */
    private static final int PADDING = 16;

    /** Upscale_Filter */
    private static final short[] FILTERS = {
            0, 0, 0, 128, 0, 0, 0, 0, 0, 0, -1, 128, 2, -1, 0, 0,
            0, 1, -3, 127, 4, -2, 1, 0, 0, 1, -4, 127, 6, -3, 1, 0,
            0, 2, -6, 126, 8, -3, 1, 0, 0, 2, -7, 125, 11, -4, 1, 0,
            -1, 2, -8, 125, 13, -5, 2, 0, -1, 3, -9, 124, 15, -6, 2, 0,
            -1, 3, -10, 123, 18, -6, 2, -1, -1, 3, -11, 122, 20, -7, 3, -1,
            -1, 4, -12, 121, 22, -8, 3, -1, -1, 4, -13, 120, 25, -9, 3, -1,
            -1, 4, -14, 118, 28, -9, 3, -1, -1, 4, -15, 117, 30, -10, 4, -1,
            -1, 5, -16, 116, 32, -11, 4, -1, -1, 5, -16, 114, 35, -12, 4, -1,
            -1, 5, -17, 112, 38, -12, 4, -1, -1, 5, -18, 111, 40, -13, 5, -1,
            -1, 5, -18, 109, 43, -14, 5, -1, -1, 6, -19, 107, 45, -14, 5, -1,
            -1, 6, -19, 105, 48, -15, 5, -1, -1, 6, -19, 103, 51, -16, 5, -1,
            -1, 6, -20, 101, 53, -16, 6, -1, -1, 6, -20, 99, 56, -17, 6, -1,
            -1, 6, -20, 97, 58, -17, 6, -1, -1, 6, -20, 95, 61, -18, 6, -1,
            -2, 7, -20, 93, 64, -18, 6, -2, -2, 7, -20, 91, 66, -19, 6, -1,
            -2, 7, -20, 88, 69, -19, 6, -1, -2, 7, -20, 86, 71, -19, 6, -1,
            -2, 7, -20, 84, 74, -20, 7, -2, -2, 7, -20, 81, 76, -20, 7, -1,
            -2, 7, -20, 79, 79, -20, 7, -2, -1, 7, -20, 76, 81, -20, 7, -2,
            -2, 7, -20, 74, 84, -20, 7, -2, -1, 6, -19, 71, 86, -20, 7, -2,
            -1, 6, -19, 69, 88, -20, 7, -2, -1, 6, -19, 66, 91, -20, 7, -2,
            -2, 6, -18, 64, 93, -20, 7, -2, -1, 6, -18, 61, 95, -20, 6, -1,
            -1, 6, -17, 58, 97, -20, 6, -1, -1, 6, -17, 56, 99, -20, 6, -1,
            -1, 6, -16, 53, 101, -20, 6, -1, -1, 5, -16, 51, 103, -19, 6, -1,
            -1, 5, -15, 48, 105, -19, 6, -1, -1, 5, -14, 45, 107, -19, 6, -1,
            -1, 5, -14, 43, 109, -18, 5, -1, -1, 5, -13, 40, 111, -18, 5, -1,
            -1, 4, -12, 38, 112, -17, 5, -1, -1, 4, -12, 35, 114, -16, 5, -1,
            -1, 4, -11, 32, 116, -16, 5, -1, -1, 4, -10, 30, 117, -15, 4, -1,
            -1, 3, -9, 28, 118, -14, 4, -1, -1, 3, -9, 25, 120, -13, 4, -1,
            -1, 3, -8, 22, 121, -12, 4, -1, -1, 3, -7, 20, 122, -11, 3, -1,
            -1, 2, -6, 18, 123, -10, 3, -1, 0, 2, -6, 15, 124, -9, 3, -1,
            0, 2, -5, 13, 125, -8, 2, -1, 0, 1, -4, 11, 125, -7, 2, 0,
            0, 1, -3, 8, 126, -6, 2, 0, 0, 1, -3, 6, 127, -4, 1, 0,
            0, 1, -2, 4, 127, -3, 1, 0, 0, 0, -1, 2, 128, -1, 0, 0
    };

    /**
     * The taps 6, 4, 2, 0 and 7, 5, 3, 1 of every filter, from the lowest to the highest 16 bits of a {@code long}. A single multiplication of four pixels (in 16-bit lanes
     * too, but in ascending order) with four taps adds up all four products in the highest 16 bits, exactly like long multiplication on paper does.
     */
    private static final long[] EVEN_TAPS = new long[64];
    private static final long[] ODD_TAPS = new long[64];
    /**
     * Gets added to the products. It keeps the three lower lanes from becoming negative, because they would borrow from the highest one then. The highest lane has the
     * rounding (64) on top of an offset of 128 for the final pixel.
     */
    private static final long ROUNDING = 0x4040400040004000L;

    static {
        for (int filter = 0; filter < 64; filter++) {
            for (int tap = 0; tap < 8; tap++) {
                long[] taps = ((tap & 1) == 0) ? EVEN_TAPS : ODD_TAPS;
                taps[filter] += (long) FILTERS[(filter * 8) + tap] << (48 - (16 * (tap >> 1)));
            }
        }
    }

    private byte[] scratch = new byte[0];

    /** Stretches all rows of a stripe in place, after CDEF. */
    public void upscaleStripe(@NotNull DecodingFrame frame, int stripe) {
        for (int plane = 0; plane < frame.sequence.numPlanes; plane++) {
            int shift = (plane == 0) ? 0 : 1;
            int startY = Math.max(0, ((64 * stripe) - 8) >> shift);
            int endY = Math.min((frame.header.frameHeight + shift) >> shift, ((64 * stripe) + 56) >> shift);
            byte[] pixels = frame.picture.planes[plane];
            int stride = frame.picture.strides[plane];
            for (int y = startY; y < endY; y++) {
                int offset = Av1Frame.ORIGIN + (y * stride);
                this.upscaleRow(frame, plane, pixels, offset, pixels, offset);
            }
        }
    }

    /**
     * Stretches a single row of a plane into another array, or in place. It reads the whole coded width of the source (miCols * 4 luma pixels), which can be a few pixels more
     * than the width of the frame.
     */
    public void upscaleRow(@NotNull DecodingFrame frame, int plane, byte @NotNull [] source, int sourceOffset, byte @NotNull [] target, int targetOffset) {
        FrameHeader header = frame.header;
        int shift = (plane == 0) ? 0 : 1;
        int codedWidth = (header.miCols >> shift) * 4;
        int width = (header.frameWidth + shift) >> shift;
        int upscaledWidth = (header.upscaledWidth + shift) >> shift;
        int step = ((width << 14) + (upscaledWidth / 2)) / upscaledWidth;
        int error = (upscaledWidth * step) - (width << 14);
        int position = ((-((upscaledWidth - width) << 13) + (upscaledWidth / 2)) / upscaledWidth) + 128 - (error / 2);
        position &= (1 << 14) - 1;

        if (this.scratch.length < (codedWidth + (2 * PADDING))) this.scratch = new byte[codedWidth + (2 * PADDING)];
        byte[] row = this.scratch;
        System.arraycopy(source, sourceOffset, row, PADDING, codedWidth);
        Arrays.fill(row, 0, PADDING, row[PADDING]);
        Arrays.fill(row, PADDING + codedWidth, (2 * PADDING) + codedWidth, row[PADDING + codedWidth - 1]);
        filter(row, target, targetOffset, upscaledWidth, position, step);
    }

    private static void filter(byte[] row, byte[] target, int targetOffset, int width, int position, int step) {
        // The specification starts one pixel further to the left, and the first tap belongs to the third pixel to the left of the position
        int offset = PADDING - 1 - 3;
        for (int x = 0; x < width; x++, position += step) {
            long pixels = (long) LONGS.get(row, offset + (position >> 14));
            int filter = (position >> 8) & 63;
            long sum = ((pixels & EVEN_BYTES) * EVEN_TAPS[filter]) + (((pixels >>> 8) & EVEN_BYTES) * ODD_TAPS[filter]) + ROUNDING;
            int value = (int) (sum >>> 55) - 128;
            if ((value & ~255) != 0) value = (value < 0) ? 0 : 255;
            target[targetOffset + x] = (byte) value;
        }
    }

}
