package de.keksuccino.fancymenu.util.video.av1.recon;

/**
 * Predicts chroma from the luma pixels of the same block (section 7.11.5 of the specification) for 4:2:0 video. One object per thread, because it keeps the luma values of the
 * current block for its second chroma plane.
 */
final class ChromaFromLumaPredictor {

    /** The largest chroma block has 16x16 pixels. */
    private static final int MAX_SIZE = 16;

    /** For every chroma pixel the sum of its four luma pixels, one per lane and in their normal order. The rows follow each other without gaps. */
    private final long[] luma = new long[(MAX_SIZE * MAX_SIZE) / 4];
    /** lumaAvg: the average with 3 fractional bits, so twice the average of the sums. */
    private int average;

    /**
     * Reads the luma pixels of a block. The sizes are in chroma pixels.
     *
     * @param availableWidth How much of the width has luma pixels, a multiple of 4. The last ones get repeated for the rest. It may be larger than the width.
     */
    void load(byte[] pixels, int offset, int stride, int width, int height, int availableWidth, int availableHeight) {
        long[] luma = this.luma;
        int rowLength = width >> 2;
        int availableLength = Math.min(availableWidth, width) >> 2;
        int rows = Math.min(availableHeight, height);
        long total = 0L;
        for (int y = 0; y < height; y++) {
            int row = y * rowLength;
            for (int i = 0; i < rowLength; i++) {
                long sums;
                if (y >= rows) {
                    sums = luma[row + i - rowLength];
                } else if (i >= availableLength) {
                    sums = (luma[row + i - 1] >>> 48) * IntraLanes.LANES;
                } else {
                    long upper = IntraLanes.getLong(pixels, offset + (i << 3));
                    long lower = IntraLanes.getLong(pixels, offset + stride + (i << 3));
                    sums = (upper & IntraLanes.EVEN) + ((upper >>> 8) & IntraLanes.EVEN) + (lower & IntraLanes.EVEN) + ((lower >>> 8) & IntraLanes.EVEN);
                }
                luma[row + i] = sums;
                // At most 64 sums of up to 1020 per lane, so this just fits
                total += sums;
            }
            offset += stride << 1;
        }
        int sum = (int) ((total & 0xFFFFL) + ((total >>> 16) & 0xFFFFL) + ((total >>> 32) & 0xFFFFL) + (total >>> 48));
        int shift = Integer.numberOfTrailingZeros(width * height);
        this.average = ((sum << 1) + (1 << (shift - 1))) >> shift;
    }

    /**
     * Predicts a chroma block of the size of the last {@link #load}.
     *
     * @param dc The DC prediction of the block.
     */
    void predict(byte[] target, int offset, int stride, int width, int height, int alpha, int dc) {
        if (alpha == 0) {
            BasicIntraPredictor.fill(target, offset, stride, width, height, dc);
            return;
        }
        long[] luma = this.luma;
        // The product of alpha and the difference to the average is between -32640 and 32640. The bias makes it positive and sets the highest bit of a lane if it's at least 0.
        long factor = alpha << 1;
        long bias = (32768 - (alpha * this.average)) * IntraLanes.LANES;
        // 512 is left of the bias after the shift, together with this it makes 0 to 255 become 1024 to 1279
        long base = (dc + 512) * IntraLanes.LANES;
        int index = 0;
        for (int y = 0; y < height; y++, offset += stride) {
            for (int x = 0; x < width; x += 4) {
                long scaled = (luma[index++] * factor) + bias;
                // Round2Signed rounds away from 0, so positive values need 32 for that and negative ones 31
                scaled += ((scaled >>> 15) & IntraLanes.LANES) + (31L * IntraLanes.LANES);
                long values = ((scaled >>> 6) & 0x03FF03FF03FF03FFL) + base;
                if ((values & 0x0700070007000700L) != 0x0400040004000400L) {
                    // Clamps the values, which are between -512 and 1023 plus 1024, to 0..255. This is no method, because HotSpot wouldn't inline it for videos that hardly need
                    // it, and a call inside of the loop makes all of its rounds slower.
                    long positive = ((values >>> 10) & IntraLanes.LANES) * 255L;
                    long above = (((values >>> 8) | (values >>> 9)) & IntraLanes.LANES) * 255L;
                    values = (values | above) & positive;
                }
                IntraLanes.setInt(target, offset + x, IntraLanes.pack(values & IntraLanes.EVEN));
            }
        }
    }

}
